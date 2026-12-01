package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.model.BookPage
import com.example.model.BookParagraph
import com.example.model.TeachingStep
import com.example.model.UiState
import com.example.ui.components.AnimatedTeacherAvatar
import com.example.ui.components.AppBackgroundBox
import com.example.ui.components.GlassCard
import com.example.ui.components.InteractiveParagraphReader
import com.example.ui.components.LanguageSwitchPill
import com.example.ui.components.StepTeachingTracker
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HighlightGold
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueAccent
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ClassroomData
import com.example.viewmodel.ClassroomViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LearningScreen(
    viewModel: ClassroomViewModel,
    onBack: () -> Unit,
    onOpenTeacherScreen: () -> Unit,
    onOpenRevisionScreen: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.classroomState.collectAsStateWithLifecycle()
    val currentParaIdx by viewModel.currentParagraphIndex.collectAsStateWithLifecycle()
    val currentStep by viewModel.currentStep.collectAsStateWithLifecycle()
    val activeLanguage by viewModel.activeLanguage.collectAsStateWithLifecycle()
    val avatarExpression by viewModel.avatarExpression.collectAsStateWithLifecycle()
    val speechAmplitude by viewModel.voiceManager.speechPulseAmplitude.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.voiceManager.isSpeaking.collectAsStateWithLifecycle()
    val isListening by viewModel.voiceManager.isListening.collectAsStateWithLifecycle()
    val isPaused by viewModel.voiceManager.isPaused.collectAsStateWithLifecycle()
    val isMuted by viewModel.voiceManager.isMuted.collectAsStateWithLifecycle()
    val spokenWordRange by viewModel.voiceManager.spokenWordRange.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.voiceManager.partialTranscript.collectAsStateWithLifecycle()
    val activeExplanation by viewModel.activeExplanation.collectAsStateWithLifecycle()
    val activeExample by viewModel.activeExample.collectAsStateWithLifecycle()
    val activeCheckPrompt by viewModel.activeCheckPrompt.collectAsStateWithLifecycle()
    val activeDifficultWords by viewModel.activeDifficultWords.collectAsStateWithLifecycle()
    val selectedSentence by viewModel.selectedSentence.collectAsStateWithLifecycle()
    val isAiBusy by viewModel.isAiBusy.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceManager.voiceError.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            if (currentStep == TeachingStep.READING || currentStep == TeachingStep.LISTENING) {
                viewModel.startReadingAloudMic()
            } else {
                viewModel.startVoiceConversationMic()
            }
        }
    }

    var questionInput by remember { mutableStateOf("") }

    when (val ui = state) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LavenderPrimary)
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                GlassCard {
                    Text("Unable to load lesson", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(ui.message, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onBack) { Text("Go Back") }
                }
            }
        }
        is UiState.Success -> {
            val data = ui.data
            LaunchedEffect(data.paragraphs.size) {
                if (data.paragraphs.isNotEmpty()) {
                    viewModel.initializeLessonIfNeeded(data)
                }
            }

            val currentPara = data.paragraphs.getOrNull(currentParaIdx)
            val currentPage = data.pages.firstOrNull { it.id == currentPara?.pageId } ?: data.pages.firstOrNull()
            val pageParagraphs = data.paragraphs.filter { it.pageId == currentPage?.id }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = data.book?.title ?: "Lesson",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Page ${currentPage?.pageNumber ?: 1} • Para ${currentParaIdx + 1}/${data.paragraphs.size.coerceAtLeast(1)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.toggleBookmarkCurrentParagraph() },
                                modifier = Modifier.testTag("bookmark_paragraph_button")
                            ) {
                                Icon(
                                    imageVector = if (currentPara?.bookmarked == true) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = "Bookmark difficult paragraph",
                                    tint = if (currentPara?.bookmarked == true) WarmAmber else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = onOpenTeacherScreen,
                                modifier = Modifier.testTag("open_teacher_screen_button")
                            ) {
                                Icon(Icons.Rounded.Face, contentDescription = "Open full teacher view", tint = LavenderPrimary)
                            }
                            IconButton(onClick = { viewModel.voiceManager.toggleMute() }) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Toggle mute"
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                    )
                }
            ) { innerPadding ->
                AppBackgroundBox(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isExpanded = maxWidth >= 720.dp
                        if (isExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                TextbookPagePane(
                                    page = currentPage,
                                    pageParagraphs = pageParagraphs,
                                    currentPara = currentPara,
                                    spokenWordRange = spokenWordRange,
                                    isSpeaking = isSpeaking,
                                    selectedSentence = selectedSentence,
                                    onSentenceTapped = viewModel::onSentenceTapped,
                                    onAskSentence = viewModel::askAboutSelectedSentence,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                TeachingPane(
                                    viewModel = viewModel,
                                    data = data,
                                    currentPara = currentPara,
                                    currentStep = currentStep,
                                    activeLanguage = activeLanguage,
                                    avatarExpression = avatarExpression,
                                    speechAmplitude = speechAmplitude,
                                    isSpeaking = isSpeaking,
                                    isListening = isListening,
                                    isPaused = isPaused,
                                    partialTranscript = partialTranscript,
                                    activeExplanation = activeExplanation,
                                    activeExample = activeExample,
                                    activeCheckPrompt = activeCheckPrompt,
                                    activeDifficultWords = activeDifficultWords,
                                    isAiBusy = isAiBusy,
                                    errorMessage = errorMessage ?: voiceError,
                                    questionInput = questionInput,
                                    onQuestionInputChange = { questionInput = it },
                                    onMicClick = {
                                        if (hasMicPermission) {
                                            if (currentStep == TeachingStep.READING || currentStep == TeachingStep.LISTENING) {
                                                viewModel.startReadingAloudMic()
                                            } else {
                                                viewModel.startVoiceConversationMic()
                                            }
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    onOpenTeacherScreen = onOpenTeacherScreen,
                                    onOpenRevisionScreen = onOpenRevisionScreen,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LanguageSwitchPill(
                                            activeLanguage = activeLanguage,
                                            onSelectLanguage = viewModel::switchLanguage
                                        )
                                        AssistChip(
                                            onClick = onOpenTeacherScreen,
                                            label = { Text("Class View") },
                                            leadingIcon = { Icon(Icons.Rounded.Face, null, Modifier.size(16.dp)) }
                                        )
                                    }
                                }
                                item {
                                    StepTeachingTracker(currentStep = currentStep)
                                }
                                // Compact Teacher Avatar + Controls Header
                                item {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            AnimatedTeacherAvatar(
                                                expression = avatarExpression,
                                                speechAmplitude = speechAmplitude,
                                                size = 86.dp,
                                                showWaveform = true
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = when (currentStep) {
                                                        TeachingStep.READING -> "Step 1: Please Read Aloud"
                                                        TeachingStep.LISTENING -> "Step 2: Listening..."
                                                        TeachingStep.EXPLANATION -> "Step 3: Simple Explanation"
                                                        TeachingStep.UNDERSTANDING_EXAMPLE -> "Step 4: Everyday Example"
                                                        TeachingStep.CHECK_UNDERSTANDING -> "Step 5: Did you understand?"
                                                        TeachingStep.COMPLETED -> "Chapter Complete!"
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = LavenderPrimary
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = activeExplanation.ifBlank {
                                                        "Read the highlighted paragraph below until the full stop, or tap Mic to read aloud."
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 4,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    IconButton(
                                                        onClick = {
                                                            if (isSpeaking) viewModel.voiceManager.pauseSpeaking()
                                                            else if (isPaused) viewModel.voiceManager.resumeSpeaking()
                                                            else viewModel.voiceManager.replayLast()
                                                        },
                                                        modifier = Modifier.size(40.dp).background(LavenderContainer, CircleShape)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                            contentDescription = "Pause or resume",
                                                            tint = LavenderPrimary
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { viewModel.voiceManager.replayLast() },
                                                        modifier = Modifier.size(40.dp).background(LavenderContainer, CircleShape)
                                                    ) {
                                                        Icon(Icons.Rounded.Replay, contentDescription = "Replay", tint = LavenderPrimary)
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            if (isListening) viewModel.voiceManager.stopListening()
                                                            else if (hasMicPermission) {
                                                                if (currentStep == TeachingStep.READING || currentStep == TeachingStep.LISTENING) {
                                                                    viewModel.startReadingAloudMic()
                                                                } else {
                                                                    viewModel.startVoiceConversationMic()
                                                                }
                                                            } else {
                                                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .size(40.dp)
                                                            .background(
                                                                if (isListening) EmeraldSuccess else LavenderPrimary,
                                                                CircleShape
                                                            )
                                                            .testTag("learning_mic_button")
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                                            contentDescription = "Speak",
                                                            tint = Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (isListening && partialTranscript.isNotBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = "Hearing: \"$partialTranscript\"",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = EmeraldSuccess
                                            )
                                        }
                                        if (isAiBusy) {
                                            Spacer(Modifier.height(8.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Vidya Ma'am is thinking...", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        val topAlert = errorMessage ?: voiceError
                                        if (!topAlert.isNullOrBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            Surface(
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = topAlert,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Original Scanned Page with Live Bounding Box Highlight
                                val imgFile = currentPage?.localImagePath?.let { File(it) }?.takeIf { it.exists() }
                                if (imgFile != null) {
                                    item {
                                        ScannedPageHighlightCard(
                                            imageFile = imgFile,
                                            currentParagraph = currentPara
                                        )
                                    }
                                }

                                // Interactive Paragraphs on this Page (Tap any sentence to hear/ask)
                                itemsIndexed(pageParagraphs, key = { _, p -> p.id }) { _, para ->
                                    val isActivePara = para.id == currentPara?.id
                                    GlassCard(
                                        containerColor = if (isActivePara) Color.White else Color.White.copy(alpha = 0.65f),
                                        borderColor = if (isActivePara) LavenderPrimary else Color.White,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                color = if (isActivePara) LavenderPrimary else LavenderContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = "${para.blockType} #${para.orderIndex + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isActivePara) Color.White else LavenderPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                            if (para.completed) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = "Completed",
                                                    tint = EmeraldSuccess,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        InteractiveParagraphReader(
                                            paragraphText = para.text,
                                            isCurrentParagraph = isActivePara,
                                            spokenWordRange = spokenWordRange,
                                            isSpeakingParagraph = isSpeaking,
                                            selectedSentence = selectedSentence,
                                            onSentenceClick = { sentence ->
                                                viewModel.onSentenceTapped(sentence)
                                            }
                                        )
                                        if (isActivePara && selectedSentence != null) {
                                            Spacer(Modifier.height(8.dp))
                                            AssistChip(
                                                onClick = { viewModel.askAboutSelectedSentence(selectedSentence!!) },
                                                label = { Text("Ask Ma'am about highlighted sentence") },
                                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp)) }
                                            )
                                        }
                                    }
                                }

                                // Step Action Buttons
                                item {
                                    StepActionControls(
                                        currentStep = currentStep,
                                        activeExample = activeExample,
                                        activeCheckPrompt = activeCheckPrompt,
                                        activeDifficultWords = activeDifficultWords,
                                        onFinishedReading = { viewModel.markReadDoneAndExplain() },
                                        onReadForMe = { viewModel.readCurrentParagraphAloud() },
                                        onYesUnderstood = { viewModel.confirmUnderstoodAndAdvance() },
                                        onNoExplainAgain = { viewModel.explainCurrentParagraph(simplerMode = true) },
                                        onOpenRevision = onOpenRevisionScreen
                                    )
                                }

                                // Ask a Question / Natural Conversation Input
                                item {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("Ask Vidya Ma'am Anything", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(8.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AssistChip(onClick = { viewModel.handleStudentMessage("Explain again") }, label = { Text("Explain again") })
                                            AssistChip(onClick = { viewModel.handleStudentMessage("Give me an example") }, label = { Text("Give example") })
                                            AssistChip(onClick = { viewModel.readCurrentParagraphAloud() }, label = { Text("Read sentence") })
                                            AssistChip(onClick = { viewModel.confirmUnderstoodAndAdvance() }, label = { Text("Next paragraph") })
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = questionInput,
                                                onValueChange = { questionInput = it },
                                                placeholder = { Text("Type doubt in English, Hindi or Hinglish...") },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(14.dp),
                                                singleLine = true
                                            )
                                            IconButton(
                                                onClick = {
                                                    if (questionInput.isNotBlank()) {
                                                        viewModel.handleStudentMessage(questionInput)
                                                        questionInput = ""
                                                    }
                                                },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .background(LavenderPrimary, CircleShape)
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send question", tint = Color.White)
                                            }
                                        }
                                        if (!errorMessage.isNullOrBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedPageHighlightCard(
    imageFile: File,
    currentParagraph: BookParagraph?
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Scanned Page • Live Paragraph Highlight",
            style = MaterialTheme.typography.labelLarge,
            color = LavenderPrimary
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(14.dp))
        ) {
            Image(
                painter = rememberAsyncImagePainter(imageFile),
                contentDescription = "Scanned textbook page",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            if (currentParagraph != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val left = ((currentParagraph.bboxLeft.toFloat() / 1000f) * size.width).coerceIn(0f, size.width)
                    val top = ((currentParagraph.bboxTop.toFloat() / 1000f) * size.height).coerceIn(0f, size.height)
                    val right = ((currentParagraph.bboxRight.toFloat() / 1000f) * size.width).coerceIn(left, size.width)
                    val bottom = ((currentParagraph.bboxBottom.toFloat() / 1000f) * size.height).coerceIn(top, size.height)
                    val boxW = (right - left).coerceAtLeast(24f)
                    val boxH = (bottom - top).coerceAtLeast(20f)
                    drawRoundRect(
                        color = HighlightGold.copy(alpha = 0.28f),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                    drawRoundRect(
                        color = LavenderPrimary,
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(10f, 10f),
                        style = Stroke(width = 4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepActionControls(
    currentStep: TeachingStep,
    activeExample: String,
    activeCheckPrompt: String,
    activeDifficultWords: List<String>,
    onFinishedReading: () -> Unit,
    onReadForMe: () -> Unit,
    onYesUnderstood: () -> Unit,
    onNoExplainAgain: () -> Unit,
    onOpenRevision: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (activeExample.isNotBlank()) {
            GlassCard(
                containerColor = Color(0xFFF0F7FF),
                borderColor = SoftBlueAccent.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = SoftBlueAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Everyday Example", style = MaterialTheme.typography.titleMedium, color = SoftBlueAccent)
                }
                Spacer(Modifier.height(4.dp))
                Text(activeExample, style = MaterialTheme.typography.bodyLarge)
            }
        }

        if (activeDifficultWords.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Difficult Words", style = MaterialTheme.typography.titleMedium, color = LavenderPrimary)
                Spacer(Modifier.height(6.dp))
                activeDifficultWords.forEach { w ->
                    Text("• $w", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }

        when (currentStep) {
            TeachingStep.READING, TeachingStep.LISTENING -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onFinishedReading,
                        modifier = Modifier.weight(1f).height(50.dp).testTag("finished_reading_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("I Read This • Explain")
                    }
                    OutlinedButton(
                        onClick = onReadForMe,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Read For Me")
                    }
                }
            }
            TeachingStep.EXPLANATION, TeachingStep.UNDERSTANDING_EXAMPLE, TeachingStep.CHECK_UNDERSTANDING -> {
                GlassCard(
                    containerColor = LavenderContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeCheckPrompt.ifBlank { "Did you understand this paragraph?" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onYesUnderstood,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("yes_understood_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Yes, Next")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
                        }
                        OutlinedButton(
                            onClick = onNoExplainAgain,
                            border = BorderStroke(1.dp, LavenderPrimary),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("no_explain_again_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("No, Easier")
                        }
                    }
                }
            }
            TeachingStep.COMPLETED -> {
                Button(
                    onClick = onOpenRevision,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Chapter Revision & Homework Help")
                }
            }
        }
    }
}

@Composable
private fun TextbookPagePane(
    page: BookPage?,
    pageParagraphs: List<BookParagraph>,
    currentPara: BookParagraph?,
    spokenWordRange: IntRange?,
    isSpeaking: Boolean,
    selectedSentence: String?,
    onSentenceTapped: (String) -> Unit,
    onAskSentence: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val imgFile = page?.localImagePath?.let { File(it) }?.takeIf { it.exists() }
        if (imgFile != null) {
            item {
                ScannedPageHighlightCard(imageFile = imgFile, currentParagraph = currentPara)
            }
        }
        itemsIndexed(pageParagraphs, key = { _, p -> p.id }) { _, para ->
            val isActive = para.id == currentPara?.id
            GlassCard(
                borderColor = if (isActive) LavenderPrimary else Color.White,
                modifier = Modifier.fillMaxWidth()
            ) {
                InteractiveParagraphReader(
                    paragraphText = para.text,
                    isCurrentParagraph = isActive,
                    spokenWordRange = spokenWordRange,
                    isSpeakingParagraph = isSpeaking,
                    selectedSentence = selectedSentence,
                    onSentenceClick = onSentenceTapped
                )
                if (isActive && selectedSentence != null) {
                    Spacer(Modifier.height(6.dp))
                    AssistChip(
                        onClick = { onAskSentence(selectedSentence) },
                        label = { Text("Ask about this sentence") }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeachingPane(
    viewModel: ClassroomViewModel,
    data: ClassroomData,
    currentPara: BookParagraph?,
    currentStep: TeachingStep,
    activeLanguage: com.example.model.TeachingLanguage,
    avatarExpression: com.example.model.AvatarExpression,
    speechAmplitude: Float,
    isSpeaking: Boolean,
    isListening: Boolean,
    isPaused: Boolean,
    partialTranscript: String,
    activeExplanation: String,
    activeExample: String,
    activeCheckPrompt: String,
    activeDifficultWords: List<String>,
    isAiBusy: Boolean,
    errorMessage: String?,
    questionInput: String,
    onQuestionInputChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onOpenTeacherScreen: () -> Unit,
    onOpenRevisionScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LanguageSwitchPill(activeLanguage = activeLanguage, onSelectLanguage = viewModel::switchLanguage)
                AssistChip(onClick = onOpenTeacherScreen, label = { Text("Full Class") })
            }
        }
        item { StepTeachingTracker(currentStep = currentStep) }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimatedTeacherAvatar(expression = avatarExpression, speechAmplitude = speechAmplitude, size = 100.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeExplanation.ifBlank { "Ready for ${data.book?.title ?: "lesson"}!" }, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onMicClick) {
                                Icon(if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (isListening) "Stop" else "Speak")
                            }
                            OutlinedButton(onClick = {
                                if (isSpeaking) viewModel.voiceManager.pauseSpeaking()
                                else if (isPaused) viewModel.voiceManager.resumeSpeaking()
                                else viewModel.voiceManager.replayLast()
                            }) {
                                Text(if (isSpeaking) "Pause" else if (isPaused) "Resume" else "Replay")
                            }
                        }
                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        item {
            StepActionControls(
                currentStep = currentStep,
                activeExample = activeExample,
                activeCheckPrompt = activeCheckPrompt,
                activeDifficultWords = activeDifficultWords,
                onFinishedReading = { viewModel.markReadDoneAndExplain() },
                onReadForMe = { viewModel.readCurrentParagraphAloud() },
                onYesUnderstood = { viewModel.confirmUnderstoodAndAdvance() },
                onNoExplainAgain = { viewModel.explainCurrentParagraph(simplerMode = true) },
                onOpenRevision = onOpenRevisionScreen
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = questionInput,
                    onValueChange = onQuestionInputChange,
                    placeholder = { Text("Ask a question...") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                IconButton(
                    onClick = {
                        if (questionInput.isNotBlank()) {
                            viewModel.handleStudentMessage(questionInput)
                            onQuestionInputChange("")
                        }
                    },
                    modifier = Modifier.size(48.dp).background(LavenderPrimary, CircleShape)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White)
                }
            }
        }
    }
}
