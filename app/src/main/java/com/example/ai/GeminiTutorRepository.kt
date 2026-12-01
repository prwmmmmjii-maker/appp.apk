package com.example.ai

import android.graphics.Bitmap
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

private const val TAG = "GeminiTutorRepo"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val TIMEOUT_MS = 60_000L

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
    val intent: String, // EXPLAIN_AGAIN, GIVE_EXAMPLE, NEXT_PARAGRAPH, READ_SENTENCE, YES_UNDERSTOOD, NO_REPEAT, ANSWER_QUESTION
    val spokenReply: String,
    val flagDifficultTopic: Boolean
)

data class ChapterRevisionResult(
    val summary: String,
    val quickRecap: String,
    val homeworkHelp: String
)

class GeminiTutorRepository {

    private val pageScanSchema = Schema.obj(
        properties = mapOf(
            "bookTitleSuggestion" to Schema.string("Best inferred textbook title or topic"),
            "subject" to Schema.string("Subject such as Science, Mathematics, Social Studies, English, Hindi"),
            "chapterTitle" to Schema.string("Detected chapter title on this page"),
            "detectedPageNumber" to Schema.integer("Printed page number on the page, or fallback order number"),
            "rawText" to Schema.string("Full clean printed text extracted in exact top-to-bottom reading order"),
            "diagramsSummary" to Schema.string("Description of diagrams/figures on this page if any, else empty", nullable = true),
            "tablesSummary" to Schema.string("Summary of any tables on this page if any, else empty", nullable = true),
            "exercises" to Schema.array(Schema.string(), "List of exercise/homework questions detected on this page"),
            "blocks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "blockType" to Schema.enumeration(listOf("HEADING", "PARAGRAPH", "DIAGRAM", "TABLE", "EXERCISE")),
                        "text" to Schema.string("Exact paragraph, heading, diagram caption, table text, or exercise text"),
                        "difficultWords" to Schema.array(Schema.string(), "2 to 4 difficult words with simple meaning, format 'Word - simple meaning'"),
                        "bboxTop" to Schema.double("Normalized top coordinate 0..1000"),
                        "bboxLeft" to Schema.double("Normalized left coordinate 0..1000"),
                        "bboxBottom" to Schema.double("Normalized bottom coordinate 0..1000"),
                        "bboxRight" to Schema.double("Normalized right coordinate 0..1000")
                    )
                ),
                description = "Sequential teaching blocks in exact top-to-bottom reading order"
            )
        ),
        optionalProperties = listOf("diagramsSummary", "tablesSummary")
    )

    private val explanationSchema = Schema.obj(
        properties = mapOf(
            "explanation" to Schema.string("Warm, clear female tuition teacher explanation tailored to student's class, board, and language"),
            "everydayExample" to Schema.string("Relatable everyday life example suitable for an Indian school student"),
            "checkPrompt" to Schema.string("Friendly encouraging question asking if the student understood"),
            "difficultWords" to Schema.array(Schema.string(), "Key difficult words with meanings and mini examples")
        )
    )

    private val readingEvalSchema = Schema.obj(
        properties = mapOf(
            "completedReading" to Schema.boolean("True if the student read most or all of the paragraph aloud"),
            "feedback" to Schema.string("Warm, encouraging female tuition teacher response acknowledging their reading"),
            "correctedWordTip" to Schema.string("Polite pronunciation or missed-word tip if needed, else null", nullable = true)
        ),
        optionalProperties = listOf("correctedWordTip")
    )

    private val conversationSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                listOf("EXPLAIN_AGAIN", "GIVE_EXAMPLE", "NEXT_PARAGRAPH", "READ_SENTENCE", "YES_UNDERSTOOD", "NO_REPEAT", "ANSWER_QUESTION")
            ),
            "spokenReply" to Schema.string("Natural, warm, slow and clear spoken reply from the female tuition teacher"),
            "flagDifficultTopic" to Schema.boolean("True if the student seems confused or struggled with this topic")
        )
    )

    private val revisionSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string("Simple, structured chapter summary with bullet points"),
            "quickRecap" to Schema.string("Short 4-5 sentence quick recap for fast revision"),
            "homeworkHelp" to Schema.string("Step-by-step solutions/explanations for textbook exercises, or key practice Q&As")
        )
    )

    private val pageScanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = pageScanSchema
            }
        )
    }

    private val explanationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = explanationSchema
            }
        )
    }

    private val readingEvalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = readingEvalSchema
            }
        )
    }

    private val conversationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = conversationSchema
            }
        )
    }

    private val revisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = revisionSchema
            }
        )
    }

    suspend fun analyzeTextbookPage(
        bitmap: Bitmap,
        pageOrder: Int,
        profile: StudentProfile
    ): Result<AnalyzedPageResult> {
        return try {
            val promptText = """
                You are an expert OCR and textbook organizer for an Indian Class ${profile.studentClass} (${profile.board}) student.
                Carefully read this scanned textbook page (scan order #$pageOrder).
                1. Extract all printed text in exact top-to-bottom reading order. Never skip paragraphs.
                2. Identify headings, paragraphs, diagrams, tables, and exercises as sequential blocks.
                3. Provide normalized bounding boxes (0 to 1000 for top, left, bottom, right) for each block on the page image.
                4. Identify 2 to 4 difficult words per paragraph with very simple meanings suitable for Class ${profile.studentClass}.
                5. If the printed page number is visible use it, otherwise use $pageOrder.
            """.trimIndent()

            val response = withTimeout(TIMEOUT_MS) {
                pageScanModel.generateContent(
                    content {
                        image(bitmap)
                        text(promptText)
                    }
                )
            }
            val jsonStr = response.text ?: throw IllegalStateException("Gemini returned empty response for page scan.")
            val json = JSONObject(jsonStr)
            val blocksJson = json.optJSONArray("blocks")
            val blocks = mutableListOf<AnalyzedBlock>()
            if (blocksJson != null) {
                for (i in 0 until blocksJson.length()) {
                    val item = blocksJson.getJSONObject(i)
                    val wordsArr = item.optJSONArray("difficultWords")
                    val words = if (wordsArr != null) {
                        (0 until wordsArr.length()).map { wordsArr.getString(it) }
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
            val rawText = json.optString("rawText", "").ifBlank {
                blocks.joinToString("\n\n") { it.text }
            }
            if (blocks.isEmpty() && rawText.isNotBlank()) {
                blocks.add(
                    AnalyzedBlock(
                        blockType = BlockType.PARAGRAPH,
                        text = rawText,
                        difficultWords = emptyList(),
                        bboxTop = 80.0,
                        bboxLeft = 60.0,
                        bboxBottom = 900.0,
                        bboxRight = 940.0
                    )
                )
            }
            val exArr = json.optJSONArray("exercises")
            val exercises = if (exArr != null) {
                (0 until exArr.length()).mapNotNull { idx -> exArr.optString(idx)?.takeIf { it.isNotBlank() } }
            } else emptyList()

            Result.success(
                AnalyzedPageResult(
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
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Page analysis timed out", e)
            Result.failure(Exception("Scanning page timed out. Please check your internet and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to analyze textbook page", e)
            Result.failure(e)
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
            val langInstruction = when (language) {
                TeachingLanguage.ENGLISH -> "Respond in warm, simple Indian English."
                TeachingLanguage.HINDI -> "Respond in simple, natural conversational Hindi (Devanagari script) while keeping technical textbook terms clear."
                TeachingLanguage.HINGLISH -> "Respond in natural Hinglish (friendly mix of simple English and conversational Hindi, just like a caring Indian tuition teacher)."
            }
            val depthNote = if (simplerMode) {
                "The student said they didn't fully understand yet! Explain AGAIN using MUCH simpler words, shorter sentences, and a brand-new super easy everyday example."
            } else {
                "Explain clearly, patiently, and warmly like an experienced female Indian tuition teacher."
            }
            val prompt = """
                You are Vidya Ma'am, a kind, patient, encouraging female tuition teacher teaching ${profile.studentName} (Class ${profile.studentClass}, ${profile.board} board).
                Book: "${book.title}" (${book.subject}), Page ${paragraph.pageNumber}.
                $langInstruction
                $depthNote

                Current textbook ${paragraph.blockType.lowercase()}:
                "${paragraph.text}"

                Return JSON with:
                - explanation: Clear spoken-style explanation of this exact text (2-4 warm sentences, never robotic, easy to listen to aloud).
                - everydayExample: One concrete everyday-life example from Indian daily life (kitchen, garden, school, cricket, etc.) that makes this crystal clear.
                - checkPrompt: A warm question checking if they understood (e.g., asking if they understood this concept or want another example).
                - difficultWords: 2-4 difficult words from the text with simple meanings and mini examples.
            """.trimIndent()

            val response = withTimeout(TIMEOUT_MS) {
                explanationModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Empty explanation from Gemini.")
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
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Explanation timed out", e)
            Result.failure(Exception("Teacher response timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate explanation", e)
            Result.failure(e)
        }
    }

    suspend fun evaluateStudentReading(
        expectedParagraph: String,
        spokenTranscript: String,
        profile: StudentProfile,
        language: TeachingLanguage
    ): Result<ReadingEvaluationResult> {
        return try {
            val langHint = when (language) {
                TeachingLanguage.ENGLISH -> "simple Indian English"
                TeachingLanguage.HINDI -> "simple Hindi"
                TeachingLanguage.HINGLISH -> "friendly Hinglish"
            }
            val prompt = """
                You are Vidya Ma'am, a patient female tuition teacher.
                Student ${profile.studentName} (Class ${profile.studentClass}) was asked to read this paragraph aloud:
                Expected text: "$expectedParagraph"
                What the microphone heard: "$spokenTranscript"

                Respond in $langHint.
                Never embarrass the student. Praise their effort warmly.
                If they read at least a substantial part or finished reading, set completedReading = true and give warm praise before explaining.
                If it's very short/incomplete, gently encourage them to finish or offer to read it together, or if they said "done"/"read"/"next", treat as completedReading = true.
            """.trimIndent()

            val response = withTimeout(TIMEOUT_MS) {
                readingEvalModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: throw IllegalStateException("Empty reading evaluation.")
            val json = JSONObject(jsonStr)
            val tip = json.optString("correctedWordTip", "").takeIf { it.isNotBlank() && it != "null" }
            Result.success(
                ReadingEvaluationResult(
                    completedReading = json.optBoolean("completedReading", true),
                    feedback = json.getString("feedback"),
                    correctedWordTip = tip
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Evaluation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading evaluation", e)
            Result.failure(e)
        }
    }

    suspend fun answerStudentMessage(
        studentMessage: String,
        currentParagraph: BookParagraph?,
        chapterTitle: String,
        book: ScannedBook,
        profile: StudentProfile,
        language: TeachingLanguage,
        recentQa: List<QaHistoryEntry>
    ): Result<TeacherConversationResult> {
        return try {
            val langInstruction = when (language) {
                TeachingLanguage.ENGLISH -> "Reply in warm, clear Indian English."
                TeachingLanguage.HINDI -> "Reply in simple, natural Hindi (Devanagari)."
                TeachingLanguage.HINGLISH -> "Reply in natural Hinglish (friendly mix of simple English and Hindi, like an Indian tuition Didi/Ma'am)."
            }
            val historySnippet = recentQa.take(4).joinToString("\n") {
                "Student asked: ${it.question}\nMa'am answered: ${it.answer}"
            }
            val paraContext = currentParagraph?.let {
                "Current Page ${it.pageNumber}, Paragraph #${it.orderIndex + 1}: \"${it.text}\""
            } ?: "General study discussion on ${book.title}"

            val prompt = """
                You are Vidya Ma'am, a kind, patient female tuition teacher teaching ${profile.studentName} (Class ${profile.studentClass}, ${profile.board}).
                Book: "${book.title}" (${book.subject}), Chapter: "$chapterTitle".
                $paraContext
                Recent Q&A memory:
                $historySnippet

                Student just said: "$studentMessage"

                Classify the student's intent into one of:
                - EXPLAIN_AGAIN (wants current paragraph explained again / simpler)
                - GIVE_EXAMPLE (wants an everyday example)
                - NEXT_PARAGRAPH (wants to move to next paragraph)
                - READ_SENTENCE (asks you to read the sentence/paragraph for them)
                - YES_UNDERSTOOD (confirms they understood, e.g., "yes", "haan", "samajh gaya", "okay")
                - NO_REPEAT (says "no", "nahi", "didn't understand")
                - ANSWER_QUESTION (asks any question/doubt in English, Hindi, or Hinglish, or taps a sentence to ask)

                $langInstruction
                Always keep the exact context of the current paragraph so after answering a doubt, gently bring the student back to the lesson.
                Keep spokenReply warm, conversational, and concise (2-5 sentences) so it sounds great read aloud!
            """.trimIndent()

            val response = withTimeout(TIMEOUT_MS) {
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
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Teacher took too long to respond. Please ask again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Conversation error", e)
            Result.failure(e)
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
            val langInstruction = when (language) {
                TeachingLanguage.ENGLISH -> "Write in clear, simple English."
                TeachingLanguage.HINDI -> "Write in clear, simple Hindi (Devanagari)."
                TeachingLanguage.HINGLISH -> "Write in friendly Hinglish."
            }
            val combinedText = chapterTexts.joinToString("\n\n").take(12000)
            val exerciseText = if (exercises.isEmpty()) {
                "No explicit exercise list was extracted; create 3 helpful practice homework questions from this chapter with step-by-step solutions."
            } else {
                "Textbook exercises:\n" + exercises.joinToString("\n") { "- $it" }
            }

            val prompt = """
                You are Vidya Ma'am preparing revision notes for ${profile.studentName} (Class ${profile.studentClass}, ${profile.board}).
                Chapter: "$chapterTitle"
                $langInstruction

                Chapter Content:
                $combinedText

                $exerciseText

                Return JSON with:
                - summary: Clear, student-friendly chapter summary with key concepts and bullet points.
                - quickRecap: Short 4-5 line quick memory recap.
                - homeworkHelp: Step-by-step explanations and answers for the textbook exercises.
            """.trimIndent()

            val response = withTimeout(TIMEOUT_MS) {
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
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Revision generation timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chapter revision error", e)
            Result.failure(e)
        }
    }
}
