package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.model.ScannedDraftPage
import com.example.model.StudentProfile
import com.example.ui.components.GlassCard
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.PageRecognitionStatus
import com.example.viewmodel.PageStatusEntry
import com.example.viewmodel.RecognizedPageDraft
import com.example.viewmodel.ScannerViewModel
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScannerScreen(
    viewModel: ScannerViewModel,
    profile: StudentProfile,
    onBack: () -> Unit,
    onBookSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(profile) {
        viewModel.updateProfileContext(profile)
    }

    val draftPages by viewModel.draftPages.collectAsStateWithLifecycle()
    val pageStatuses by viewModel.pageStatuses.collectAsStateWithLifecycle()
    val recognizedPages by viewModel.recognizedPages.collectAsStateWithLifecycle()
    val bookTitle by viewModel.customBookTitle.collectAsStateWithLifecycle()
    val subject by viewModel.customSubject.collectAsStateWithLifecycle()
    val autoCrop by viewModel.autoCropEnabled.collectAsStateWithLifecycle()
    val enhanceClarity by viewModel.enhanceClarityEnabled.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzing.collectAsStateWithLifecycle()
    val isVerificationStep by viewModel.isVerificationStep.collectAsStateWithLifecycle()
    val isSavingBook by viewModel.isSavingBook.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    BackHandler(enabled = isVerificationStep) {
        viewModel.exitVerificationStep()
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        uris.forEach { uri -> viewModel.importPhotoFromPicker(context, uri, profile) }
    }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isVerificationStep) "Verify Recognized Text" else "Scan Textbook Pages"
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isVerificationStep) viewModel.exitVerificationStep() else onBack()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!isVerificationStep) {
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("pick_gallery_button")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Import textbook photos")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        if (isVerificationStep) {
            TextbookVerificationContent(
                draftPages = draftPages,
                recognizedPages = recognizedPages,
                bookTitle = bookTitle,
                subject = subject,
                isSavingBook = isSavingBook,
                errorMessage = errorMessage,
                onBookTitleChange = viewModel::setBookTitle,
                onSubjectChange = viewModel::setSubject,
                onChapterChange = viewModel::updatePageChapterTitle,
                onPageNumberChange = viewModel::updatePageNumber,
                onParagraphTextChange = viewModel::updateParagraphText,
                onBackToCamera = viewModel::exitVerificationStep,
                onStartLearning = { viewModel.confirmVerificationAndStartLearning(profile, onBookSaved) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live CameraX Preview with Page Boundary Guide
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF161426))
                ) {
                    if (hasCameraPermission) {
                        val previewView = remember { PreviewView(context) }
                        DisposableEffect(lifecycleOwner) {
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                            val executor = ContextCompat.getMainExecutor(context)
                            cameraProviderFuture.addListener({
                                try {
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val capture = ImageCapture.Builder()
                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                        .build()
                                    imageCapture = capture
                                    cameraProvider.unbindAll()
                                    cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        capture
                                    )
                                } catch (e: Exception) {
                                    Log.e("BookScanner", "CameraX bind error", e)
                                }
                            }, executor)
                            onDispose {
                                try {
                                    cameraProviderFuture.get().unbindAll()
                                } catch (_: Exception) {
                                }
                            }
                        }
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp)
                                .border(
                                    BorderStroke(2.dp, LavenderPrimary.copy(alpha = 0.85f)),
                                    RoundedCornerShape(16.dp)
                                )
                        ) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 10.dp)
                            ) {
                                Text(
                                    text = "Align textbook page inside frame • Page #${draftPages.size + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                val capture = imageCapture ?: return@Surface
                                val rawFile = File(context.cacheDir, "raw_${UUID.randomUUID()}.jpg")
                                val outputOpts = ImageCapture.OutputFileOptions.Builder(rawFile).build()
                                capture.takePicture(
                                    outputOpts,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                            viewModel.addCapturedPhoto(context, rawFile.absolutePath, profile)
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            Log.e("BookScanner", "Capture failed", exception)
                                        }
                                    }
                                )
                            },
                            shape = CircleShape,
                            color = Color.White,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp)
                                .size(68.dp)
                                .testTag("capture_page_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.CameraAlt,
                                    contentDescription = "Capture textbook page",
                                    tint = LavenderPrimary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Camera access lets you scan textbook pages directly",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.testTag("grant_camera_button")
                            ) {
                                Text("Enable Camera")
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Text("Pick Pages from Gallery", color = Color.White)
                            }
                        }
                    }
                }

                // Processing Toggles
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = autoCrop,
                        onClick = { viewModel.toggleAutoCrop() },
                        label = { Text("Auto Crop") },
                        leadingIcon = { Icon(Icons.Rounded.Crop, contentDescription = null, Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = enhanceClarity,
                        onClick = { viewModel.toggleEnhanceClarity() },
                        label = { Text("Enhance Clarity") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, Modifier.size(16.dp)) }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bookTitle,
                        onValueChange = viewModel::setBookTitle,
                        label = { Text("Book Title (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = subject,
                        onValueChange = viewModel::setSubject,
                        label = { Text("Subject") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                }

                // Scanned Pages Tray with live per-page Gemini status, Retry, Reorder, Rotate, Delete
                if (draftPages.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        itemsIndexed(draftPages, key = { _, p -> p.id }) { index, page ->
                            val statusEntry = pageStatuses[page.id]
                            GlassCard(modifier = Modifier.width(148.dp)) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Image(
                                        painter = rememberAsyncImagePainter(File(page.localImagePath)),
                                        contentDescription = "Scanned page ${index + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Surface(
                                        color = LavenderPrimary,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = "P.${index + 1}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    PageStatusChip(
                                        entry = statusEntry,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(4.dp)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    IconButton(
                                        onClick = { viewModel.movePage(index, index - 1) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Move left", Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { viewModel.rotatePage(page.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90 degrees", Modifier.size(18.dp))
                                    }
                                    if (statusEntry?.status == PageRecognitionStatus.ERROR ||
                                        statusEntry?.status == PageRecognitionStatus.NEEDS_RETAKE
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.retryPageRecognition(page.id) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry recognition", tint = WarmAmber, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.deletePage(page.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { viewModel.movePage(index, index + 1) },
                                        enabled = index < draftPages.lastIndex,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Move right", Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                val recognizedCount = draftPages.count { pageStatuses[it.id]?.status == PageRecognitionStatus.RECOGNIZED }
                Button(
                    onClick = { viewModel.proceedToVerification(profile) },
                    enabled = draftPages.isNotEmpty() && !isAnalyzing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .height(54.dp)
                        .testTag("analyze_save_book_button"),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(statusMessage ?: "Recognizing with Gemini...")
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                draftPages.isEmpty() -> "Capture or Pick Pages"
                                recognizedCount == draftPages.size -> "Verify Recognized Text (${draftPages.size} Page${if (draftPages.size > 1) "s" else ""})"
                                else -> "Recognize & Verify ${draftPages.size} Page(s)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageStatusChip(
    entry: PageStatusEntry?,
    modifier: Modifier = Modifier
) {
    val (label, bgColor) = when (entry?.status) {
        PageRecognitionStatus.RECOGNIZING -> "Reading..." to LavenderPrimary
        PageRecognitionStatus.RECOGNIZED -> "Ready" to EmeraldSuccess
        PageRecognitionStatus.NEEDS_RETAKE -> "Retake" to WarmAmber
        PageRecognitionStatus.ERROR -> "Retry" to Color(0xFFD32F2F)
        PageRecognitionStatus.PENDING, null -> "Queued" to Color.Black.copy(alpha = 0.65f)
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun TextbookVerificationContent(
    draftPages: List<ScannedDraftPage>,
    recognizedPages: Map<String, RecognizedPageDraft>,
    bookTitle: String,
    subject: String,
    isSavingBook: Boolean,
    errorMessage: String?,
    onBookTitleChange: (String) -> Unit,
    onSubjectChange: (String) -> Unit,
    onChapterChange: (String, String) -> Unit,
    onPageNumberChange: (String, String) -> Unit,
    onParagraphTextChange: (String, String, String) -> Unit,
    onBackToCamera: () -> Unit,
    onStartLearning: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(
                    containerColor = EmeraldSuccess.copy(alpha = 0.1f),
                    borderColor = EmeraldSuccess.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Recognition Complete • ${draftPages.size} Page(s) Ready",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess
                            )
                            Text(
                                text = "Review book details and tap any paragraph to fix text before starting.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Textbook Information", style = MaterialTheme.typography.titleMedium, color = LavenderPrimary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bookTitle,
                        onValueChange = onBookTitleChange,
                        label = { Text("Book Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = subject,
                        onValueChange = onSubjectChange,
                        label = { Text("Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }

            itemsIndexed(draftPages, key = { _, p -> p.id }) { idx, draft ->
                val rec = recognizedPages[draft.id]
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = rememberAsyncImagePainter(File(draft.localImagePath)),
                            contentDescription = "Page ${idx + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = LavenderContainer, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        text = "Scan Order #${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LavenderPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (rec != null) "${rec.paragraphs.size} sections" else "Unavailable",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (rec != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = rec.chapterTitle,
                                        onValueChange = { onChapterChange(draft.id, it) },
                                        label = { Text("Chapter Name") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.5f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    OutlinedTextField(
                                        value = rec.pageNumberText,
                                        onValueChange = { onPageNumberChange(draft.id, it) },
                                        label = { Text("Page #") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.7f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (rec != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp), tint = LavenderPrimary)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Extracted Paragraphs (Editable)",
                                style = MaterialTheme.typography.labelLarge,
                                color = LavenderPrimary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        rec.paragraphs.forEachIndexed { pIdx, para ->
                            OutlinedTextField(
                                value = para.text,
                                onValueChange = { onParagraphTextChange(draft.id, para.id, it) },
                                label = { Text("${para.blockType.name} ${pIdx + 1}") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        if (!rec.diagramsSummary.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Diagrams: ${rec.diagramsSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = WarmAmber)
                            Spacer(Modifier.width(6.dp))
                            Text("This page was not recognized. Go back to retake or remove it.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onBackToCamera,
                enabled = !isSavingBook,
                modifier = Modifier
                    .weight(0.9f)
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text("Add / Retake")
            }
            Button(
                onClick = onStartLearning,
                enabled = !isSavingBook && draftPages.isNotEmpty(),
                modifier = Modifier
                    .weight(1.3f)
                    .height(54.dp)
                    .testTag("start_learning_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                if (isSavingBook) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Start Learning", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
