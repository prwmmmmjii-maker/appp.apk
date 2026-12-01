package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.model.BlockType
import com.example.model.BookParagraph
import com.example.model.QaHistoryEntry
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.model.TeachingLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private const val TAG = "GeminiTutorRepo"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val SCAN_TIMEOUT_MS = 45_000L
private const val TUTOR_TIMEOUT_MS = 40_000L

enum class PageReadabilityStatus {
    CLEAR,
    ROTATE_90_CW,
    ROTATE_180,
    ROTATE_270_CW,
    BLURRY_OR_UNREADABLE;

    companion object {
        fun fromRaw(raw: String?): PageReadabilityStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CLEAR
    }
}

data class AnalyzedBlock(
    val blockType: BlockType,
    val text: String,
    val difficultWords: List<String>,
    val bboxTop: Double,
    val bboxLeft: Double,
    val bboxBottom: Double,
    val bboxRight: Double
)

data class AnalyzedPageResult(
    val readabilityStatus: PageReadabilityStatus,
    val readabilityIssue: String?,
    val bookTitleSuggestion: String,
    val subject: String,
    val chapterTitle: String,
    val detectedPageNumber: Int,
    val rawText: String,
    val diagramsSummary: String?,
    val tablesSummary: String?,
    val exercises: List<String>,
    val blocks: List<AnalyzedBlock>
)

data class ParagraphExplanationResult(
    val explanation: String,
    val everydayExample: String,
    val checkPrompt: String,
    val difficultWords: List<String>
)

data class ReadingEvaluationResult(
    val completedReading: Boolean,
    val feedback: String,
    val correctedWordTip: String?
)

data class TeacherConversationResult(
    val intent: String,
    val spokenReply: String,
    val flagDifficultTopic: Boolean
)

data class ChapterRevisionResult(
    val summary: String,
    val quickRecap: String,
    val homeworkHelp: String
)

