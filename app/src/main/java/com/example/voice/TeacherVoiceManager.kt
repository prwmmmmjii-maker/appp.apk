package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.TeacherVoicePreset
import com.example.model.TeachingLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

private const val TAG = "TeacherVoiceManager"
private val MALE_WORD_REGEX = Regex("\\bmale\\b", RegexOption.IGNORE_CASE)

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String
)

private data class PendingUtterance(
    val text: String,
    val language: TeachingLanguage,
    val startOffset: Int,
    val onStart: (() -> Unit)?,
    val onComplete: (() -> Unit)?
)

class TeacherVoiceManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var pulseJob: Job? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _speechPulseAmplitude = MutableStateFlow(0f)
    val speechPulseAmplitude: StateFlow<Float> = _speechPulseAmplitude.asStateFlow()

    private val _spokenWordRange = MutableStateFlow<IntRange?>(null)
    val spokenWordRange: StateFlow<IntRange?> = _spokenWordRange.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private var lastSpokenText: String = ""
    private var lastSpokenLanguage: TeachingLanguage = TeachingLanguage.HINGLISH
    private var currentVoicePreset: TeacherVoicePreset = TeacherVoicePreset.PRIYA
    private var currentSpeechRate: Float = 0.9f
    private var currentTextOffset: Int = 0
    private var lastSpokenCharIndex: Int = 0

    private var activeUtteranceId: String? = null
    private var pendingOnStart: (() -> Unit)? = null
    private var pendingOnComplete: (() -> Unit)? = null
    private var savedOnCompleteForResume: (() -> Unit)? = null
    private var queuedBeforeInit: PendingUtterance? = null

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                scope.launch {
                    if (status == TextToSpeech.SUCCESS) {
                        ttsReady = true
                        discoverFemaleVoices()
                        applyVoiceConfiguration(currentVoicePreset, currentSpeechRate, lastSpokenLanguage)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                scope.launch {
                                    if (utteranceId != activeUtteranceId) return@launch
                                    _isSpeaking.value = true
                                    _isPaused.value = false
                                    _voiceError.value = null
                                    startSpeakingPulse()
                                    val startCb = pendingOnStart
                                    pendingOnStart = null
                                    startCb?.invoke()
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                scope.launch {
                                    if (utteranceId != activeUtteranceId || _isPaused.value) return@launch
                                    activeUtteranceId = null
                                    _isSpeaking.value = false
                                    _spokenWordRange.value = null
                                    stopPulse()
                                    val callback = pendingOnComplete
                                    pendingOnComplete = null
                                    pendingOnStart = null
                                    callback?.invoke()
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                scope.launch {
                                    if (utteranceId != activeUtteranceId) return@launch
                                    activeUtteranceId = null
                                    _isSpeaking.value = false
                                    _spokenWordRange.value = null
                                    stopPulse()
                                    pendingOnStart = null
                                    pendingOnComplete = null
                                    _voiceError.value = "Audio playback failed on this device."
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                scope.launch {
                                    if (utteranceId != activeUtteranceId) return@launch
                                    activeUtteranceId = null
                                    _isSpeaking.value = false
                                    _spokenWordRange.value = null
                                    stopPulse()
                                    pendingOnStart = null
                                    pendingOnComplete = null
                                    _voiceError.value = "Audio playback failed (code $errorCode)."
                                }
                            }

                            override fun onRangeStart(
                                utteranceId: String?,
                                start: Int,
                                end: Int,
                                frame: Int
                            ) {
                                scope.launch {
                                    if (utteranceId != activeUtteranceId) return@launch
                                    val adjustedStart = currentTextOffset + start
                                    val adjustedEnd = currentTextOffset + end
                                    lastSpokenCharIndex = adjustedStart
                                    _spokenWordRange.value = adjustedStart until adjustedEnd
                                    _speechPulseAmplitude.value =
                                        (0.55f + ((end - start).coerceIn(1, 10) / 16f)).coerceAtMost(1f)
                                }
                            }
                        })

                        val queued = queuedBeforeInit
                        queuedBeforeInit = null
                        if (queued != null && !_isMuted.value) {
                            speak(
                                text = queued.text,
                                language = queued.language,
                                startOffset = queued.startOffset,
                                onStart = queued.onStart,
                                onComplete = queued.onComplete
                            )
                        }
                    } else {
                        Log.w(TAG, "TextToSpeech init failed with status $status")
                        _voiceError.value = "Text-to-speech engine is not available on this device."
                        queuedBeforeInit = null
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
            _voiceError.value = "Unable to initialize voice output."
        }
    }

    private fun discoverFemaleVoices() {
        val engineVoices = try {
            tts?.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val filtered = engineVoices
            .filter { voice ->
                val lang = voice.locale.language.lowercase()
                val explicitlyMale = MALE_WORD_REGEX.containsMatchIn(voice.name)
                (lang == "en" || lang == "hi") && !explicitlyMale
            }
            .sortedByDescending { voice ->
                val tag = voice.locale.toLanguageTag()
                val femaleHint = if (isLikelyFemaleVoice(voice)) 2 else 0
                val localeScore = when {
                    tag.equals("en-IN", true) -> 4
                    tag.equals("hi-IN", true) -> 3
                    tag.startsWith("en") -> 2
                    else -> 1
                }
                localeScore + femaleHint
            }
            .take(8)
            .map { v ->
                TtsVoiceOption(
                    name = v.name,
                    displayLabel = "${v.locale.displayLanguage} (${v.locale.country.ifBlank { "Global" }})",
                    localeTag = v.locale.toLanguageTag()
                )
            }
        _availableVoices.value = filtered
    }

    private fun isLikelyFemaleVoice(voice: Voice): Boolean {
        val name = voice.name.lowercase()
        val features = try {
            voice.features.joinToString(" ").lowercase()
        } catch (_: Exception) {
            ""
        }
        return name.contains("female") ||
            features.contains("female") ||
            name.contains("ena") ||
            name.contains("enc") ||
            name.contains("hia") ||
            name.contains("hie") ||
            name.contains("-sfb-")
    }

    fun configureVoice(preset: TeacherVoicePreset, speechRate: Float, language: TeachingLanguage) {
        currentVoicePreset = preset
        currentSpeechRate = speechRate.coerceIn(0.5f, 2.0f)
        lastSpokenLanguage = language
        if (ttsReady) {
            applyVoiceConfiguration(preset, currentSpeechRate, language)
        }
    }

    private fun applyVoiceConfiguration(
        preset: TeacherVoicePreset,
        rate: Float,
        language: TeachingLanguage
    ) {
        val engine = tts ?: return
        val targetLocale = when {
            language == TeachingLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
            preset == TeacherVoicePreset.ANANYA -> Locale.forLanguageTag("hi-IN")
            else -> Locale.forLanguageTag("en-IN")
        }
        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = engine.setLanguage(Locale.forLanguageTag("en-IN"))
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.UK)
            }
        }
        val bestVoice: Voice? = try {
            val candidates = engine.voices.orEmpty()
                .filter { v -> !MALE_WORD_REGEX.containsMatchIn(v.name) }
            candidates
                .filter { v ->
                    v.locale.language == targetLocale.language &&
                        v.locale.country.equals("IN", ignoreCase = true)
                }
                .maxByOrNull { v -> if (isLikelyFemaleVoice(v)) 10 else 1 }
                ?: candidates
                    .filter { v -> v.locale.language == targetLocale.language }
                    .maxByOrNull { v -> if (isLikelyFemaleVoice(v)) 10 else 1 }
                ?: candidates.firstOrNull { v ->
                    v.locale.language == "en" && v.locale.country.equals("IN", ignoreCase = true)
                }
        } catch (_: Exception) {
            null
        }
        if (bestVoice != null) {
            engine.voice = bestVoice
        }
        engine.setPitch(preset.defaultPitch)
        engine.setSpeechRate(rate)
    }

    fun speak(
        text: String,
        language: TeachingLanguage = lastSpokenLanguage,
        startOffset: Int = 0,
        onStart: (() -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }
        if (startOffset == 0) {
            lastSpokenText = cleanText
            lastSpokenCharIndex = 0
        }
        lastSpokenLanguage = language
        currentTextOffset = startOffset
        savedOnCompleteForResume = null

        if (_isMuted.value) {
            activeUtteranceId = null
            _isSpeaking.value = false
            _isPaused.value = false
            return
        }

        if (!ttsReady) {
            queuedBeforeInit = PendingUtterance(
                text = cleanText,
                language = language,
                startOffset = startOffset,
                onStart = onStart,
                onComplete = onComplete
            )
            return
        }

        // Prevent overlapping audio & stop active listening before teacher speaks
        stopListening()
        _isPaused.value = false
        pendingOnStart = onStart
        pendingOnComplete = onComplete

        val hasHindiScript = cleanText.any { it in '\u0900'..'\u097F' }
        val effectiveLang = if (hasHindiScript) TeachingLanguage.HINDI else language
        applyVoiceConfiguration(currentVoicePreset, currentSpeechRate, effectiveLang)

        val toSpeak = cleanText.take(3800)
        val utteranceId = UUID.randomUUID().toString()
        activeUtteranceId = utteranceId
        val result = tts?.speak(toSpeak, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            activeUtteranceId = null
            pendingOnStart = null
            pendingOnComplete = null
            _isSpeaking.value = false
            _voiceError.value = "Could not start voice playback."
        }
    }

    fun stopSpeaking() {
        queuedBeforeInit = null
        activeUtteranceId = null
        pendingOnStart = null
        pendingOnComplete = null
        savedOnCompleteForResume = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
        _isPaused.value = false
        _spokenWordRange.value = null
        stopPulse()
    }

    fun pauseSpeaking() {
        if (_isSpeaking.value) {
            _isPaused.value = true
            savedOnCompleteForResume = pendingOnComplete
            pendingOnComplete = null
            pendingOnStart = null
            activeUtteranceId = null
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            _isSpeaking.value = false
            stopPulse()
        }
    }

    fun resumeSpeaking() {
        if (_isPaused.value && lastSpokenText.isNotBlank()) {
            val safeIndex = lastSpokenCharIndex.coerceIn(0, (lastSpokenText.length - 1).coerceAtLeast(0))
            val resumeSlice = lastSpokenText.substring(safeIndex).trimStart()
            val adjustedOffset = lastSpokenText.length - resumeSlice.length
            val completeCb = savedOnCompleteForResume
            savedOnCompleteForResume = null
            _isPaused.value = false
            if (resumeSlice.isNotEmpty()) {
                speak(
                    text = resumeSlice,
                    language = lastSpokenLanguage,
                    startOffset = adjustedOffset,
                    onComplete = completeCb
                )
            } else {
                completeCb?.invoke()
            }
        }
    }

    fun replayLast() {
        if (lastSpokenText.isNotBlank()) {
            speak(lastSpokenText, lastSpokenLanguage, 0, null, null)
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        if (next) stopSpeaking()
    }

    fun interruptAndStartListening(
        language: TeachingLanguage,
        longReadingMode: Boolean = false,
        onResult: (String) -> Unit
    ) {
        stopSpeaking()
        startListening(language, longReadingMode, onResult)
    }

    fun startListening(
        language: TeachingLanguage,
        longReadingMode: Boolean = false,
        onResult: (String) -> Unit
    ) {
        _voiceError.value = null
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            _voiceError.value = "Microphone permission is required for voice interaction. Please grant permission or type below."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceError.value = "Speech recognition service is not installed on this device. Please type your response below."
            return
        }
        try {
            stopSpeaking()
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                        _partialTranscript.value = ""
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                        _speechPulseAmplitude.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _speechPulseAmplitude.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _speechPulseAmplitude.value = 0f
                        val message = mapSpeechError(error)
                        if (message != null) {
                            _voiceError.value = message
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _speechPulseAmplitude.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        _partialTranscript.value = best
                        if (best.isNotEmpty()) {
                            onResult(best)
                        } else {
                            _voiceError.value = "Didn't catch anything. Tap the Mic and speak clearly."
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull()?.trim().orEmpty()
                        if (partial.isNotEmpty()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val localeTag = when (language) {
                TeachingLanguage.HINDI -> "hi-IN"
                TeachingLanguage.HINGLISH -> "en-IN"
                TeachingLanguage.ENGLISH -> "en-IN"
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                val silenceMs = if (longReadingMode) 2800L else 1800L
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            }
            speechRecognizer?.startListening(intent)
            _isListening.value = true
        } catch (e: SecurityException) {
            Log.e(TAG, "Microphone permission denied", e)
            _isListening.value = false
            _voiceError.value = "Microphone permission is required. Please allow audio permission in settings."
        } catch (e: Exception) {
            Log.e(TAG, "SpeechRecognizer error", e)
            _isListening.value = false
            _voiceError.value = e.localizedMessage ?: "Microphone failed to start. Please try again."
        }
    }

    private fun mapSpeechError(errorCode: Int): String? = when (errorCode) {
        SpeechRecognizer.ERROR_CLIENT -> null
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the Mic when you are ready to speak."
        SpeechRecognizer.ERROR_NO_MATCH -> "Couldn't understand clearly. Tap the Mic and speak a bit louder, or type below."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Internet connection needed for speech recognition. You can also type your message."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone was busy. Please tap Mic once more."
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Check if another app is using the mic."
        else -> "Voice input error (code $errorCode). Please tap Mic again or type below."
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _isListening.value = false
        _speechPulseAmplitude.value = 0f
    }

    fun clearVoiceError() {
        _voiceError.value = null
    }

    private fun startSpeakingPulse() {
        pulseJob?.cancel()
        pulseJob = scope.launch {
            var tick = 0f
            while (isActive && _isSpeaking.value) {
                val base = 0.35f + 0.35f * ((sin(tick.toDouble()) + 1.0) / 2.0).toFloat()
                _speechPulseAmplitude.value =
                    (_speechPulseAmplitude.value * 0.45f + base * 0.55f).coerceIn(0.1f, 1f)
                tick += 0.65f
                delay(60L)
            }
            _speechPulseAmplitude.value = 0f
        }
    }

    private fun stopPulse() {
        pulseJob?.cancel()
        pulseJob = null
        _speechPulseAmplitude.value = 0f
    }

    fun release() {
        stopSpeaking()
        try {
            speechRecognizer?.destroy()
            tts?.shutdown()
        } catch (_: Exception) {
        }
    }
}
