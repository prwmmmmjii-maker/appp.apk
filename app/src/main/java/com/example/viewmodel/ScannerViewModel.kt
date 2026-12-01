package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiTutorRepository
import com.example.ai.PageReadabilityStatus
import com.example.data.TuitionRepository
import com.example.model.BlockType
import com.example.model.BookChapter
import com.example.model.BookPage
import com.example.model.BookParagraph
import com.example.model.ScannedBook
import com.example.model.ScannedDraftPage
import com.example.model.StudentProfile
import com.example.scanner.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class PageRecognitionStatus {
    PENDING,
    RECOGNIZING,
    RECOGNIZED,
    NEEDS_RETAKE,
    ERROR
}

data class PageStatusEntry(
    val status: PageRecognitionStatus,
    val message: String? = null
)

data class EditableParagraphDraft(
    val id: String,
    val blockType: BlockType,
    val text: String,
    val difficultWords: List<String>,
    val bboxTop: Double,
    val bboxLeft: Double,
    val bboxBottom: Double,
    val bboxRight: Double
)

data class RecognizedPageDraft(
    val pageId: String,
    val bookTitleSuggestion: String,
    val subject: String,
    val chapterTitle: String,
    val pageNumberText: String,
    val diagramsSummary: String?,
    val tablesSummary: String?,
    val exercises: List<String>,
    val paragraphs: List<EditableParagraphDraft>,
    val fileSignature: String
)

