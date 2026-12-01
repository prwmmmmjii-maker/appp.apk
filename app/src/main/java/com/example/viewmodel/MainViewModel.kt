package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TuitionRepository
import com.example.model.QaHistoryEntry
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.model.TeacherVoicePreset
import com.example.model.TeachingLanguage
import com.example.model.UiState
import com.example.voice.TeacherVoiceManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"
private const val STOP_TIMEOUT_MS = 5000L

enum class GreetingStatus {
    IDLE,
    PENDING_PLAYBACK,
    PLAYING,
    COMPLETED
}

class MainViewModel(
    private val repository: TuitionRepository,
    val currentUserId: String
) : ViewModel() {

    val profileState: StateFlow<UiState<StudentProfile?>> =
        repository.observeStudentProfile(currentUserId)
            .map<StudentProfile?, UiState<StudentProfile?>> { UiState.Success(it) }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing student profile", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load profile."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val booksState: StateFlow<UiState<List<ScannedBook>>> =
        repository.observeBooks(currentUserId)
            .map<List<ScannedBook>, UiState<List<ScannedBook>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing books", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load library."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val qaHistoryState: StateFlow<UiState<List<QaHistoryEntry>>> =
        repository.observeQaHistory(currentUserId)
            .map<List<QaHistoryEntry>, UiState<List<QaHistoryEntry>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing Q&A history", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load Q&A history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _greetingStatus = MutableStateFlow(GreetingStatus.IDLE)
    val greetingStatus: StateFlow<GreetingStatus> = _greetingStatus.asStateFlow()

    private var hasDispatchedSessionGreeting = false
    private var isFirstLoginSession = false

    fun markFirstLoginProfileCreated() {
        isFirstLoginSession = true
    }

    fun buildLoginGreetingText(profile: StudentProfile?, isFirstLogin: Boolean): String {
        val rawName = profile?.studentName?.trim().orEmpty()
        if (rawName.isBlank()) {
            return "Namaste! Welcome to your learning class."
        }
        return if (isFirstLogin) {
            "Namaste, $rawName! Welcome! I am your personal AI teacher. Let's make learning easy and interesting together."
        } else {
            "Namaste, $rawName! Welcome back. I am your personal AI tuition teacher. What would you like to study today?"
        }
    }

    fun triggerLoginGreetingIfNeeded(
        profile: StudentProfile?,
        voiceManager: TeacherVoiceManager
    ) {
        if (hasDispatchedSessionGreeting) return
        hasDispatchedSessionGreeting = true

        val preset = TeacherVoicePreset.fromRaw(profile?.preferredVoice)
        val rate = (profile?.speechRate ?: 0.9).toFloat().coerceIn(0.6f, 1.6f)
        val lang = TeachingLanguage.fromRaw(profile?.preferredLanguage)
        // Always speak English/Hinglish greeting clearly with selected female voice
        voiceManager.configureVoice(preset, rate, if (lang == TeachingLanguage.HINDI) TeachingLanguage.ENGLISH else lang)

        val greetingText = buildLoginGreetingText(profile, isFirstLoginSession)
        _greetingStatus.value = GreetingStatus.PENDING_PLAYBACK

        voiceManager.speak(
            text = greetingText,
            language = TeachingLanguage.ENGLISH,
            onStart = {
                // Only mark active/completed once audio playback actually starts
                _greetingStatus.value = GreetingStatus.PLAYING
            },
            onComplete = {
                if (_greetingStatus.value == GreetingStatus.PLAYING) {
                    _greetingStatus.value = GreetingStatus.COMPLETED
                }
            }
        )
    }

    fun saveStudentProfile(
        studentName: String,
        studentClass: Int,
        board: String,
        language: TeachingLanguage,
        voicePreset: TeacherVoicePreset,
        speechRate: Double,
        isNewProfile: Boolean = false,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            _actionMessage.value = null
            if (isNewProfile) {
                isFirstLoginSession = true
            }
            val result = repository.saveOrUpdateProfile(
                userId = currentUserId,
                studentName = studentName,
                studentClass = studentClass,
                board = board,
                preferredLanguage = language.label,
                preferredVoice = voicePreset.id,
                speechRate = speechRate
            )
            _isSaving.value = false
            result.onSuccess {
                _actionMessage.value = "Profile saved!"
                onSaved()
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Could not save profile."
            }
        }
    }

    fun deleteBook(bookId: String, context: Context) {
        viewModelScope.launch {
            val result = repository.deleteBook(currentUserId, bookId, context.applicationContext)
            result.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to delete book."
            }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
}
