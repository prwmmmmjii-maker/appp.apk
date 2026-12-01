package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.BookChapter
import com.example.model.BookPage
import com.example.model.BookParagraph
import com.example.model.QaHistoryEntry
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.model.TeachingLanguage
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File

class TuitionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun booksCol(uid: String) = userDoc(uid).collection("books")
    private fun chaptersCol(uid: String, bookId: String) = booksCol(uid).document(bookId).collection("chapters")
    private fun pagesCol(uid: String, bookId: String) = booksCol(uid).document(bookId).collection("pages")
    private fun paragraphsCol(uid: String, bookId: String) = booksCol(uid).document(bookId).collection("paragraphs")
    private fun qaCol(uid: String) = userDoc(uid).collection("qa_history")

    fun observeStudentProfile(userId: String): Flow<StudentProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(StudentProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeBooks(userId: String): Flow<List<ScannedBook>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/books"
        emitAll(
            booksCol(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ScannedBook::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeChapters(userId: String, bookId: String): Flow<List<BookChapter>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/books/$bookId/chapters"
        emitAll(
            chaptersCol(uid, bookId)
                .orderBy("chapterNumber", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(BookChapter::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observePages(userId: String, bookId: String): Flow<List<BookPage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/books/$bookId/pages"
        emitAll(
            pagesCol(uid, bookId)
                .orderBy("pageNumber", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(BookPage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeParagraphs(userId: String, bookId: String): Flow<List<BookParagraph>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/books/$bookId/paragraphs"
        emitAll(
            paragraphsCol(uid, bookId)
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(BookParagraph::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeQaHistory(userId: String): Flow<List<QaHistoryEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/qa_history"
        emitAll(
            qaCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(QaHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveOrUpdateProfile(
        userId: String,
        studentName: String,
        studentClass: Int,
        board: String,
        preferredLanguage: String,
        preferredVoice: String,
        speechRate: Double
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val trimmedName = studentName.trim().take(80)
            require(trimmedName.isNotEmpty()) { "Student name cannot be empty." }
            val safeClass = studentClass.coerceIn(1, 12)
            val safeBoard = board.trim().ifEmpty { "CBSE" }.take(40)
            val safeLang = TeachingLanguage.fromRaw(preferredLanguage).label
            val safeVoice = preferredVoice.trim().ifEmpty { "Priya" }.take(80)
            val safeRate = speechRate.coerceIn(0.5, 2.0)

            val docRef = userDoc(uid)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "studentName" to trimmedName,
                        "studentClass" to safeClass,
                        "board" to safeBoard,
                        "preferredLanguage" to safeLang,
                        "preferredVoice" to safeVoice,
                        "speechRate" to safeRate,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "studentName" to trimmedName,
                    "studentClass" to safeClass,
                    "board" to safeBoard,
                    "preferredLanguage" to safeLang,
                    "preferredVoice" to safeVoice,
                    "speechRate" to safeRate,
                    "totalStudySeconds" to 0L,
                    "completedParagraphsCount" to 0L,
                    "completedPagesCount" to 0L,
                    "completedChaptersCount" to 0L,
                    "difficultTopics" to emptyList<String>(),
                    "recentQuestions" to emptyList<String>(),
                    "revisionTopics" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateIntelligentMemory(
        userId: String,
        lastBookId: String? = null,
        lastChapterId: String? = null,
        lastBookTitle: String? = null,
        lastChapterTitle: String? = null,
        lastPageIndex: Int? = null,
        lastParagraphIndex: Int? = null,
        lastTeachingStep: String? = null,
        addStudySeconds: Long = 0L,
        addCompletedParagraphs: Long = 0L,
        addCompletedPages: Long = 0L,
        addCompletedChapters: Long = 0L,
        difficultTopics: List<String>? = null,
        recentQuestions: List<String>? = null,
        revisionTopics: List<String>? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            lastBookId?.take(128)?.let { updates["lastBookId"] = it }
            lastChapterId?.take(128)?.let { updates["lastChapterId"] = it }
            lastBookTitle?.take(200)?.let { updates["lastBookTitle"] = it }
            lastChapterTitle?.take(200)?.let { updates["lastChapterTitle"] = it }
            lastPageIndex?.coerceAtLeast(0)?.let { updates["lastPageIndex"] = it.toLong() }
            lastParagraphIndex?.coerceAtLeast(0)?.let { updates["lastParagraphIndex"] = it.toLong() }
            lastTeachingStep?.take(40)?.let { updates["lastTeachingStep"] = it }
            if (addStudySeconds > 0L) updates["totalStudySeconds"] = FieldValue.increment(addStudySeconds)
            if (addCompletedParagraphs > 0L) updates["completedParagraphsCount"] = FieldValue.increment(addCompletedParagraphs)
            if (addCompletedPages > 0L) updates["completedPagesCount"] = FieldValue.increment(addCompletedPages)
            if (addCompletedChapters > 0L) updates["completedChaptersCount"] = FieldValue.increment(addCompletedChapters)
            difficultTopics?.let { list ->
                updates["difficultTopics"] = list.take(30).map { it.take(200) }
            }
            recentQuestions?.let { list ->
                updates["recentQuestions"] = list.take(20).map { it.take(300) }
            }
            revisionTopics?.let { list ->
                updates["revisionTopics"] = list.take(30).map { it.take(200) }
            }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveScannedBookWithContent(
        userId: String,
        bookId: String,
        book: ScannedBook,
        chapters: List<BookChapter>,
        pages: List<BookPage>,
        paragraphs: List<BookParagraph>
    ): Result<String> {
        val path = "users/$userId/books/$bookId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }

            val bookRef = booksCol(uid).document(bookId)
            val bookPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to book.title.take(200).ifBlank { "Scanned Textbook" },
                "subject" to book.subject.take(80).ifBlank { "General" },
                "studentClass" to book.studentClass.coerceIn(1L, 12L),
                "board" to book.board.take(40).ifBlank { "CBSE" },
                "totalPages" to pages.size.toLong().coerceIn(0L, 500L),
                "completedPages" to 0L,
                "totalParagraphs" to paragraphs.size.toLong().coerceIn(0L, 5000L),
                "completedParagraphs" to 0L,
                "coverImagePath" to book.coverImagePath?.take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            // Firestore WriteBatch supports up to 500 ops; chunk cleanly if needed
            val allWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
            allWrites.add(bookRef to bookPayload)

            chapters.forEach { chap ->
                val chapRef = chaptersCol(uid, bookId).document(chap.id)
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to bookId,
                    "chapterNumber" to chap.chapterNumber.coerceIn(1L, 200L),
                    "title" to chap.title.take(200).ifBlank { "Chapter ${chap.chapterNumber}" },
                    "completed" to false,
                    "totalParagraphs" to chap.totalParagraphs.coerceIn(0L, 2000L),
                    "completedParagraphs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                allWrites.add(chapRef to payload)
            }

            pages.forEach { page ->
                val pageRef = pagesCol(uid, bookId).document(page.id)
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to bookId,
                    "chapterId" to page.chapterId,
                    "pageNumber" to page.pageNumber.coerceIn(1L, 2000L),
                    "chapterTitle" to page.chapterTitle.take(200).ifBlank { "Chapter 1" },
                    "localImagePath" to page.localImagePath?.take(500),
                    "rawText" to page.rawText.take(20000),
                    "diagramsSummary" to page.diagramsSummary?.take(4000),
                    "tablesSummary" to page.tablesSummary?.take(4000),
                    "exercises" to page.exercises.take(50).map { it.take(1000) },
                    "completed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                allWrites.add(pageRef to payload)
            }

            paragraphs.forEach { para ->
                val paraRef = paragraphsCol(uid, bookId).document(para.id)
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to bookId,
                    "chapterId" to para.chapterId,
                    "pageId" to para.pageId,
                    "pageNumber" to para.pageNumber.coerceIn(1L, 2000L),
                    "orderIndex" to para.orderIndex.coerceIn(0L, 10000L),
                    "blockType" to para.blockType,
                    "text" to para.text.take(5000).ifBlank { "(Textbook content)" },
                    "explanationEn" to para.explanationEn?.take(5000),
                    "explanationHi" to para.explanationHi?.take(5000),
                    "explanationHinglish" to para.explanationHinglish?.take(5000),
                    "exampleText" to para.exampleText?.take(3000),
                    "difficultWords" to para.difficultWords.take(20).map { it.take(400) },
                    "bboxTop" to para.bboxTop.coerceIn(0.0, 1000.0),
                    "bboxLeft" to para.bboxLeft.coerceIn(0.0, 1000.0),
                    "bboxBottom" to para.bboxBottom.coerceIn(0.0, 1000.0),
                    "bboxRight" to para.bboxRight.coerceIn(0.0, 1000.0),
                    "completed" to false,
                    "bookmarked" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                allWrites.add(paraRef to payload)
            }

            allWrites.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (ref, data) -> batch.set(ref, data) }
                batch.commit().await()
            }

            Result.success(bookId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateParagraphExplanation(
        userId: String,
        bookId: String,
        paragraphId: String,
        language: TeachingLanguage,
        explanation: String,
        exampleText: String?,
        difficultWords: List<String>?
    ): Result<Unit> {
        val path = "users/$userId/books/$bookId/paragraphs/$paragraphId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val fieldName = when (language) {
                TeachingLanguage.ENGLISH -> "explanationEn"
                TeachingLanguage.HINDI -> "explanationHi"
                TeachingLanguage.HINGLISH -> "explanationHinglish"
            }
            val updates = mutableMapOf<String, Any>(
                fieldName to explanation.take(5000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            exampleText?.take(3000)?.let { updates["exampleText"] = it }
            difficultWords?.let { list ->
                updates["difficultWords"] = list.take(20).map { it.take(400) }
            }
            paragraphsCol(uid, bookId).document(paragraphId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markParagraphCompleted(
        userId: String,
        bookId: String,
        chapterId: String,
        pageId: String,
        paragraphId: String,
        markPageCompleted: Boolean,
        markChapterCompleted: Boolean
    ): Result<Unit> {
        val path = "users/$userId/books/$bookId/paragraphs/$paragraphId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val batch = db.batch()
            val now = FieldValue.serverTimestamp()
            batch.update(
                paragraphsCol(uid, bookId).document(paragraphId),
                mapOf("completed" to true, "updatedAt" to now)
            )
            batch.update(
                chaptersCol(uid, bookId).document(chapterId),
                mapOf(
                    "completedParagraphs" to FieldValue.increment(1L),
                    "completed" to markChapterCompleted,
                    "updatedAt" to now
                )
            )
            val bookUpdates = mutableMapOf<String, Any>(
                "completedParagraphs" to FieldValue.increment(1L),
                "updatedAt" to now
            )
            if (markPageCompleted) {
                batch.update(
                    pagesCol(uid, bookId).document(pageId),
                    mapOf("completed" to true, "updatedAt" to now)
                )
                bookUpdates["completedPages"] = FieldValue.increment(1L)
            }
            batch.update(booksCol(uid).document(bookId), bookUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleParagraphBookmark(
        userId: String,
        bookId: String,
        paragraphId: String,
        bookmarked: Boolean
    ): Result<Unit> {
        val path = "users/$userId/books/$bookId/paragraphs/$paragraphId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            paragraphsCol(uid, bookId).document(paragraphId).update(
                mapOf(
                    "bookmarked" to bookmarked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChapterRevision(
        userId: String,
        bookId: String,
        chapterId: String,
        summary: String,
        quickRecap: String,
        homeworkHelp: String
    ): Result<Unit> {
        val path = "users/$userId/books/$bookId/chapters/$chapterId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            chaptersCol(uid, bookId).document(chapterId).update(
                mapOf(
                    "summary" to summary.take(8000),
                    "quickRecap" to quickRecap.take(4000),
                    "homeworkHelp" to homeworkHelp.take(8000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addQaEntry(
        userId: String,
        bookId: String,
        chapterId: String,
        paragraphId: String,
        pageNumber: Int,
        question: String,
        answer: String,
        language: TeachingLanguage
    ): Result<Unit> {
        val path = "users/$userId/qa_history"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = qaCol(uid).document()
            val payload = mapOf(
                "userId" to uid,
                "bookId" to bookId.take(128),
                "chapterId" to chapterId.take(128),
                "paragraphId" to paragraphId.take(128),
                "pageNumber" to pageNumber.coerceIn(0, 2000).toLong(),
                "question" to question.take(1000).ifBlank { "Question" },
                "answer" to answer.take(5000).ifBlank { "Answer" },
                "language" to language.label,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBook(userId: String, bookId: String, context: Context): Result<Unit> {
        val path = "users/$userId/books/$bookId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val refs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            paragraphsCol(uid, bookId).get().await().documents.forEach { refs.add(it.reference) }
            pagesCol(uid, bookId).get().await().documents.forEach { refs.add(it.reference) }
            chaptersCol(uid, bookId).get().await().documents.forEach { refs.add(it.reference) }
            refs.add(booksCol(uid).document(bookId))
            refs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }
            val dir = File(context.filesDir, "scanned_books/$bookId")
            if (dir.exists()) dir.deleteRecursively()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun unwrapAndLog(
        error: Throwable,
        op: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
