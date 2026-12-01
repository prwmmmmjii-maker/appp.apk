package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.QaHistoryEntry
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.ui.components.AppBackgroundBox
import com.example.ui.components.GlassCard
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueAccent
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    profile: StudentProfile,
    books: List<ScannedBook>,
    qaHistory: List<QaHistoryEntry>,
    onBack: () -> Unit
) {
    val minutes = (profile.totalStudySeconds / 60L).coerceAtLeast(0L)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Learning Progress & Memory") },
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
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatCard(
                            icon = Icons.Rounded.Schedule,
                            value = "${minutes}m",
                            label = "Study Time",
                            tint = LavenderPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        StatCard(
                            icon = Icons.Rounded.CheckCircle,
                            value = "${profile.completedParagraphsCount}",
                            label = "Paragraphs",
                            tint = EmeraldSuccess,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatCard(
                            icon = Icons.Rounded.AutoStories,
                            value = "${profile.completedPagesCount}",
                            label = "Pages Done",
                            tint = SoftBlueAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StatCard(
                            icon = Icons.Rounded.Bookmark,
                            value = "${books.size}",
                            label = "Books Scanned",
                            tint = WarmAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (profile.difficultTopics.isNotEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Topics Requiring Revision", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            profile.difficultTopics.forEach { topic ->
                                Text("• $topic", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }

                if (qaHistory.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.QuestionAnswer, null, tint = LavenderPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Recent Questions Asked", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    items(qaHistory.take(15), key = { it.id }) { qa ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Q (Page ${qa.pageNumber} • ${qa.language}): ${qa.question}",
                                style = MaterialTheme.typography.titleMedium,
                                color = LavenderPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(qa.answer, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = tint)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