class ScannerViewModel(
    private val repository: TuitionRepository,
    private val geminiTutor: GeminiTutorRepository,
    private val currentUserId: String
) : ViewModel() {

    private var activeBookFolderId: String = "book_${UUID.randomUUID().toString().take(10)}"
    private var latestProfile: StudentProfile = StudentProfile(userId = currentUserId, studentName = "Student")

    private val _draftPages = MutableStateFlow<List<ScannedDraftPage>>(emptyList())
    val draftPages: StateFlow<List<ScannedDraftPage>> = _draftPages.asStateFlow()

    private val _pageStatuses = MutableStateFlow<Map<String, PageStatusEntry>>(emptyMap())
    val pageStatuses: StateFlow<Map<String, PageStatusEntry>> = _pageStatuses.asStateFlow()

    private val _recognizedPages = MutableStateFlow<Map<String, RecognizedPageDraft>>(emptyMap())
    val recognizedPages: StateFlow<Map<String, RecognizedPageDraft>> = _recognizedPages.asStateFlow()

    private val _customBookTitle = MutableStateFlow("")
    val customBookTitle: StateFlow<String> = _customBookTitle.asStateFlow()

    private val _customSubject = MutableStateFlow("")
    val customSubject: StateFlow<String> = _customSubject.asStateFlow()

    private val _autoCropEnabled = MutableStateFlow(true)
    val autoCropEnabled: StateFlow<Boolean> = _autoCropEnabled.asStateFlow()

    private val _enhanceClarityEnabled = MutableStateFlow(true)
    val enhanceClarityEnabled: StateFlow<Boolean> = _enhanceClarityEnabled.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _isVerificationStep = MutableStateFlow(false)
    val isVerificationStep: StateFlow<Boolean> = _isVerificationStep.asStateFlow()

    private val _isSavingBook = MutableStateFlow(false)
    val isSavingBook: StateFlow<Boolean> = _isSavingBook.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val recognitionJobs = mutableMapOf<String, Job>()

    fun updateProfileContext(profile: StudentProfile) {
        latestProfile = profile
    }

    fun setBookTitle(title: String) {
        _customBookTitle.value = title
    }

    fun setSubject(subject: String) {
        _customSubject.value = subject
    }

    fun toggleAutoCrop() {
        _autoCropEnabled.value = !_autoCropEnabled.value
    }

    fun toggleEnhanceClarity() {
        _enhanceClarityEnabled.value = !_enhanceClarityEnabled.value
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun exitVerificationStep() {
        _isVerificationStep.value = false
    }

    fun addCapturedPhoto(context: Context, rawFilePath: String, profile: StudentProfile = latestProfile) {
        latestProfile = profile
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val processedPath = ImageProcessor.processAndSaveBitmap(
                    context = context.applicationContext,
                    sourcePath = rawFilePath,
                    bookFolderId = activeBookFolderId,
                    autoCrop = _autoCropEnabled.value,
                    enhanceClarity = _enhanceClarityEnabled.value
                )
                File(rawFilePath).delete()
                val draft = ScannedDraftPage(
                    id = UUID.randomUUID().toString().take(8),
                    localImagePath = processedPath,
                    enhanced = _enhanceClarityEnabled.value,
                    autoCropped = _autoCropEnabled.value
                )
                _draftPages.value = _draftPages.value + draft
                _pageStatuses.value = _pageStatuses.value + (draft.id to PageStatusEntry(PageRecognitionStatus.PENDING))
                startBackgroundRecognition(draft.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to process captured page."
            }
        }
    }

    fun importPhotoFromPicker(context: Context, uri: Uri, profile: StudentProfile = latestProfile) {
        latestProfile = profile
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val savedPath = ImageProcessor.importFromUriAndSave(
                    context = context.applicationContext,
                    uri = uri,
                    bookFolderId = activeBookFolderId,
                    autoCrop = _autoCropEnabled.value,
                    enhanceClarity = _enhanceClarityEnabled.value
                )
                val draft = ScannedDraftPage(
                    id = UUID.randomUUID().toString().take(8),
                    localImagePath = savedPath,
                    enhanced = _enhanceClarityEnabled.value,
                    autoCropped = _autoCropEnabled.value
                )
                _draftPages.value = _draftPages.value + draft
                _pageStatuses.value = _pageStatuses.value + (draft.id to PageStatusEntry(PageRecognitionStatus.PENDING))
                startBackgroundRecognition(draft.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to import textbook photo."
            }
        }
    }

    fun rotatePage(pageId: String) {
        viewModelScope.launch {
            val target = _draftPages.value.firstOrNull { it.id == pageId } ?: return@launch
            try {
                recognitionJobs.remove(pageId)?.cancel()
                ImageProcessor.rotateSavedImage(target.localImagePath, 90)
                _draftPages.value = _draftPages.value.map {
                    if (it.id == pageId) it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) else it
                }
                // Invalidate only this page's cache and re-recognize upright
                _recognizedPages.value = _recognizedPages.value - pageId
                _pageStatuses.value = _pageStatuses.value + (pageId to PageStatusEntry(PageRecognitionStatus.PENDING))
                startBackgroundRecognition(pageId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = "Could not rotate image."
            }
        }
    }

    fun deletePage(pageId: String) {
        recognitionJobs.remove(pageId)?.cancel()
        val current = _draftPages.value
        val target = current.firstOrNull { it.id == pageId } ?: return
        File(target.localImagePath).delete()
        _draftPages.value = current.filterNot { it.id == pageId }
        _recognizedPages.value = _recognizedPages.value - pageId
        _pageStatuses.value = _pageStatuses.value - pageId
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val list = _draftPages.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _draftPages.value = list
        // Cached recognitions stay intact by pageId — zero extra API calls!
    }

    fun retryPageRecognition(pageId: String) {
        _recognizedPages.value = _recognizedPages.value - pageId
        _errorMessage.value = null
        startBackgroundRecognition(pageId)
    }

    private fun startBackgroundRecognition(pageId: String) {
        if (recognitionJobs[pageId]?.isActive == true) return
        val job = viewModelScope.launch {
            recognizeSinglePageInternal(pageId, allowAutoRotate = true)
        }
        recognitionJobs[pageId] = job
    }

    private suspend fun recognizeSinglePageInternal(
        pageId: String,
        allowAutoRotate: Boolean
    ): Boolean {
        val pageIndex = _draftPages.value.indexOfFirst { it.id == pageId }
        val draft = _draftPages.value.getOrNull(pageIndex) ?: return false
        val pageOrder = pageIndex + 1

        val currentSignature = ImageProcessor.computeFileSignature(draft.localImagePath)
        val cached = _recognizedPages.value[pageId]
        if (cached != null && cached.fileSignature == currentSignature) {
            _pageStatuses.value = _pageStatuses.value + (pageId to PageStatusEntry(PageRecognitionStatus.RECOGNIZED, "Recognized"))
            return true
        }

        _pageStatuses.value = _pageStatuses.value + (
            pageId to PageStatusEntry(PageRecognitionStatus.RECOGNIZING, "Reading page #$pageOrder...")
        )

        val bitmap = ImageProcessor.loadScaledBitmap(draft.localImagePath, maxDimension = 1600)
        if (bitmap == null) {
            _pageStatuses.value = _pageStatuses.value + (
                pageId to PageStatusEntry(PageRecognitionStatus.ERROR, "Unable to read image file for page #$pageOrder.")
            )
            return false
        }

        return try {
            val localClarityIssue = ImageProcessor.assessImageClarity(bitmap)
            if (localClarityIssue != null) {
                _pageStatuses.value = _pageStatuses.value + (
                    pageId to PageStatusEntry(PageRecognitionStatus.NEEDS_RETAKE, localClarityIssue)
                )
                return false
            }

            val aiResult = geminiTutor.analyzeTextbookPage(bitmap, pageOrder, latestProfile)
            val pageData = aiResult.getOrElse { err ->
                _pageStatuses.value = _pageStatuses.value + (
                    pageId to PageStatusEntry(
                        PageRecognitionStatus.ERROR,
                        err.localizedMessage ?: "Gemini could not recognize page #$pageOrder."
                    )
                )
                return false
            }

            // Handle upside-down or sideways pages automatically once
            val rotateDegrees = when (pageData.readabilityStatus) {
                PageReadabilityStatus.ROTATE_90_CW -> 90
                PageReadabilityStatus.ROTATE_180 -> 180
                PageReadabilityStatus.ROTATE_270_CW -> 270
                else -> 0
            }
            if (rotateDegrees != 0 && allowAutoRotate) {
                _pageStatuses.value = _pageStatuses.value + (
                    pageId to PageStatusEntry(PageRecognitionStatus.RECOGNIZING, "Auto-rotating page #$pageOrder...")
                )
                ImageProcessor.rotateSavedImage(draft.localImagePath, rotateDegrees)
                _draftPages.value = _draftPages.value.map {
                    if (it.id == pageId) it.copy(rotationDegrees = (it.rotationDegrees + rotateDegrees) % 360) else it
                }
                return recognizeSinglePageInternal(pageId, allowAutoRotate = false)
            }

            if (pageData.readabilityStatus == PageReadabilityStatus.BLURRY_OR_UNREADABLE || pageData.blocks.isEmpty()) {
                val issue = pageData.readabilityIssue
                    ?: "Page #$pageOrder appears blurry or unreadable. Please take another clearer photograph."
                _pageStatuses.value = _pageStatuses.value + (
                    pageId to PageStatusEntry(PageRecognitionStatus.NEEDS_RETAKE, issue)
                )
                return false
            }

            val updatedSignature = ImageProcessor.computeFileSignature(draft.localImagePath)
            val recognized = RecognizedPageDraft(
                pageId = pageId,
                bookTitleSuggestion = pageData.bookTitleSuggestion,
                subject = pageData.subject,
                chapterTitle = pageData.chapterTitle,
                pageNumberText = pageData.detectedPageNumber.toString(),
                diagramsSummary = pageData.diagramsSummary,
                tablesSummary = pageData.tablesSummary,
                exercises = pageData.exercises,
                paragraphs = pageData.blocks.mapIndexed { idx, block ->
                    EditableParagraphDraft(
                        id = "${pageId}_b_$idx",
                        blockType = block.blockType,
                        text = block.text,
                        difficultWords = block.difficultWords,
                        bboxTop = block.bboxTop,
                        bboxLeft = block.bboxLeft,
                        bboxBottom = block.bboxBottom,
                        bboxRight = block.bboxRight
                    )
                },
                fileSignature = updatedSignature
            )

            _recognizedPages.value = _recognizedPages.value + (pageId to recognized)
            _pageStatuses.value = _pageStatuses.value + (
                pageId to PageStatusEntry(
                    PageRecognitionStatus.RECOGNIZED,
                    "Recognized ${recognized.paragraphs.size} section(s)"
                )
            )

            if (_customBookTitle.value.isBlank() && recognized.bookTitleSuggestion.isNotBlank()) {
                _customBookTitle.value = recognized.bookTitleSuggestion
            }
            if (_customSubject.value.isBlank() && recognized.subject.isNotBlank()) {
                _customSubject.value = recognized.subject
            }
            true
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun proceedToVerification(profile: StudentProfile) {
        latestProfile = profile
        val pages = _draftPages.value
        if (pages.isEmpty()) {
            _errorMessage.value = "Please capture or pick at least one textbook page first."
            return
        }
        viewModelScope.launch {
            _isAnalyzing.value = true
            _errorMessage.value = null
            try {
                for ((idx, page) in pages.withIndex()) {
                    val existingJob = recognitionJobs[page.id]
                    if (existingJob != null && existingJob.isActive) {
                        _statusMessage.value = "Finishing recognition for page ${idx + 1} of ${pages.size}..."
                        existingJob.join()
                    }
                    val status = _pageStatuses.value[page.id]?.status
                    if (status != PageRecognitionStatus.RECOGNIZED || !_recognizedPages.value.containsKey(page.id)) {
                        _statusMessage.value = "Recognizing page ${idx + 1} of ${pages.size} with Gemini..."
                        recognizeSinglePageInternal(page.id, allowAutoRotate = true)
                    }
                }

                val failedPages = pages.mapIndexedNotNull { idx, page ->
                    val entry = _pageStatuses.value[page.id]
                    if (entry?.status != PageRecognitionStatus.RECOGNIZED) {
                        "Page ${idx + 1}: ${entry?.message ?: "Not recognized yet"}"
                    } else null
                }

                if (failedPages.isNotEmpty()) {
                    _errorMessage.value = failedPages.first()
                } else {
                    _isVerificationStep.value = true
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzing.value = false
                _statusMessage.value = null
            }
        }
    }

    fun updatePageChapterTitle(pageId: String, newTitle: String) {
        val existing = _recognizedPages.value[pageId] ?: return
        _recognizedPages.value = _recognizedPages.value + (pageId to existing.copy(chapterTitle = newTitle))
    }

    fun updatePageNumber(pageId: String, newNumberText: String) {
        val existing = _recognizedPages.value[pageId] ?: return
        val digitsOnly = newNumberText.filter { it.isDigit() }.take(4)
        _recognizedPages.value = _recognizedPages.value + (pageId to existing.copy(pageNumberText = digitsOnly))
    }

    fun updateParagraphText(pageId: String, paragraphId: String, newText: String) {
        val existing = _recognizedPages.value[pageId] ?: return
        val updatedParas = existing.paragraphs.map { p ->
            if (p.id == paragraphId) p.copy(text = newText) else p
        }
        _recognizedPages.value = _recognizedPages.value + (pageId to existing.copy(paragraphs = updatedParas))
    }

    fun confirmVerificationAndStartLearning(
        profile: StudentProfile,
        onBookSaved: (String) -> Unit
    ) {
        val pagesToSave = _draftPages.value
        val recognizedMap = _recognizedPages.value
        if (pagesToSave.isEmpty() || pagesToSave.any { recognizedMap[it.id] == null }) {
            _errorMessage.value = "Please ensure all scanned pages are recognized before starting."
            return
        }

        viewModelScope.launch {
            _isSavingBook.value = true
            _errorMessage.value = null
            try {
                val bookId = activeBookFolderId
                val chaptersMap = linkedMapOf<String, BookChapter>()
                val analyzedPages = mutableListOf<BookPage>()
                val analyzedParagraphs = mutableListOf<BookParagraph>()

                var suggestedTitle = _customBookTitle.value.trim()
                var suggestedSubject = _customSubject.value.trim()
                var globalOrderIndex = 0L

                for ((idx, draft) in pagesToSave.withIndex()) {
                    val pageOrder = idx + 1
                    val pageData = recognizedMap[draft.id] ?: continue
                    if (suggestedTitle.isBlank()) suggestedTitle = pageData.bookTitleSuggestion
                    if (suggestedSubject.isBlank()) suggestedSubject = pageData.subject

                    val chapterKey = pageData.chapterTitle.trim().ifBlank { "Chapter 1" }
                    val existingChapter = chaptersMap[chapterKey]
                    val chapterId = existingChapter?.id ?: "chap_${chaptersMap.size + 1}"
                    val pageId = "page_${pageOrder.toString().padStart(3, '0')}"
                    val parsedPageNum = (pageData.pageNumberText.toIntOrNull() ?: pageOrder).coerceIn(1, 2000)

                    val pageParagraphs = pageData.paragraphs
                        .filter { it.text.isNotBlank() }
                        .map { block ->
                            val paraId = "para_${(globalOrderIndex + 1).toString().padStart(4, '0')}"
                            val p = BookParagraph(
                                id = paraId,
                                userId = currentUserId,
                                bookId = bookId,
                                chapterId = chapterId,
                                pageId = pageId,
                                pageNumber = parsedPageNum.toLong(),
                                orderIndex = globalOrderIndex,
                                blockType = block.blockType.name,
                                text = block.text.trim(),
                                difficultWords = block.difficultWords,
                                bboxTop = block.bboxTop,
                                bboxLeft = block.bboxLeft,
                                bboxBottom = block.bboxBottom,
                                bboxRight = block.bboxRight,
                                completed = false,
                                bookmarked = false
                            )
                            globalOrderIndex++
                            p
                        }

                    if (pageParagraphs.isEmpty()) {
                        _errorMessage.value = "Page $pageOrder has no text left after editing. Please enter text or go back and remove it."
                        return@launch
                    }
                    analyzedParagraphs.addAll(pageParagraphs)

                    val updatedChapter = if (existingChapter == null) {
                        BookChapter(
                            id = chapterId,
                            userId = currentUserId,
                            bookId = bookId,
                            chapterNumber = (chaptersMap.size + 1).toLong(),
                            title = chapterKey,
                            completed = false,
                            totalParagraphs = pageParagraphs.size.toLong(),
                            completedParagraphs = 0L
                        )
                    } else {
                        existingChapter.copy(
                            totalParagraphs = existingChapter.totalParagraphs + pageParagraphs.size.toLong()
                        )
                    }
                    chaptersMap[chapterKey] = updatedChapter

                    val combinedRawText = pageParagraphs.joinToString("\n\n") { it.text }
                    analyzedPages.add(
                        BookPage(
                            id = pageId,
                            userId = currentUserId,
                            bookId = bookId,
                            chapterId = chapterId,
                            pageNumber = parsedPageNum.toLong(),
                            chapterTitle = chapterKey,
                            localImagePath = draft.localImagePath,
                            rawText = combinedRawText,
                            diagramsSummary = pageData.diagramsSummary,
                            tablesSummary = pageData.tablesSummary,
                            exercises = pageData.exercises,
                            completed = false
                        )
                    )
                }

                val finalTitle = suggestedTitle.ifBlank { "My Scanned Textbook" }
                val finalSubject = suggestedSubject.ifBlank { "General" }
                val book = ScannedBook(
                    id = bookId,
                    userId = currentUserId,
                    title = finalTitle,
                    subject = finalSubject,
                    studentClass = profile.studentClass,
                    board = profile.board,
                    totalPages = analyzedPages.size.toLong(),
                    completedPages = 0L,
                    totalParagraphs = analyzedParagraphs.size.toLong(),
                    completedParagraphs = 0L,
                    coverImagePath = pagesToSave.firstOrNull()?.localImagePath
                )

                val saveResult = repository.saveScannedBookWithContent(
                    userId = currentUserId,
                    bookId = bookId,
                    book = book,
                    chapters = chaptersMap.values.toList(),
                    pages = analyzedPages,
                    paragraphs = analyzedParagraphs
                )

                saveResult.onSuccess { savedBookId ->
                    val firstChapter = chaptersMap.values.firstOrNull()
                    val firstPage = analyzedPages.firstOrNull()
                    repository.updateIntelligentMemory(
                        userId = currentUserId,
                        lastBookId = savedBookId,
                        lastChapterId = firstChapter?.id,
                        lastBookTitle = finalTitle,
                        lastChapterTitle = firstChapter?.title,
                        lastPageIndex = firstPage?.pageNumber?.toInt() ?: 1,
                        lastParagraphIndex = 0,
                        lastTeachingStep = "READING"
                    )
                    // Reset scanner state for next scan
                    recognitionJobs.values.forEach { it.cancel() }
                    recognitionJobs.clear()
                    _draftPages.value = emptyList()
                    _recognizedPages.value = emptyMap()
                    _pageStatuses.value = emptyMap()
                    _isVerificationStep.value = false
                    _customBookTitle.value = ""
                    _customSubject.value = ""
                    activeBookFolderId = "book_${UUID.randomUUID().toString().take(10)}"
                    onBookSaved(savedBookId)
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to save scanned book."
                }
            } finally {
                _isSavingBook.value = false
            }
        }
    }
}
