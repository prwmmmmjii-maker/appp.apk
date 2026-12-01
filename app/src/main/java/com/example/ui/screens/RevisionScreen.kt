package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.UiState
import com.example.ui.components.AppBackgroundBox
import com.example.ui.components.GlassCard
import com.example.ui.components.LanguageSwitchPill
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueAccent
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ClassroomViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionScreen(
    viewModel: ClassroomViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.classroomState.collectAsStateWithLifecycle()
    val activeLanguage by viewModel.activeLanguage.collectAsStateWithLifecycle()
    val isAiBusy by viewModel.isAiBusy.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chapter Revision & Homework Help") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
            when (val ui = state) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = LavenderPrimary)
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(ui.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val data = ui.data
                    val allDifficultWords = data.paragraphs.flatMap { it.difficultWords }.distinct()
                    val bookmarkedParas = data.paragraphs.filter { it.bookmarked }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            LanguageSwitchPill(
                                activeLanguage = activeLanguage,
                                onSelectLanguage = viewModel::switchLanguage
                            )
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            item {
                                Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
                            }
                        }

                        items(data.chapters, key = { it.id }) { chapter ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Chapter ${chapter.chapterNumber}: ${chapter.title}",
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                        Text(
                                            text = "${chapter.completedParagraphs}/${chapter.totalParagraphs} paragraphs completed",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!chapter.summary.isNullOrBlank()) {
                                        IconButton(
                                            onClick = {
                                                viewModel.voiceManager.speak(chapter.summary, activeLanguage)
                                            }
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Read summary", tint = LavenderPrimary)
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                if (chapter.summary.isNullOrBlank()) {
                                    Button(
                                        onClick = { viewModel.generateRevisionForChapter(chapter.id) },
                                        enabled = !isAiBusy,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (isAiBusy) {
                                            CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Generating Summary & Homework Help...")
                                        } else {
                                            Icon(Icons.Rounded.AutoAwesome, null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Generate Summary, Recap & Homework Help")
                                        }
                                    }
                                } else {
                                    Text("Quick Recap", style = MaterialTheme.typography.titleMedium, color = LavenderPrimary)
                                    Text(chapter.quickRecap.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.height(10.dp))
                                    Text("Chapter Summary", style = MaterialTheme.typography.titleMedium, color = SoftBlueAccent)
                                    Text(chapter.summary, style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.height(10.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Quiz, null, tint = WarmAmber, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Homework Help (Exercises)", style = MaterialTheme.typography.titleMedium, color = WarmAmber)
                                    }
                                    Text(chapter.homeworkHelp.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        if (allDifficultWords.isNotEmpty()) {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.MenuBook, null, tint = LavenderPrimary)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Difficult Words Glossary", style = MaterialTheme.typography.titleLarge)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    allDifficultWords.forEach { entry ->
                                        Text("• $entry", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp))
                                    }
                                }
                            }
                        }

                        if (bookmarkedParas.isNotEmpty()) {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Bookmark, null, tint = WarmAmber)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Bookmarked Paragraphs", style = MaterialTheme.typography.titleLarge)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    bookmarkedParas.forEach { para ->
                                        Text(
                                            text = "Page ${para.pageNumber}: ${para.text}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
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
