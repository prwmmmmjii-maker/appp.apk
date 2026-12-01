package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ScannedBook
import com.example.model.StudentProfile
import com.example.ui.components.AppBackgroundBox
import com.example.ui.components.GlassCard
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueAccent
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.GreetingStatus

@Composable
fun HomeDashboardScreen(
    profile: StudentProfile,
    books: List<ScannedBook>,
    greetingStatus: GreetingStatus = GreetingStatus.IDLE,
    onScanBook: () -> Unit,
    onOpenLibrary: () -> Unit,
    onContinueBook: (String) -> Unit,
    onOpenRevision: (String) -> Unit,
    onOpenProgress: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val lastBook = books.firstOrNull { it.id == profile.lastBookId } ?: books.firstOrNull()
    val studyMinutes = (profile.totalStudySeconds / 60L).coerceAtLeast(0L)

    AppBackgroundBox(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Namaste, ${profile.studentName}!",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Class ${profile.studentClass} • ${profile.board} • ${profile.preferredLanguage}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (greetingStatus == GreetingStatus.PLAYING) {
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                color = LavenderContainer,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("login_greeting_playing_badge")
                            ) {
                                Text(
                                    text = "Vidya Ma'am is greeting you...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LavenderPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.85f))
                            .testTag("dashboard_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = LavenderPrimary
                        )
                    }
                }
            }

            // Intelligent Memory / Continue Learning Card
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(LavenderPrimary, Color(0xFF8368FF), SoftBlueAccent)
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Psychology,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Vidya Ma'am remembers your lesson",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            if (lastBook != null) {
                                val pageLabel = profile.lastPageIndex?.takeIf { it > 0 } ?: 1
                                val paraNum = (profile.lastParagraphIndex ?: 0L) + 1L
                                Text(
                                    text = lastBook.title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Resume Page $pageLabel • Paragraph $paraNum (${profile.lastChapterTitle ?: lastBook.subject})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { onContinueBook(lastBook.id) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = LavenderPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("continue_learning_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Continue Learning", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "Ready for your first tuition class?",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Scan your school textbook pages and Vidya Ma'am will teach every paragraph step by step.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = onScanBook,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = LavenderPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("hero_scan_book_button")
                                ) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scan Your First Book", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Primary Action Grid
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DashboardActionCard(
                        icon = Icons.Rounded.CameraAlt,
                        title = "Scan Book",
                        subtitle = "Capture pages",
                        accent = LavenderPrimary,
                        bg = LavenderContainer.copy(alpha = 0.7f),
                        onClick = onScanBook,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_scan_button")
                    )
                    DashboardActionCard(
                        icon = Icons.Rounded.LibraryBooks,
                        title = "My Library",
                        subtitle = "${books.size} scanned books",
                        accent = SoftBlueAccent,
                        bg = SoftBlueContainer.copy(alpha = 0.7f),
                        onClick = onOpenLibrary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_library_button")
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DashboardActionCard(
                        icon = Icons.Rounded.TrendingUp,
                        title = "Progress",
                        subtitle = "$studyMinutes min • ${profile.completedParagraphsCount} paras",
                        accent = EmeraldSuccess,
                        bg = EmeraldSuccess.copy(alpha = 0.14f),
                        onClick = onOpenProgress,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_progress_button")
                    )
                    DashboardActionCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Revision & HW",
                        subtitle = if (lastBook != null) "Summaries & Q&A" else "Scan a book first",
                        accent = WarmAmber,
                        bg = WarmAmber.copy(alpha = 0.15f),
                        onClick = {
                            if (lastBook != null) onOpenRevision(lastBook.id) else onScanBook()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_revision_button")
                    )
                }
            }

            if (profile.difficultTopics.isNotEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = WarmAmber)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Topics to Revise",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        profile.difficultTopics.takeLast(3).forEach { topic ->
                            Text(
                                text = "• $topic",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (books.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_library),
                            contentDescription = "Empty library illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No textbooks scanned yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap 'Scan Book' to capture pages with your camera or pick photos of your textbook.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                item {
                    Text(
                        text = "Recent Textbooks",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(books.take(4), key = { it.id }) { book ->
                    val progress = if (book.totalParagraphs > 0L) {
                        (book.completedParagraphs.toFloat() / book.totalParagraphs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onContinueBook(book.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${book.subject} • ${book.totalPages} pages • ${book.completedParagraphs}/${book.totalParagraphs} paragraphs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Open book",
                                tint = LavenderPrimary
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = LavenderPrimary,
                            trackColor = LavenderContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    bg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
