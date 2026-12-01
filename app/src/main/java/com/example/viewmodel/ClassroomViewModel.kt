package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiTutorRepository
import com.example.ai.ParagraphExplanationResult
import com.example.data.TuitionRepository
import com.example.model.AvatarExpression
import com.example.model.BookChapter
import com.example.model.BookPage
import com.example.model.BookParagraph
import com.example.model.ConversationTurn
import com.example.model.QaHistoryEntry
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.model.TeacherVoicePreset
import com.example.model.TeachingLanguage
import com.example.model.TeachingStep
import com.example.model.UiState
import com.example.voice.TeacherVoiceManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ClassroomViewModel"

data class ClassroomData(
    val book: ScannedBook?,
    val chapters: List<BookChapter>,
    val pages: List<BookPage>,
    val paragraphs: List<BookParagraph>,
    val profile: StudentProfile?,
    val qaHistory: List<QaHistoryEntry>
)

class ClassroomViewModel(
    private val repository: TuitionRepository,
    private val geminiTutor: GeminiTutorRepository,
    val voiceManager: TeacherVoiceManager,
    private val currentUserId: String,
    val bookId: String
) : ViewModel() {

    val classroomState: StateFlow<UiState<ClassroomData>> = combine(
        repository.observeBooks(currentUserId),
        repository.observeChapters(currentUserId, bookId),
        repository.observePages(currentUserId, bookId),
        repository.observeParagraphs(currentUserId, bookId),
        repository.observeStudentProfile(currentUserId),
        repository.observeQaHistory(currentUserId)
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val books = values[0] as List<ScannedBook>
        @Suppress("UNCHECKED_CAST")
        val chapters = values[1] as List<BookChapter>
        @Suppress("UNCHECKED_CAST")
        val pages = values[2] as List<BookPage>
        @Suppress("UNCHECKED_CAST")
        val paragraphs = values[3] as List<BookParagraph>
        val profile = values[4] as StudentProfile?
        @Suppress("UNCHECKED_CAST")
        val qa = values[5] as List<QaHistoryEntry>
        UiState.Success(
            ClassroomData(
                book = books.firstOrNull { it.id == bookId },
                chapters = chapters,
                pages = pages,
                paragraphs = paragraphs,
                profile = profile,
                qaHistory = qa
            )
        ) as UiState<ClassroomData>
    }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error loading classroom data", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load textbook lesson."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _currentParagraphIndex = MutableStateFlow(0)
    val currentParagraphIndex: StateFlow<Int> = _currentParagraphIndex.asStateFlow()

    private val _currentStep = MutableStateFlow(TeachingStep.READING)
    val currentStep: StateFlow<TeachingStep> = _currentStep.asStateFlow()

    private val _activeLanguage = MutableStateFlow(TeachingLanguage.HINGLISH)
    val activeLanguage: StateFlow<TeachingLanguage> = _activeLanguage.asStateFlow()

    private val _speechRate = MutableStateFlow(0.9f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _voicePreset = MutableStateFlow(TeacherVoicePreset.PRIYA)
    val voicePreset: StateFlow<TeacherVoicePreset> = _voicePreset.asStateFlow()

    private val _avatarExpression = MutableStateFlow(AvatarExpression.IDLE)
    val avatarExpression: StateFlow<AvatarExpression> = _avatarExpression.asStateFlow()

    private val _conversation = MutableStateFlow<List<ConversationTurn>>(emptyList())
    val conversation: StateFlow<List<ConversationTurn>> = _conversation.asStateFlow()

    private val _activeExplanation = MutableStateFlow("")
    val activeExplanation: StateFlow<String> = _activeExplanation.asStateFlow()

    private val _activeExample = MutableStateFlow("")
    val activeExample: StateFlow<String> = _activeExample.asStateFlow()

    private val _activeCheckPrompt = MutableStateFlow("")
    val activeCheckPrompt: StateFlow<String> = _activeCheckPrompt.asStateFlow()

    private val _activeDifficultWords = MutableStateFlow<List<String>>(emptyList())
    val activeDifficultWords: StateFlow<List<String>> = _activeDifficultWords.asStateFlow()

    private val _selectedSentence = MutableStateFlow<String?>(null)
    val selectedSentence: StateFlow<String?> = _selectedSentence.asStateFlow()

    private val _isAiBusy = MutableStateFlow(false)
    val isAiBusy: StateFlow<Boolean> = _isAiBusy.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var lessonInitialized = false
    private var studyTimerJob: Job? = null
    private var activeAiJob: Job? = null
    private var accumulatedSeconds = 0L

    // Cache / in-flight prefetch keyed by "${paragraphId}_${language.name}" to eliminate dead air & duplicate calls
    private val explanationPrefetches = mutableMapOf<String, Deferred<Result<ParagraphExplanationResult>>>()

    init {
        viewModelScope.launch {
            combine(voiceManager.isSpeaking, voiceManager.isListening, _isAiBusy) { speaking, listening, busy ->
                when {
                    listening -> AvatarExpression.LISTENING
                    busy -> AvatarExpression.THINKING
                    speaking -> AvatarExpression.SPEAKING
                    else -> _avatarExpression.value.let {
                        if (it == AvatarExpression.ENCOURAGING) AvatarExpression.ENCOURAGING else AvatarExpression.IDLE
                    }
                }
            }.collect { expr ->
                _avatarExpression.value = expr
            }
        }
        startStudyTimer()
    }

    private fun startStudyTimer() {
        studyTimerJob?.cancel()
        studyTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000L)
                accumulatedSeconds += 15L
                if (accumulatedSeconds >= 30L) {
                    val toSave = accumulatedSeconds
                    accumulatedSeconds = 0L
                    repository.updateIntelligentMemory(
                        userId = currentUserId,
                        addStudySeconds = toSave
                    )
                }
            }
        }
    }

    fun initializeLessonIfNeeded(data: ClassroomData) {
        if (lessonInitialized || data.paragraphs.isEmpty()) return
        lessonInitialized = true

        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val lang = TeachingLanguage.fromRaw(profile.preferredLanguage)
        val preset = TeacherVoicePreset.fromRaw(profile.preferredVoice)
        val rate = profile.speechRate.toFloat().coerceIn(0.6f, 1.6f)
        _activeLanguage.value = lang
        _voicePreset.value = preset
        _speechRate.value = rate
        voiceManager.configureVoice(preset, rate, lang)

        // Intelligent Student Memory: resume from exact paragraph after the last completed paragraph
        val startIndex = if (profile.lastBookId == bookId && profile.lastParagraphIndex != null) {
            profile.lastParagraphIndex.toInt().coerceIn(0, data.paragraphs.lastIndex)
        } else {
            val firstIncomplete = data.paragraphs.indexOfFirst { !it.completed }
            if (firstIncomplete >= 0) firstIncomplete else 0
        }
        _currentParagraphIndex.value = startIndex
        val para = data.paragraphs[startIndex]
        val chapter = data.chapters.firstOrNull { it.id == para.chapterId }
        _activeDifficultWords.value = para.difficultWords
        para.explanationFor(lang)?.let { _activeExplanation.value = it }
        para.exampleText?.let { _activeExample.value = it }

        val completedCount = data.paragraphs.count { it.completed }
        val resuming = completedCount > 0 || (profile.lastBookId == bookId && startIndex > 0)
        val namePart = profile.studentName.trim().ifBlank { "Student" }
        val welcomeMsg = if (resuming) {
            when (lang) {
                TeachingLanguage.ENGLISH ->
                    "Welcome back, $namePart! Last time we finished up to paragraph $startIndex on Page ${para.pageNumber}. Let's continue with paragraph ${startIndex + 1}. Please read it aloud until the full stop."
                TeachingLanguage.HINDI ->
                    "वापस स्वागत है $namePart! पिछली बार हमने पेज ${para.pageNumber} तक पढ़ा था। आइए पैराग्राफ ${startIndex + 1} से आगे शुरू करते हैं। कृपया इसे पूर्ण विराम तक पढ़ें।"
                TeachingLanguage.HINGLISH ->
                    "Welcome back, $namePart! Last time hum Page ${para.pageNumber} par the. Chaliye paragraph ${startIndex + 1} se continue karte hain. Please ise full stop tak padhiye."
            }
        } else {
            when (lang) {
                TeachingLanguage.ENGLISH ->
                    "Namaste, $namePart! I have recognized your textbook page. Let's begin with the first paragraph. Please read the first paragraph until the full stop."
                TeachingLanguage.HINDI ->
                    "नमस्ते $namePart! मैंने आपकी किताब का पेज पढ़ लिया है। आइए पहले पैराग्राफ से शुरू करते हैं। कृपया पहले पैराग्राफ को पूर्ण विराम तक पढ़ें।"
                TeachingLanguage.HINGLISH ->
                    "Namaste, $namePart! Maine aapki book ka page recognize kar liya hai. Chaliye first paragraph se start karte hain. Please first paragraph ko full stop tak padhiye."
            }
        }

        _currentStep.value = TeachingStep.READING
        appendTeacherTurn(welcomeMsg, "Step 1: Reading")
        voiceManager.speak(welcomeMsg, lang)

        viewModelScope.launch {
            repository.updateIntelligentMemory(
                userId = currentUserId,
                lastBookId = bookId,
                lastChapterId = para.chapterId,
                lastBookTitle = data.book?.title,
                lastChapterTitle = chapter?.title,
                lastPageIndex = para.pageNumber.toInt(),
                lastParagraphIndex = startIndex,
                lastTeachingStep = TeachingStep.READING.name
            )
        }
    }

    fun switchLanguage(newLanguage: TeachingLanguage) {
        if (_activeLanguage.value == newLanguage) return
        _activeLanguage.value = newLanguage
        voiceManager.configureVoice(_voicePreset.value, _speechRate.value, newLanguage)
        viewModelScope.launch {
            val state = classroomState.value as? UiState.Success ?: return@launch
            val profile = state.data.profile ?: return@launch
            repository.saveOrUpdateProfile(
                userId = currentUserId,
                studentName = profile.studentName,
                studentClass = profile.studentClass.toInt(),
                board = profile.board,
                preferredLanguage = newLanguage.label,
                preferredVoice = profile.preferredVoice,
                speechRate = _speechRate.value.toDouble()
            )
            if (_currentStep.value.stepNumber >= TeachingStep.EXPLANATION.stepNumber) {
                explainCurrentParagraph(simplerMode = false)
            } else {
                val msg = when (newLanguage) {
                    TeachingLanguage.ENGLISH -> "Sure! I will teach in simple Indian English now."
                    TeachingLanguage.HINDI -> "ज़रूर! अब मैं आपको आसान हिन्दी में पढ़ाऊँगी।"
                    TeachingLanguage.HINGLISH -> "Bilkul! Ab main aapko friendly Hinglish mein samjhaungi."
                }
                appendTeacherTurn(msg, null)
                voiceManager.speak(msg, newLanguage)
            }
        }
    }

    fun updateSpeechRate(newRate: Float) {
        val clamped = newRate.coerceIn(0.6f, 1.5f)
        _speechRate.value = clamped
        voiceManager.configureVoice(_voicePreset.value, clamped, _activeLanguage.value)
    }

    fun selectVoicePreset(preset: TeacherVoicePreset) {
        _voicePreset.value = preset
        voiceManager.configureVoice(preset, _speechRate.value, _activeLanguage.value)
        val preview = when (_activeLanguage.value) {
            TeachingLanguage.HINDI -> "नमस्ते! मैं आपकी ट्यूशन टीचर हूँ। चलिए साथ में पढ़ते हैं।"
            TeachingLanguage.HINGLISH -> "Hello! Main ${preset.displayName} hoon. Chaliye saath mein padhte hain!"
            TeachingLanguage.ENGLISH -> "Hello! I am ${preset.displayName}, your personal tutor. Let's study together."
        }
        voiceManager.speak(preview, _activeLanguage.value)
    }

    fun startReadingAloudMic() {
        _errorMessage.value = null
        _currentStep.value = TeachingStep.LISTENING
        voiceManager.interruptAndStartListening(
            language = _activeLanguage.value,
            longReadingMode = true
        ) { spoken ->
            onStudentFinishedReading(spoken)
        }
    }

    fun startVoiceConversationMic() {
        _errorMessage.value = null
        voiceManager.interruptAndStartListening(
            language = _activeLanguage.value,
            longReadingMode = false
        ) { spoken ->
            handleStudentMessage(spoken)
        }
    }

    private fun startExplanationPrefetchIfNeeded(
        para: BookParagraph,
        book: ScannedBook,
        profile: StudentProfile,
        lang: TeachingLanguage
    ) {
        if (!para.explanationFor(lang).isNullOrBlank() && !para.exampleText.isNullOrBlank()) return
        val key = "${para.id}_${lang.name}"
        val existing = explanationPrefetches[key]
        if (existing != null && existing.isActive) {
            return
        }
        explanationPrefetches[key] = viewModelScope.async {
            geminiTutor.explainParagraph(
                paragraph = para,
                book = book,
                profile = profile,
                language = lang,
                simplerMode = false
            )
        }
    }

    fun onStudentFinishedReading(spokenTranscript: String) {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val book = data.book ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value) ?: return
        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val lang = _activeLanguage.value

        appendStudentTurn(spokenTranscript)
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isAiBusy.value = true
            _errorMessage.value = null
            _currentStep.value = TeachingStep.LISTENING
            try {
                // Warm up explanation in parallel while evaluating reading so there's zero wait after praise
                startExplanationPrefetchIfNeeded(para, book, profile, lang)

                val eval = geminiTutor.evaluateStudentReading(
                    expectedParagraph = para.text,
                    spokenTranscript = spokenTranscript,
                    profile = profile,
                    language = lang
                )
                eval.onSuccess { res ->
                    _avatarExpression.value = AvatarExpression.ENCOURAGING
                    val feedbackText = buildString {
                        append(res.feedback)
                        if (!res.correctedWordTip.isNullOrBlank()) {
                            append(" ")
                            append(res.correctedWordTip)
                        }
                    }
                    appendTeacherTurn(feedbackText, "Step 2: Listening")
                    if (res.completedReading) {
                        voiceManager.speak(feedbackText, lang) {
                            explainCurrentParagraph(simplerMode = false)
                        }
                    } else {
                        voiceManager.speak(feedbackText, lang)
                    }
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Reading check failed. Please try again."
                }
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun markReadDoneAndExplain() {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val book = data.book ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value) ?: return
        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val lang = _activeLanguage.value

        _errorMessage.value = null
        // Start fetching explanation immediately in background while speaking the 2s praise!
        startExplanationPrefetchIfNeeded(para, book, profile, lang)

        val praise = when (lang) {
            TeachingLanguage.ENGLISH -> "Very good! Now let me explain what this paragraph means."
            TeachingLanguage.HINDI -> "बहुत बढ़िया! अब मैं आपको समझाती हूँ कि इस पैराग्राफ का क्या मतलब है।"
            TeachingLanguage.HINGLISH -> "Bahut accha! Ab main aapko samjhati hoon ki is paragraph ka matlab kya hai."
        }
        _avatarExpression.value = AvatarExpression.ENCOURAGING
        appendTeacherTurn(praise, "Step 3: Explanation")
        voiceManager.speak(praise, lang) {
            explainCurrentParagraph(simplerMode = false)
        }
    }

    fun explainCurrentParagraph(simplerMode: Boolean = false) {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val book = data.book ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value) ?: return
        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val lang = _activeLanguage.value

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isAiBusy.value = true
            _currentStep.value = TeachingStep.EXPLANATION
            _errorMessage.value = null
            try {
                val cached = if (!simplerMode) para.explanationFor(lang) else null
                if (!cached.isNullOrBlank() && !para.exampleText.isNullOrBlank()) {
                    _isAiBusy.value = false
                    presentExplanation(
                        explanation = cached,
                        example = para.exampleText,
                        checkPrompt = defaultCheckPrompt(lang),
                        words = para.difficultWords,
                        lang = lang
                    )
                    return@launch
                }

                val key = "${para.id}_${lang.name}"
                val result = if (!simplerMode && explanationPrefetches.containsKey(key)) {
                    val prefetched = explanationPrefetches.remove(key)!!.await()
                    if (prefetched.isSuccess) prefetched else geminiTutor.explainParagraph(
                        paragraph = para,
                        book = book,
                        profile = profile,
                        language = lang,
                        simplerMode = false
                    )
                } else {
                    geminiTutor.explainParagraph(
                        paragraph = para,
                        book = book,
                        profile = profile,
                        language = lang,
                        simplerMode = simplerMode
                    )
                }

                result.onSuccess { res ->
                    repository.updateParagraphExplanation(
                        userId = currentUserId,
                        bookId = bookId,
                        paragraphId = para.id,
                        language = lang,
                        explanation = res.explanation,
                        exampleText = res.everydayExample,
                        difficultWords = res.difficultWords
                    )
                    if (simplerMode) {
                        val topicLabel = "${book.title} (P.${para.pageNumber})"
                        val updatedDiff = (profile.difficultTopics + topicLabel).distinct().takeLast(30)
                        val updatedRev = (profile.revisionTopics + para.text.take(80)).distinct().takeLast(30)
                        repository.updateIntelligentMemory(
                            userId = currentUserId,
                            difficultTopics = updatedDiff,
                            revisionTopics = updatedRev
                        )
                    }
                    _isAiBusy.value = false
                    presentExplanation(
                        explanation = res.explanation,
                        example = res.everydayExample,
                        checkPrompt = res.checkPrompt,
                        words = res.difficultWords,
                        lang = lang
                    )
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to get explanation from Gemini."
                }
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    private fun presentExplanation(
        explanation: String,
        example: String,
        checkPrompt: String,
        words: List<String>,
        lang: TeachingLanguage
    ) {
        _activeExplanation.value = explanation
        _activeExample.value = example
        _activeCheckPrompt.value = checkPrompt
        _activeDifficultWords.value = words

        _currentStep.value = TeachingStep.EXPLANATION
        appendTeacherTurn(explanation, "Step 3: Explanation")
        voiceManager.speak(explanation, lang) {
            _currentStep.value = TeachingStep.UNDERSTANDING_EXAMPLE
            val exSpeech = when (lang) {
                TeachingLanguage.ENGLISH -> "For example: $example"
                TeachingLanguage.HINDI -> "एक आसान उदाहरण देखिए: $example"
                TeachingLanguage.HINGLISH -> "Ek simple example dekhiye: $example"
            }
            appendTeacherTurn(exSpeech, "Step 4: Example")
            voiceManager.speak(exSpeech, lang) {
                _currentStep.value = TeachingStep.CHECK_UNDERSTANDING
                appendTeacherTurn(checkPrompt, "Step 5: Check Understanding")
                voiceManager.speak(checkPrompt, lang)
            }
        }
    }

    fun handleStudentMessage(message: String) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return

        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val book = data.book ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value)
        val currentPage = data.pages.firstOrNull { it.id == para?.pageId }
        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val chapterTitle = data.chapters.firstOrNull { it.id == para?.chapterId }?.title ?: "Chapter"
        val lang = _activeLanguage.value

        voiceManager.stopSpeaking()
        appendStudentTurn(trimmed)

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isAiBusy.value = true
            _errorMessage.value = null
            try {
                val result = geminiTutor.answerStudentMessage(
                    studentMessage = trimmed,
                    currentParagraph = para,
                    currentPageText = currentPage?.rawText.orEmpty(),
                    chapterTitle = chapterTitle,
                    book = book,
                    profile = profile,
                    language = lang,
                    recentQa = data.qaHistory
                )
                result.onSuccess { reply ->
                    val replyHasDevanagari = reply.spokenReply.any { it in '\u0900'..'\u097F' }
                    val replyLang = if (replyHasDevanagari) TeachingLanguage.HINDI else lang

                    if (para != null) {
                        repository.addQaEntry(
                            userId = currentUserId,
                            bookId = bookId,
                            chapterId = para.chapterId,
                            paragraphId = para.id,
                            pageNumber = para.pageNumber.toInt(),
                            question = trimmed,
                            answer = reply.spokenReply,
                            language = replyLang
                        )
                        val updatedQuestions = (profile.recentQuestions + trimmed.take(280)).distinct().takeLast(20)
                        val updatedDiff = if (reply.flagDifficultTopic) {
                            (profile.difficultTopics + "${book.title} P.${para.pageNumber}").distinct().takeLast(30)
                        } else null
                        repository.updateIntelligentMemory(
                            userId = currentUserId,
                            recentQuestions = updatedQuestions,
                            difficultTopics = updatedDiff
                        )
                    }

                    _isAiBusy.value = false
                    when (reply.intent) {
                        "YES_UNDERSTOOD", "NEXT_PARAGRAPH" -> {
                            appendTeacherTurn(reply.spokenReply, "Great!")
                            voiceManager.speak(reply.spokenReply, replyLang) {
                                confirmUnderstoodAndAdvance()
                            }
                        }
                        "NO_REPEAT", "EXPLAIN_AGAIN" -> {
                            appendTeacherTurn(reply.spokenReply, "Explaining Simpler")
                            explainCurrentParagraph(simplerMode = true)
                        }
                        "READ_SENTENCE" -> {
                            readCurrentParagraphAloud()
                        }
                        "GIVE_EXAMPLE" -> {
                            appendTeacherTurn(reply.spokenReply, "Everyday Example")
                            voiceManager.speak(reply.spokenReply, replyLang)
                        }
                        else -> {
                            appendTeacherTurn(reply.spokenReply, "Doubt Cleared")
                            voiceManager.speak(reply.spokenReply, replyLang)
                        }
                    }
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Couldn't reach Vidya Ma'am. Please check internet."
                }
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun onSentenceTapped(sentence: String) {
        _selectedSentence.value = sentence
        val lang = _activeLanguage.value
        voiceManager.speak(sentence, lang)
    }

    fun askAboutSelectedSentence(sentence: String) {
        _selectedSentence.value = sentence
        val lang = _activeLanguage.value
        val prompt = when (lang) {
            TeachingLanguage.HINDI -> "मैम, कृपया इस वाक्य को आसान शब्दों में समझाएं: \"$sentence\""
            TeachingLanguage.HINGLISH -> "Ma'am, please is sentence ko simple words mein samjhaiye: \"$sentence\""
            TeachingLanguage.ENGLISH -> "Ma'am, please explain this sentence simply: \"$sentence\""
        }
        handleStudentMessage(prompt)
    }

    fun readCurrentParagraphAloud() {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value) ?: return
        appendTeacherTurn("Reading aloud: \"${para.text}\"", "Reading Aloud")
        voiceManager.speak(para.text, _activeLanguage.value)
    }

    fun confirmUnderstoodAndAdvance() {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val book = data.book ?: return
        val paragraphs = data.paragraphs
        val currentIdx = _currentParagraphIndex.value
        val currentPara = paragraphs.getOrNull(currentIdx) ?: return
        val lang = _activeLanguage.value

        viewModelScope.launch {
            val samePageRemaining = paragraphs.any { it.id != currentPara.id && it.pageId == currentPara.pageId && !it.completed }
            val sameChapRemaining = paragraphs.any { it.id != currentPara.id && it.chapterId == currentPara.chapterId && !it.completed }

            if (!currentPara.completed) {
                repository.markParagraphCompleted(
                    userId = currentUserId,
                    bookId = bookId,
                    chapterId = currentPara.chapterId,
                    pageId = currentPara.pageId,
                    paragraphId = currentPara.id,
                    markPageCompleted = !samePageRemaining,
                    markChapterCompleted = !sameChapRemaining
                )
            }

            val nextIndex = currentIdx + 1
            if (nextIndex < paragraphs.size) {
                val nextPara = paragraphs[nextIndex]
                val nextChapter = data.chapters.firstOrNull { it.id == nextPara.chapterId }

                repository.updateIntelligentMemory(
                    userId = currentUserId,
                    lastBookId = bookId,
                    lastChapterId = nextPara.chapterId,
                    lastBookTitle = book.title,
                    lastChapterTitle = nextChapter?.title,
                    lastPageIndex = nextPara.pageNumber.toInt(),
                    lastParagraphIndex = nextIndex,
                    lastTeachingStep = TeachingStep.READING.name,
                    addCompletedParagraphs = if (!currentPara.completed) 1L else 0L,
                    addCompletedPages = if (!currentPara.completed && !samePageRemaining) 1L else 0L,
                    addCompletedChapters = if (!currentPara.completed && !sameChapRemaining) 1L else 0L
                )

                _currentParagraphIndex.value = nextIndex
                _currentStep.value = TeachingStep.READING
                _activeExplanation.value = nextPara.explanationFor(lang).orEmpty()
                _activeExample.value = nextPara.exampleText.orEmpty()
                _activeCheckPrompt.value = ""
                _activeDifficultWords.value = nextPara.difficultWords
                _selectedSentence.value = null

                val nextMsg = when (lang) {
                    TeachingLanguage.ENGLISH ->
                        "Wonderful! Let's move to the next paragraph on Page ${nextPara.pageNumber}. Please read it aloud until the full stop."
                    TeachingLanguage.HINDI ->
                        "बहुत अच्छे! अब पेज ${nextPara.pageNumber} के अगले पैराग्राफ पर चलते हैं। कृपया इसे पूर्ण विराम तक पढ़ें।"
                    TeachingLanguage.HINGLISH ->
                        "Wonderful! Ab chaliye Page ${nextPara.pageNumber} ke next paragraph par. Please ise full stop tak padhiye."
                }
                appendTeacherTurn(nextMsg, "Step 6: Next Paragraph")
                voiceManager.speak(nextMsg, lang)
            } else {
                val lastChapter = data.chapters.firstOrNull { it.id == currentPara.chapterId }
                repository.updateIntelligentMemory(
                    userId = currentUserId,
                    lastBookId = bookId,
                    lastChapterId = currentPara.chapterId,
                    lastBookTitle = book.title,
                    lastChapterTitle = lastChapter?.title,
                    lastPageIndex = currentPara.pageNumber.toInt(),
                    lastParagraphIndex = currentIdx,
                    lastTeachingStep = TeachingStep.COMPLETED.name,
                    addCompletedParagraphs = if (!currentPara.completed) 1L else 0L,
                    addCompletedPages = if (!currentPara.completed && !samePageRemaining) 1L else 0L,
                    addCompletedChapters = if (!currentPara.completed && !sameChapRemaining) 1L else 0L
                )
                _currentStep.value = TeachingStep.COMPLETED
                val doneMsg = when (lang) {
                    TeachingLanguage.ENGLISH -> "Congratulations! You have completed all scanned pages in ${book.title}! Let's check the Revision tab for a chapter summary."
                    TeachingLanguage.HINDI -> "बधाई हो! आपने ${book.title} के सभी स्कैन किए गए पेज पूरे कर लिए हैं! रिवीज़न सेक्शन में पूरा सारांश देखें।"
                    TeachingLanguage.HINGLISH -> "Congratulations! Aapne ${book.title} ke saare scanned pages complete kar liye hain! Revision tab mein chapter summary zaroor dekhiyega."
                }
                appendTeacherTurn(doneMsg, "Chapter Completed!")
                voiceManager.speak(doneMsg, lang)
            }
        }
    }

    fun toggleBookmarkCurrentParagraph() {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val para = data.paragraphs.getOrNull(_currentParagraphIndex.value) ?: return
        val nextBookmark = !para.bookmarked
        viewModelScope.launch {
            repository.toggleParagraphBookmark(currentUserId, bookId, para.id, nextBookmark)
            if (nextBookmark) {
                val existingDiff = data.profile?.difficultTopics.orEmpty()
                val label = "${data.book?.title ?: "Book"} P.${para.pageNumber}: ${para.text.take(40)}..."
                repository.updateIntelligentMemory(
                    userId = currentUserId,
                    difficultTopics = (existingDiff + label).distinct().takeLast(30)
                )
            }
        }
    }

    fun generateRevisionForChapter(chapterId: String) {
        val data = (classroomState.value as? UiState.Success)?.data ?: return
        val chapter = data.chapters.firstOrNull { it.id == chapterId } ?: return
        val profile = data.profile ?: StudentProfile(userId = currentUserId, studentName = "Student")
        val chapPages = data.pages.filter { it.chapterId == chapterId }
        val chapParas = data.paragraphs.filter { it.chapterId == chapterId }
        val texts = chapParas.map { it.text }.ifEmpty { chapPages.map { it.rawText } }
        val exercises = chapPages.flatMap { it.exercises }.distinct()

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isAiBusy.value = true
            _errorMessage.value = null
            try {
                val res = geminiTutor.generateChapterRevision(
                    chapterTitle = chapter.title,
                    chapterTexts = texts,
                    exercises = exercises,
                    profile = profile,
                    language = _activeLanguage.value
                )
                res.onSuccess { rev ->
                    repository.updateChapterRevision(
                        userId = currentUserId,
                        bookId = bookId,
                        chapterId = chapterId,
                        summary = rev.summary,
                        quickRecap = rev.quickRecap,
                        homeworkHelp = rev.homeworkHelp
                    )
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to generate chapter revision."
                }
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun appendTeacherTurn(text: String, stepLabel: String?) {
        _conversation.value = _conversation.value + ConversationTurn(
            id = UUID.randomUUID().toString(),
            isTeacher = true,
            text = text,
            stepLabel = stepLabel
        )
    }

    private fun appendStudentTurn(text: String) {
        _conversation.value = _conversation.value + ConversationTurn(
            id = UUID.randomUUID().toString(),
            isTeacher = false,
            text = text,
            stepLabel = null
        )
    }

    private fun defaultCheckPrompt(lang: TeachingLanguage): String = when (lang) {
        TeachingLanguage.ENGLISH -> "Did you understand this?"
        TeachingLanguage.HINDI -> "क्या आपको यह पैराग्राफ अच्छी तरह समझ आ गया?"
        TeachingLanguage.HINGLISH -> "Kya aapko yeh paragraph achhe se samajh aa gaya?"
    }

    override fun onCleared() {
        super.onCleared()
        studyTimerJob?.cancel()
        activeAiJob?.cancel()
        explanationPrefetches.values.forEach { it.cancel() }
        explanationPrefetches.clear()
        voiceManager.stopSpeaking()
        voiceManager.stopListening()
    }
}
