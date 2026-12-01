package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiTutorRepository
import com.example.data.TuitionRepository
import com.example.model.BookChapter
import com.example.model.BookPage
import com.example.model.BookParagraph
import com.example.model.ScannedBook
import com.example.model.ScannedDraftPage
import com.example.model.StudentProfile
import com.example.scanner.ImageProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class ScannerViewModel(
    private val repository: TuitionRepository,
    private val geminiTutor: GeminiTutorRepository,
    private val currentUserId: String
) : ViewModel() {

    private var activeBookFolderId: String = "book_${UUID.randomUUID().toString().take(10)}"

    private val _draftPages = MutableStateFlow<List<ScannedDraftPage>>(emptyList())
    val draftPages: StateFlow<List<ScannedDraftPage>> = _draftPages.asStateFlow()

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

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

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

    fun addCapturedPhoto(context: Context, rawFilePath: String) {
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
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to process captured page."
            }
        }
    }

    fun importPhotoFromPicker(context: Context, uri: Uri) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val savedPath = ImageProcessor.importFromUriAndSave(
                    context = context.applicationContext,
                    uri = uri,
                    bookFolderId = activeBookFolderId
                )
                val draft = ScannedDraftPage(
                    id = UUID.randomUUID().toString().take(8),
                    localImagePath = savedPath,
                    enhanced = true,
                    autoCropped = true
                )
                _draftPages.value = _draftPages.value + draft
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to import textbook photo."
            }
        }
    }

    fun rotatePage(pageId: String) {
        viewModelScope.launch {
            val target = _draftPages.value.firstOrNull { it.id == pageId } ?: return@launch
            try {
                ImageProcessor.rotateSavedImage(target.localImagePath, 90)
                _draftPages.value = _draftPages.value.map {
                    if (it.id == pageId) it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) else it
                }
            } catch (e: Exception) {
                _errorMessage.value = "Could not rotate image."
            }
        }
    }

    fun deletePage(pageId: String) {
        val current = _draftPages.value
        val target = current.firstOrNull { it.id == pageId } ?: return
        File(target.localImagePath).delete()
        _draftPages.value = current.filterNot { it.id == pageId }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val list = _draftPages.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _draftPages.value = list
    }

    fun analyzeAndSaveBook(
        profile: StudentProfile,
        onBookSaved: (String) -> Unit
    ) {
        val pagesToProcess = _draftPages.value
        if (pagesToProcess.isEmpty()) {
            _errorMessage.value = "Please scan or select at least one textbook page first."
            return
        }
        viewModelScope.launch {
            _isAnalyzing.value = true
            _errorMessage.value = null

            val bookId = activeBookFolderId
            val chaptersMap = linkedMapOf<String, BookChapter>()
            val analyzedPages = mutableListOf<BookPage>()
            val analyzedParagraphs = mutableListOf<BookParagraph>()

            var suggestedTitle = _customBookTitle.value.trim()
            var suggestedSubject = _customSubject.value.trim()
            var globalOrderIndex = 0L

            for ((idx, draft) in pagesToProcess.withIndex()) {
                val pageOrder = idx + 1
                _statusMessage.value = "Reading page $pageOrder of ${pagesToProcess.size} with Gemini Vision..."
                val bitmap = ImageProcessor.loadScaledBitmap(draft.localImagePath, maxDimension = 1280)
                if (bitmap == null) {
                    _isAnalyzing.value = false
                    _statusMessage.value = null
                    _errorMessage.value = "Unable to load scanned page #$pageOrder."
                    return@launch
                }

                val aiResult = geminiTutor.analyzeTextbookPage(bitmap, pageOrder, profile)
                bitmap.recycle()

                val pageData = aiResult.getOrElse { err ->
                    _isAnalyzing.value = false
                    _statusMessage.value = null
                    _errorMessage.value = err.localizedMessage ?: "Gemini could not read page #$pageOrder."
                    return@launch
                }

                if (suggestedTitle.isBlank()) suggestedTitle = pageData.bookTitleSuggestion
                if (suggestedSubject.isBlank()) suggestedSubject = pageData.subject

                val chapterKey = pageData.chapterTitle.trim().ifBlank { "Chapter 1" }
                val existingChapter = chaptersMap[chapterKey]
                val chapterId = existingChapter?.id ?: "chap_${chaptersMap.size + 1}"
                val pageId = "page_${pageOrder.toString().padStart(3, '0')}"

                val pageParagraphs = pageData.blocks.map { block ->
                    val paraId = "para_${(globalOrderIndex + 1).toString().padStart(4, '0')}"
                    val p = BookParagraph(
                        id = paraId,
                        userId = currentUserId,
                        bookId = bookId,
                        chapterId = chapterId,
                        pageId = pageId,
                        pageNumber = pageData.detectedPageNumber.toLong(),
                        orderIndex = globalOrderIndex,
                        blockType = block.blockType.name,
                        text = block.text,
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

                analyzedPages.add(
                    BookPage(
                        id = pageId,
                        userId = currentUserId,
                        bookId = bookId,
                        chapterId = chapterId,
                        pageNumber = pageData.detectedPageNumber.toLong(),
                        chapterTitle = chapterKey,
                        localImagePath = draft.localImagePath,
                        rawText = pageData.rawText,
                        diagramsSummary = pageData.diagramsSummary,
                        tablesSummary = pageData.tablesSummary,
                        exercises = pageData.exercises,
                        completed = false
                    )
                )
            }

            _statusMessage.value = "Organizing chapters & saving to your library..."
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
                coverImagePath = pagesToProcess.firstOrNull()?.localImagePath
            )

            val saveResult = repository.saveScannedBookWithContent(
                userId = currentUserId,
                bookId = bookId,
                book = book,
                chapters = chaptersMap.values.toList(),
                pages = analyzedPages,
                paragraphs = analyzedParagraphs
            )

            _isAnalyzing.value = false
            _statusMessage.value = null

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
                _draftPages.value = emptyList()
                _customBookTitle.value = ""
                _customSubject.value = ""
                activeBookFolderId = "book_${UUID.randomUUID().toString().take(10)}"
                onBookSaved(savedBookId)
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Failed to save scanned book."
            }
        }
    }
}