class GeminiTutorRepository(
    private val appContext: Context? = null
) {

    private val pageScanSchema = Schema.obj(
        properties = mapOf(
            "readabilityStatus" to Schema.enumeration(
                listOf("CLEAR", "ROTATE_90_CW", "ROTATE_180", "ROTATE_270_CW", "BLURRY_OR_UNREADABLE"),
                description = "Whether text is upright & readable (CLEAR), needs clockwise rotation to become upright (ROTATE_90_CW, ROTATE_180, ROTATE_270_CW), or is too blurry/unreadable (BLURRY_OR_UNREADABLE)"
            ),
            "readabilityIssue" to Schema.string(
                description = "Short explanation if blurry, dark, cropped, or unreadable, else null",
                nullable = true
            ),
            "bookTitleSuggestion" to Schema.string("Textbook title or main topic printed on page, or 'Scanned Textbook' if not visible"),
            "subject" to Schema.string("Subject such as Science, Mathematics, Social Studies, English, Hindi"),
            "chapterTitle" to Schema.string("Detected chapter name/heading on this page, or 'Chapter 1' if not shown"),
            "detectedPageNumber" to Schema.integer("Printed page number visible on the page, or fallback scan order"),
            "diagramsSummary" to Schema.string("Concise description of labeled diagrams/figures on this page if present, else null", nullable = true),
            "tablesSummary" to Schema.string("Summary of tables on this page if present, else null", nullable = true),
            "exercises" to Schema.array(Schema.string(), "Exact exercise/homework questions visible on this page"),
            "blocks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "blockType" to Schema.enumeration(listOf("HEADING", "PARAGRAPH", "DIAGRAM", "TABLE", "EXERCISE")),
                        "text" to Schema.string("Verbatim printed text of this block in exact original spelling and punctuation"),
                        "difficultWords" to Schema.array(Schema.string(), "1 to 3 difficult words from this block in 'Word - simple meaning' format"),
                        "bboxTop" to Schema.double("Normalized top coordinate 0..1000"),
                        "bboxLeft" to Schema.double("Normalized left coordinate 0..1000"),
                        "bboxBottom" to Schema.double("Normalized bottom coordinate 0..1000"),
                        "bboxRight" to Schema.double("Normalized right coordinate 0..1000")
                    )
                ),
                description = "All blocks on this single page in strict top-to-bottom reading order"
            )
        ),
        optionalProperties = listOf("readabilityIssue", "diagramsSummary", "tablesSummary")
    )

    private val explanationSchema = Schema.obj(
        properties = mapOf(
            "explanation" to Schema.string("Warm, slow, crystal-clear spoken explanation of ONLY this exact paragraph"),
            "everydayExample" to Schema.string("One concrete everyday-life example for an Indian school student"),
            "checkPrompt" to Schema.string("Warm check-in question asking if the student understood"),
            "difficultWords" to Schema.array(Schema.string(), "Key difficult words from the paragraph with simple meanings")
        )
    )

    private val readingEvalSchema = Schema.obj(
        properties = mapOf(
            "completedReading" to Schema.boolean("True if the student read most/all of the paragraph or indicated they finished"),
            "feedback" to Schema.string("Warm, encouraging spoken praise from Vidya Ma'am"),
            "correctedWordTip" to Schema.string("Gentle, polite pronunciation tip if needed, else null", nullable = true)
        ),
        optionalProperties = listOf("correctedWordTip")
    )

    private val conversationSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                listOf("EXPLAIN_AGAIN", "GIVE_EXAMPLE", "NEXT_PARAGRAPH", "READ_SENTENCE", "YES_UNDERSTOOD", "NO_REPEAT", "ANSWER_QUESTION")
            ),
            "spokenReply" to Schema.string("Natural, warm, conversational reply grounded in the current textbook page and paragraph"),
            "flagDifficultTopic" to Schema.boolean("True if the student asked for simpler explanation or struggled")
        )
    )

    private val revisionSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string("Structured chapter summary covering only what is in the scanned chapter"),
            "quickRecap" to Schema.string("Short 4-5 sentence quick memory recap"),
            "homeworkHelp" to Schema.string("Step-by-step explanations and answers for the textbook exercises")
        )
    )

    private val pageScanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.0f
                responseMimeType = "application/json"
                responseSchema = pageScanSchema
            },
            systemInstruction = content {
                text(
                    "You are a precision textbook OCR and educational layout parser. " +
                        "STRICT RULES: Extract ONLY exact printed words visible in the single provided page image. " +
                        "NEVER invent missing words, NEVER guess blurry words, and NEVER skip paragraphs. " +
                        "Preserve original spelling, punctuation, numbers, and exact top-to-bottom reading order. " +
                        "If the page is rotated or upside down, report ROTATE_90_CW / ROTATE_180 / ROTATE_270_CW in readabilityStatus. " +
                        "If the photo is too blurry, dark, or cropped to read reliably, set readabilityStatus to BLURRY_OR_UNREADABLE with an empty blocks array and explain why in readabilityIssue."
                )
            }
        )
    }

    private val explanationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.35f
                responseMimeType = "application/json"
                responseSchema = explanationSchema
            },
            systemInstruction = content {
                text(
                    "You are Vidya Ma'am, an experienced, patient female Indian tuition teacher. " +
                        "Explain strictly the exact recognized textbook paragraph provided — never drift to unrelated topics. " +
                        "Speak naturally in warm Indian English, pure conversational Hindi (Devanagari), or Hinglish depending on the requested language. " +
                        "Match vocabulary to the student's class and board."
                )
            }
        )
    }

    private val readingEvalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.3f
                responseMimeType = "application/json"
                responseSchema = readingEvalSchema
            }
        )
    }

    private val conversationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.4f
                responseMimeType = "application/json"
                responseSchema = conversationSchema
            },
            systemInstruction = content {
                text(
                    "You are Vidya Ma'am, a patient, warm female Indian school tuition teacher. " +
                        "Always answer strictly using the provided current textbook page, chapter, and paragraph context. " +
                        "Never invent unrelated textbook facts or randomly switch topics. " +
                        "If the student speaks or writes in Hindi, answer fluently in natural Hindi (Devanagari)."
                )
            }
        )
    }

    private val revisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.3f
                responseMimeType = "application/json"
                responseSchema = revisionSchema
            }
        )
    }

    private fun ensureOnline() {
        val ctx = appContext ?: return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val activeNetwork = cm.activeNetwork
            ?: throw IOException("No internet connection. Please connect to Wi-Fi or mobile data and try again.")
        val caps = cm.getNetworkCapabilities(activeNetwork)
            ?: throw IOException("No internet connection. Please connect to Wi-Fi or mobile data and try again.")
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            throw IOException("Internet access is currently unavailable. Please check your connection.")
        }
    }

    suspend fun analyzeTextbookPage(
        bitmap: Bitmap,
        pageOrder: Int,
        profile: StudentProfile
    ): Result<AnalyzedPageResult> {
        return try {
            ensureOnline()
            val promptText = """
                Class: ${profile.studentClass} (${profile.board} board). Scan sequence #$pageOrder.
                Inspect this single textbook page image carefully:
                1. First check orientation & clarity:
                   - If upright & clearly readable: readabilityStatus = "CLEAR".
                   - If rotated 90° counter-clockwise (needs 90° clockwise turn to read upright): "ROTATE_90_CW".
                   - If upside down (needs 180° turn): "ROTATE_180".
                   - If rotated 90° clockwise (needs 270° clockwise turn): "ROTATE_270_CW".
                   - If blurry, out of focus, too dark, or cut off: "BLURRY_OR_UNREADABLE".
                2. If readable, extract EVERY printed block verbatim in exact top-to-bottom order (HEADING, PARAGRAPH, DIAGRAM, TABLE, EXERCISE).
                3. Do NOT invent or guess missing words. Preserve exact printed spelling and punctuation.
                4. Read the exact printed page number if visible, otherwise use $pageOrder.
                5. Provide normalized bounding boxes (0..1000) and 1-3 difficult words per paragraph.
            """.trimIndent()

            val response = withTimeout(SCAN_TIMEOUT_MS) {
                pageScanModel.generateContent(
                    content {
                        image(bitmap)
                        text(promptText)
                    }
                )
            }
            val jsonStr = response.text ?: throw IllegalStateException("Gemini returned an empty response for page #$pageOrder.")
            val json = JSONObject(jsonStr)
            val status = PageReadabilityStatus.fromRaw(json.optString("readabilityStatus"))
            val issue = json.optString("readabilityIssue", "").takeIf { it.isNotBlank() && it != "null" }

            val blocksJson = json.optJSONArray("blocks")
            val blocks = mutableListOf<AnalyzedBlock>()
            if (blocksJson != null) {
                for (i in 0 until blocksJson.length()) {
                    val item = blocksJson.getJSONObject(i)
                    val wordsArr = item.optJSONArray("difficultWords")
                    val words = if (wordsArr != null) {
                        (0 until wordsArr.length()).mapNotNull { idx ->
                            wordsArr.optString(idx)?.takeIf { w -> w.isNotBlank() }
                        }
                    } else emptyList()
                    val text = item.optString("text", "").trim()
                    if (text.isNotEmpty()) {
                        blocks.add(
                            AnalyzedBlock(
                                blockType = BlockType.fromRaw(item.optString("blockType")),
                                text = text,
                                difficultWords = words,
                                bboxTop = item.optDouble("bboxTop", 100.0).coerceIn(0.0, 1000.0),
                                bboxLeft = item.optDouble("bboxLeft", 60.0).coerceIn(0.0, 1000.0),
                                bboxBottom = item.optDouble("bboxBottom", 300.0).coerceIn(0.0, 1000.0),
                                bboxRight = item.optDouble("bboxRight", 940.0).coerceIn(0.0, 1000.0)
                            )
                        )
                    }
                }
            }

            if (status == PageReadabilityStatus.CLEAR && blocks.isEmpty()) {
                return Result.success(
                    AnalyzedPageResult(
                        readabilityStatus = PageReadabilityStatus.BLURRY_OR_UNREADABLE,
                        readabilityIssue = issue ?: "Could not find clear printed textbook text on this photo. Please take a closer, sharper photo.",
                        bookTitleSuggestion = "Scanned Textbook",
                        subject = "General",
                        chapterTitle = "Chapter 1",
                        detectedPageNumber = pageOrder,
                        rawText = "",
                        diagramsSummary = null,
                        tablesSummary = null,
                        exercises = emptyList(),
                        blocks = emptyList()
                    )
                )
            }

            val rawText = blocks.joinToString("\n\n") { it.text }
            val exArr = json.optJSONArray("exercises")
            val exercises = if (exArr != null) {
                (0 until exArr.length()).mapNotNull { idx -> exArr.optString(idx)?.takeIf { it.isNotBlank() } }
            } else emptyList()

            Result.success(
                AnalyzedPageResult(
                    readabilityStatus = status,
                    readabilityIssue = issue,
                    bookTitleSuggestion = json.optString("bookTitleSuggestion", "Scanned Textbook").ifBlank { "Scanned Textbook" },
                    subject = json.optString("subject", "General").ifBlank { "General" },
                    chapterTitle = json.optString("chapterTitle", "Chapter 1").ifBlank { "Chapter 1" },
                    detectedPageNumber = json.optInt("detectedPageNumber", pageOrder).coerceAtLeast(1),
                    rawText = rawText,
                    diagramsSummary = json.optString("diagramsSummary", "").takeIf { it.isNotBlank() && it != "null" },
                    tablesSummary = json.optString("tablesSummary", "").takeIf { it.isNotBlank() && it != "null" },
                    exercises = exercises,
                    blocks = blocks
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to analyze textbook page #$pageOrder", e)
            Result.failure(mapGeminiError(e, "Could not recognize page #$pageOrder"))
        }
    }

    suspend fun explainParagraph(
        paragraph: BookParagraph,
        book: ScannedBook,
        profile: StudentProfile,
        language: TeachingLanguage,
        simplerMode: Boolean = false
    ): Result<ParagraphExplanationResult> {
        return try {
            ensureOnline()
            val langInstruction = when (language) {
                TeachingLanguage.ENGLISH -> "Speak in warm, slow, natural Indian English."
                TeachingLanguage.HINDI -> "Speak in simple, natural conversational Hindi (Devanagari script) while keeping technical textbook terms clear."
                TeachingLanguage.HINGLISH -> "Speak in natural Hinglish (warm mix of simple English and conversational Hindi like an Indian tuition teacher)."
            }
            val depthNote = if (simplerMode) {
                "The student did not understand yet. Re-explain using MUCH simpler words, shorter sentences, and a brand-new everyday example."
            } else {
                "Explain ONLY this exact paragraph clearly in 2-4 warm spoken sentences."
            }
            val prompt = """
                Student: ${profile.studentName} (Class ${profile.studentClass}, ${profile.board} board).
                Textbook: "${book.title}" (${book.subject}), Page ${paragraph.pageNumber}.
                $langInstruction
                $depthNote

                EXACT RECOGNIZED ${paragraph.blockType}:
                "${paragraph.text}"
            """.trimIndent()

            val response = withTimeout(TUTOR_TIMEOUT_MS) {
                explanationModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Gemini returned an empty explanation.")
            val json = JSONObject(jsonStr)
            val wordsArr = json.optJSONArray("difficultWords")
            val words = if (wordsArr != null) {
                (0 until wordsArr.length()).mapNotNull { wordsArr.optString(it)?.takeIf { s -> s.isNotBlank() } }
            } else paragraph.difficultWords

            Result.success(
                ParagraphExplanationResult(
                    explanation = json.getString("explanation"),
                    everydayExample = json.getString("everydayExample"),
                    checkPrompt = json.getString("checkPrompt"),
                    difficultWords = words
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate explanation", e)
            Result.failure(mapGeminiError(e, "Failed to get Vidya Ma'am's explanation"))
        }
    }

    suspend fun evaluateStudentReading(
        expectedParagraph: String,
        spokenTranscript: String,
        profile: StudentProfile,
        language: TeachingLanguage
    ): Result<ReadingEvaluationResult> {
        return try {
            ensureOnline()
            val langHint = when (language) {
                TeachingLanguage.ENGLISH -> "warm Indian English"
                TeachingLanguage.HINDI -> "simple Hindi (Devanagari)"
                TeachingLanguage.HINGLISH -> "friendly Hinglish"
            }
            val prompt = """
                You are Vidya Ma'am, a patient female Indian tuition teacher.
                Student ${profile.studentName} (Class ${profile.studentClass}) just read this paragraph aloud:
                Expected: "$expectedParagraph"
                Heard: "$spokenTranscript"

                Reply in $langHint in 1-2 short warm sentences.
                Set completedReading = true if they read most/all of it or said done/next/finish, else false with gentle encouragement.
            """.trimIndent()

            val response = withTimeout(TUTOR_TIMEOUT_MS) {
                readingEvalModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Empty reading evaluation response.")
            val json = JSONObject(jsonStr)
            val tip = json.optString("correctedWordTip", "").takeIf { it.isNotBlank() && it != "null" }
            Result.success(
                ReadingEvaluationResult(
                    completedReading = json.optBoolean("completedReading", true),
                    feedback = json.getString("feedback"),
                    correctedWordTip = tip
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading evaluation", e)
            Result.failure(mapGeminiError(e, "Could not evaluate reading"))
        }
    }

    suspend fun answerStudentMessage(
        studentMessage: String,
        currentParagraph: BookParagraph?,
        currentPageText: String,
        chapterTitle: String,
        book: ScannedBook,
        profile: StudentProfile,
        language: TeachingLanguage,
        recentQa: List<QaHistoryEntry>
    ): Result<TeacherConversationResult> {
        return try {
            ensureOnline()
            val hasDevanagari = studentMessage.any { it in '\u0900'..'\u097F' }
            val effectiveLang = if (hasDevanagari) TeachingLanguage.HINDI else language
            val langInstruction = when (effectiveLang) {
                TeachingLanguage.ENGLISH -> "Reply in warm, clear Indian English."
                TeachingLanguage.HINDI -> "Reply fluently in simple, natural Hindi (Devanagari script)."
                TeachingLanguage.HINGLISH -> "Reply in natural Hinglish (friendly mix of simple English and Hindi)."
            }
            val scopedQa = recentQa
                .filter { it.bookId == book.id && (currentParagraph == null || it.chapterId == currentParagraph.chapterId) }
                .take(4)
                .joinToString("\n") { "Student: ${it.question}\nMa'am: ${it.answer}" }

            val paraContext = currentParagraph?.let {
                "Current Page ${it.pageNumber}, Paragraph #${it.orderIndex + 1}: \"${it.text}\""
            } ?: "Book: ${book.title}"

            val pageExcerpt = currentPageText.take(2500)

            val prompt = """
                Student: ${profile.studentName} (Class ${profile.studentClass}, ${profile.board}).
                Book: "${book.title}" (${book.subject}), Chapter: "$chapterTitle".
                $paraContext
                Full Current Page Text Context:
                $pageExcerpt

                Recent Q&A in this chapter:
                $scopedQa

                Student said: "$studentMessage"

                Classify intent as EXPLAIN_AGAIN, GIVE_EXAMPLE, NEXT_PARAGRAPH, READ_SENTENCE, YES_UNDERSTOOD, NO_REPEAT, or ANSWER_QUESTION.
                $langInstruction
                Stay strictly grounded in the recognized textbook text above. Keep spokenReply concise (2-4 natural spoken sentences).
            """.trimIndent()

            val response = withTimeout(TUTOR_TIMEOUT_MS) {
                conversationModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Empty conversation reply.")
            val json = JSONObject(jsonStr)
            Result.success(
                TeacherConversationResult(
                    intent = json.optString("intent", "ANSWER_QUESTION"),
                    spokenReply = json.getString("spokenReply"),
                    flagDifficultTopic = json.optBoolean("flagDifficultTopic", false)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Conversation error", e)
            Result.failure(mapGeminiError(e, "Vidya Ma'am could not answer right now"))
        }
    }

    suspend fun generateChapterRevision(
        chapterTitle: String,
        chapterTexts: List<String>,
        exercises: List<String>,
        profile: StudentProfile,
        language: TeachingLanguage
    ): Result<ChapterRevisionResult> {
        return try {
            ensureOnline()
            val langInstruction = when (language) {
                TeachingLanguage.ENGLISH -> "Write in clear, simple English."
                TeachingLanguage.HINDI -> "Write in clear, simple Hindi (Devanagari)."
                TeachingLanguage.HINGLISH -> "Write in friendly Hinglish."
            }
            val combinedText = chapterTexts.joinToString("\n\n").take(12000)
            val exerciseText = if (exercises.isEmpty()) {
                "Create 3 helpful practice questions strictly based on the scanned chapter content above with step-by-step answers."
            } else {
                "Textbook exercises:\n" + exercises.joinToString("\n") { "- $it" }
            }

            val prompt = """
                Student: ${profile.studentName} (Class ${profile.studentClass}, ${profile.board}).
                Chapter: "$chapterTitle"
                $langInstruction

                Scanned Chapter Content:
                $combinedText

                $exerciseText
            """.trimIndent()

            val response = withTimeout(SCAN_TIMEOUT_MS) {
                revisionModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Empty revision response.")
            val json = JSONObject(jsonStr)
            Result.success(
                ChapterRevisionResult(
                    summary = json.getString("summary"),
                    quickRecap = json.getString("quickRecap"),
                    homeworkHelp = json.getString("homeworkHelp")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chapter revision error", e)
            Result.failure(mapGeminiError(e, "Failed to generate chapter revision"))
        }
    }

    private fun mapGeminiError(e: Exception, prefix: String): Exception {
        val msg = e.message.orEmpty()
        return when {
            e is TimeoutCancellationException || e is SocketTimeoutException ->
                Exception("$prefix: Gemini request timed out. Please check your internet speed and retry.")
            e is UnknownHostException || e is IOException ->
                Exception(e.message ?: "$prefix: Network connection error. Please check your internet.")
            msg.contains("403", ignoreCase = true) || msg.contains("appcheck", ignoreCase = true) || msg.contains("attestation", ignoreCase = true) ->
                Exception("$prefix: Firebase App Check verification failed (HTTP 403). Please ensure you are using a genuine build and internet is active.")
            msg.contains("429", ignoreCase = true) || msg.contains("quota", ignoreCase = true) || msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ->
                Exception("$prefix: AI service is busy right now. Please wait a few seconds and try again.")
            else ->
                Exception("$prefix: ${e.localizedMessage ?: "Unexpected Gemini AI error."}")
        }
    }
}
