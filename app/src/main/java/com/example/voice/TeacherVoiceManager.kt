package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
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

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String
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
    private var pendingOnComplete: (() -> Unit)? = null

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                discoverFemaleVoices()
                applyVoiceConfiguration(currentVoicePreset, currentSpeechRate, lastSpokenLanguage)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        scope.launch {
                            _isSpeaking.value = true
                            _isPaused.value = false
                            startSpeakingPulse()
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        scope.launch {
                            _isSpeaking.value = false
                            _spokenWordRange.value = null
                            stopPulse()
                            val callback = pendingOnComplete
                            pendingOnComplete = null
                            callback?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        scope.launch {
                            _isSpeaking.value = false
                            _spokenWordRange.value = null
                            stopPulse()
                            pendingOnComplete = null
                        }
                    }

                    override fun onRangeStart(
                        utteranceId: String?,
                        start: Int,
                        end: Int,
                        frame: Int
                    ) {
                        scope.launch {
                            val adjustedStart = currentTextOffset + start
                            val adjustedEnd = currentTextOffset + end
                            _spokenWordRange.value = adjustedStart until adjustedEnd
                            // Boost lip-sync pulse on word boundaries for natural mouth cadence
                            _speechPulseAmplitude.value = (0.55f + ((end - start).coerceIn(1, 10) / 16f)).coerceAtMost(1f)
                        }
                    }
                })
            } else {
                Log.w(TAG, "TextToSpeech init failed with status $status")
            }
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
                (lang == "en" || lang == "hi") &&
                    !voice.name.contains("male", ignoreCase = true) ||
                    voice.name.contains("female", ignoreCase = true)
            }
            .sortedByDescending { voice ->
                val tag = voice.locale.toLanguageTag()
                when {
                    tag.equals("en-IN", true) -> 4
                    tag.equals("hi-IN", true) -> 3
                    tag.startsWith("en") -> 2
                    else -> 1
                }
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
            engine.setLanguage(Locale.UK)
        }
        // Pick an Indian English or Hindi female voice when available
        val bestVoice: Voice? = try {
            engine.voices?.firstOrNull { v ->
                v.locale.language == targetLocale.language &&
                    (v.locale.country.equals("IN", ignoreCase = true) ||
                        v.name.contains("female", ignoreCase = true) ||
                        v.name.contains("in", ignoreCase = true))
            } ?: engine.voices?.firstOrNull { v ->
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
        onComplete: (() -> Unit)? = null
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }
        lastSpokenText = cleanText
        lastSpokenLanguage = language
        currentTextOffset = startOffset
        pendingOnComplete = onComplete

        if (_isMuted.value || !ttsReady) {
            _isSpeaking.value = false
            return
        }

        // Detect Devanagari script for automatic Hindi pronunciation in Hinglish mode
        val hasHindiScript = cleanText.any { it in '\u0900'..'\u097F' }
        val effectiveLang = if (hasHindiScript) TeachingLanguage.HINDI else language
        applyVoiceConfiguration(currentVoicePreset, currentSpeechRate, effectiveLang)

        _isPaused.value = false
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        pendingOnComplete = null
        tts?.stop()
        _isSpeaking.value = false
        _isPaused.value = false
        _spokenWordRange.value = null
        stopPulse()
    }

    fun pauseSpeaking() {
        if (_isSpeaking.value) {
            tts?.stop()
            _isSpeaking.value = false
            _isPaused.value = true
            stopPulse()
        }
    }

    fun resumeSpeaking() {
        if (_isPaused.value && lastSpokenText.isNotBlank()) {
            val resumeSlice = if (currentTextOffset < lastSpokenText.length) {
                lastSpokenText.substring(currentTextOffset)
            } else lastSpokenText
            speak(resumeSlice, lastSpokenLanguage, currentTextOffset, pendingOnComplete)
        }
    }

    fun replayLast() {
        if (lastSpokenText.isNotBlank()) {
            speak(lastSpokenText, lastSpokenLanguage, 0, null)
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
        // Real-time interruption: stop teacher speech immediately!
        stopSpeaking()
        startListening(language, longReadingMode, onResult)
    }

    fun startListening(
        language: TeachingLanguage,
        longReadingMode: Boolean = false,
        onResult: (String) -> Unit
    ) {
        _voiceError.value = null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceError.value = "Speech recognition is not available on this device. You can type your response below."
            return
        }
        try {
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
                        if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            _voiceError.value = "Couldn't hear clearly (code $error). Try speaking closer or type below."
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
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Allow natural pauses when reading a paragraph aloud
                val silenceMs = if (longReadingMode) 2600L else 1800L
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            }
            speechRecognizer?.startListening(intent)
            _isListening.value = true
        } catch (e: Exception) {
            Log.e(TAG, "SpeechRecognizer error", e)
            _isListening.value = false
            _voiceError.value = e.localizedMessage ?: "Microphone failed to start."
        }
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
                // Smooth natural speech cadence modulated with word boundary boosts
                val base = 0.35f + 0.35f * ((sin(tick.toDouble()) + 1.0) / 2.0).toFloat()
                _speechPulseAmplitude.value = (_speechPulseAmplitude.value * 0.45f + base * 0.55f).coerceIn(0.1f, 1f)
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
