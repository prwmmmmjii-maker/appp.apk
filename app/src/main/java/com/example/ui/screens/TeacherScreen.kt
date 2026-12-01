package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.TeacherVoicePreset
import com.example.model.TeachingStep
import com.example.model.UiState
import com.example.ui.components.AnimatedTeacherAvatar
import com.example.ui.components.AppBackgroundBox
import com.example.ui.components.GlassCard
import com.example.ui.components.LanguageSwitchPill
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderPrimary
import com.example.viewmodel.ClassroomViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TeacherScreen(
    viewModel: ClassroomViewModel,
    onBackToBookPage: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.classroomState.collectAsStateWithLifecycle()
    val currentParaIdx by viewModel.currentParagraphIndex.collectAsStateWithLifecycle()
    val currentStep by viewModel.currentStep.collectAsStateWithLifecycle()
    val activeLanguage by viewModel.activeLanguage.collectAsStateWithLifecycle()
    val voicePreset by viewModel.voicePreset.collectAsStateWithLifecycle()
    val speechRate by viewModel.speechRate.collectAsStateWithLifecycle()
    val avatarExpression by viewModel.avatarExpression.collectAsStateWithLifecycle()
    val conversation by viewModel.conversation.collectAsStateWithLifecycle()
    val speechAmplitude by viewModel.voiceManager.speechPulseAmplitude.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.voiceManager.isSpeaking.collectAsStateWithLifecycle()
    val isListening by viewModel.voiceManager.isListening.collectAsStateWithLifecycle()
    val isPaused by viewModel.voiceManager.isPaused.collectAsStateWithLifecycle()
    val isMuted by viewModel.voiceManager.isMuted.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.voiceManager.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceManager.voiceError.collectAsStateWithLifecycle()
    val isAiBusy by viewModel.isAiBusy.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    var showVoiceSheet by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val micLauncher = rememberLauncherForActivityResult(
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

    LaunchedEffect(conversation.size) {
        if (conversation.isNotEmpty()) {
            listState.animateScrollToItem(conversation.lastIndex)
        }
    }

    val currentPara = (state as? UiState.Success)?.data?.paragraphs?.getOrNull(currentParaIdx)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${voicePreset.displayName} • Live Tuition") },
                navigationIcon = {
                    IconButton(onClick = onBackToBookPage) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onBackToBookPage) {
                        Icon(Icons.Rounded.MenuBook, contentDescription = "View textbook page", tint = LavenderPrimary)
                    }
                    IconButton(onClick = { showVoiceSheet = true }, modifier = Modifier.testTag("voice_settings_sheet_button")) {
                        Icon(Icons.Rounded.Speed, contentDescription = "Voice and speed settings")
                    }
                    IconButton(onClick = { viewModel.voiceManager.toggleMute() }) {
                        Icon(
                            if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Mute"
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
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LanguageSwitchPill(
                    activeLanguage = activeLanguage,
                    onSelectLanguage = viewModel::switchLanguage
                )
                Spacer(Modifier.height(10.dp))

                // Centerpiece Animated AI Female Teacher Avatar
                AnimatedTeacherAvatar(
                    expression = avatarExpression,
                    speechAmplitude = speechAmplitude,
                    teacherName = voicePreset.displayName,
                    size = 188.dp,
                    showWaveform = true
                )

                if (currentPara != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = LavenderContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Studying Page ${currentPara.pageNumber}, Para ${currentParaIdx + 1}: \"${currentPara.text.take(90)}${if (currentPara.text.length > 90) "..." else ""}\"",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Conversation History Stream
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(conversation, key = { it.id }) { turn ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (turn.isTeacher) Arrangement.Start else Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (turn.isTeacher) Color.White else LavenderPrimary,
                                tonalElevation = 2.dp,
                                modifier = Modifier.fillMaxWidth(0.86f)
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    if (!turn.stepLabel.isNullOrBlank()) {
                                        Text(
                                            text = turn.stepLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LavenderPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                    }
                                    Text(
                                        text = turn.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (turn.isTeacher) MaterialTheme.colorScheme.onSurface else Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                if (isListening && partialTranscript.isNotBlank()) {
                    Text(
                        text = "Listening: \"$partialTranscript\"",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldSuccess,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                if (isAiBusy) {
                    Text(
                        text = "Vidya Ma'am is thinking...",
                        style = MaterialTheme.typography.labelMedium,
                        color = LavenderPrimary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                val combinedErr = errorMessage ?: voiceError
                if (!combinedErr.isNullOrBlank()) {
                    Text(
                        text = combinedErr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                // Quick Conversational Commands
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AssistChip(onClick = { viewModel.handleStudentMessage("Explain again") }, label = { Text("Explain again") })
                    AssistChip(onClick = { viewModel.handleStudentMessage("Give me an example") }, label = { Text("Give example") })
                    AssistChip(onClick = { viewModel.readCurrentParagraphAloud() }, label = { Text("Read sentence") })
                    AssistChip(onClick = { viewModel.confirmUnderstoodAndAdvance() }, label = { Text("Next paragraph") })
                }

                Spacer(Modifier.height(6.dp))

                // Voice Control Deck + Interruptible Microphone
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (isSpeaking) viewModel.voiceManager.pauseSpeaking()
                                else if (isPaused) viewModel.voiceManager.resumeSpeaking()
                                else viewModel.voiceManager.replayLast()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                if (isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Pause or resume",
                                tint = LavenderPrimary
                            )
                        }

                        // Primary Interruptible Mic Button
                        Surface(
                            onClick = {
                                if (isListening) {
                                    viewModel.voiceManager.stopListening()
                                } else if (hasMicPermission) {
                                    if (currentStep == TeachingStep.READING || currentStep == TeachingStep.LISTENING) {
                                        viewModel.startReadingAloudMic()
                                    } else {
                                        viewModel.startVoiceConversationMic()
                                    }
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            shape = CircleShape,
                            color = if (isListening) EmeraldSuccess else LavenderPrimary,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("teacher_mic_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = "Speak to interrupt or answer",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.voiceManager.replayLast() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = "Replay explanation", tint = LavenderPrimary)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("Ask or answer by typing...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (textInput.isNotBlank()) {
                                    viewModel.handleStudentMessage(textInput)
                                    textInput = ""
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(LavenderPrimary, CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    if (showVoiceSheet) {
        ModalBottomSheet(onDismissRequest = { showVoiceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Teacher Voice & Speed", style = MaterialTheme.typography.titleLarge)
                Text("Voice Speed: ${String.format("%.2fx", speechRate)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.65f..1.4f
                )
                Text("Select Female Voice", style = MaterialTheme.typography.labelLarge)
                TeacherVoicePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = preset == voicePreset,
                        onClick = { viewModel.selectVoicePreset(preset) },
                        label = { Text("${preset.displayName} (${preset.subtitle})") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
