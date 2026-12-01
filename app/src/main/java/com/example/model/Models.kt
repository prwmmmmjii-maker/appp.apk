package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TeachingLanguage(val label: String, val displayLabel: String) {
    ENGLISH("English", "English"),
    HINDI("Hindi", "हिन्दी (Hindi)"),
    HINGLISH("Hinglish", "Hinglish (Mix)");

    companion object {
        fun fromRaw(raw: String?): TeachingLanguage =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: HINGLISH
    }
}

enum class TeacherVoicePreset(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val preferredLocaleTag: String,
    val defaultPitch: Float
) {
    PRIYA(
        id = "Priya",
        displayName = "Priya Ma'am",
        subtitle = "Warm Indian English",
        preferredLocaleTag = "en-IN",
        defaultPitch = 1.06f
    ),
    ANANYA(
        id = "Ananya",
        displayName = "Ananya Ma'am",
        subtitle = "Gentle Hindi & Hinglish",
        preferredLocaleTag = "hi-IN",
        defaultPitch = 1.08f
    ),
    MEERA(
        id = "Meera",
        displayName = "Meera Ma'am",
        subtitle = "Clear & Calm Tutor",
        preferredLocaleTag = "en-IN",
        defaultPitch = 1.02f
    );

    companion object {
        fun fromRaw(raw: String?): TeacherVoicePreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: PRIYA
    }
}

enum class BlockType {
    HEADING, PARAGRAPH, DIAGRAM, TABLE, EXERCISE;

    companion object {
        fun fromRaw(raw: String?): BlockType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PARAGRAPH
    }
}

enum class TeachingStep(val stepNumber: Int, val title: String) {
    READING(1, "Reading"),
    LISTENING(2, "Listening"),
    EXPLANATION(3, "Explanation"),
    UNDERSTANDING_EXAMPLE(4, "Example"),
    CHECK_UNDERSTANDING(5, "Check"),
    COMPLETED(6, "Done");

    companion object {
        fun fromRaw(raw: String?): TeachingStep =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: READING
    }
}

enum class AvatarExpression {
    IDLE, SPEAKING, LISTENING, ENCOURAGING, THINKING
}

@Keep
@IgnoreExtraProperties
data class StudentProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studentName: String = "",
    val studentClass: Long = 6L,
    val board: String = "CBSE",
    val preferredLanguage: String = TeachingLanguage.HINGLISH.label,
    val preferredVoice: String = TeacherVoicePreset.PRIYA.id,
    val speechRate: Double = 0.9,
    val lastBookId: String? = null,
    val lastChapterId: String? = null,
    val lastPageIndex: Long? = null,
    val lastParagraphIndex: Long? = null,
    val lastTeachingStep: String? = null,
    val lastBookTitle: String? = null,
    val lastChapterTitle: String? = null,
    val totalStudySeconds: Long = 0L,
    val completedParagraphsCount: Long = 0L,
    val completedPagesCount: Long = 0L,
    val completedChaptersCount: Long = 0L,
    val difficultTopics: List<String> = emptyList(),
    val recentQuestions: List<String> = emptyList(),
    val revisionTopics: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScannedBook(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "",
    val studentClass: Long = 6L,
    val board: String = "CBSE",
    val totalPages: Long = 0L,
    val completedPages: Long = 0L,
    val totalParagraphs: Long = 0L,
    val completedParagraphs: Long = 0L,
    val coverImagePath: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BookChapter(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val chapterNumber: Long = 1L,
    val title: String = "",
    val summary: String? = null,
    val quickRecap: String? = null,
    val homeworkHelp: String? = null,
    val completed: Boolean = false,
    val totalParagraphs: Long = 0L,
    val completedParagraphs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BookPage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val chapterId: String = "",
    val pageNumber: Long = 1L,
    val chapterTitle: String = "",
    val localImagePath: String? = null,
    val rawText: String = "",
    val diagramsSummary: String? = null,
    val tablesSummary: String? = null,
    val exercises: List<String> = emptyList(),
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BookParagraph(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val chapterId: String = "",
    val pageId: String = "",
    val pageNumber: Long = 1L,
    val orderIndex: Long = 0L,
    val blockType: String = BlockType.PARAGRAPH.name,
    val text: String = "",
    val explanationEn: String? = null,
    val explanationHi: String? = null,
    val explanationHinglish: String? = null,
    val exampleText: String? = null,
    val difficultWords: List<String> = emptyList(),
    val bboxTop: Double = 0.0,
    val bboxLeft: Double = 0.0,
    val bboxBottom: Double = 0.0,
    val bboxRight: Double = 0.0,
    val completed: Boolean = false,
    val bookmarked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun explanationFor(language: TeachingLanguage): String? = when (language) {
        TeachingLanguage.ENGLISH -> explanationEn
        TeachingLanguage.HINDI -> explanationHi
        TeachingLanguage.HINGLISH -> explanationHinglish
    }
}

@Keep
@IgnoreExtraProperties
data class QaHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val chapterId: String = "",
    val paragraphId: String = "",
    val pageNumber: Long = 0L,
    val question: String = "",
    val answer: String = "",
    val language: String = TeachingLanguage.HINGLISH.label,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class ScannedDraftPage(
    val id: String,
    val localImagePath: String,
    val rotationDegrees: Int = 0,
    val enhanced: Boolean = true,
    val autoCropped: Boolean = true
)

data class ConversationTurn(
    val id: String,
    val isTeacher: Boolean,
    val text: String,
    val stepLabel: String? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
