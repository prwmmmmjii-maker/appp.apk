package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.model.TeachingLanguage
import com.example.model.TeachingStep
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HighlightGold
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueContainer

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
    borderColor: Color = Color.White.copy(alpha = 0.85f),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = modifier
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun AppBackgroundBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    LavenderContainer.copy(alpha = 0.45f),
                    MaterialTheme.colorScheme.background,
                    SoftBlueContainer.copy(alpha = 0.25f)
                )
            )
        )
    ) {
        content()
    }
}

@Composable
fun LanguageSwitchPill(
    activeLanguage: TeachingLanguage,
    onSelectLanguage: (TeachingLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TeachingLanguage.entries.forEach { lang ->
            val selected = lang == activeLanguage
            Surface(
                shape = RoundedCornerShape(50),
                color = if (selected) LavenderPrimary else Color.Transparent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onSelectLanguage(lang) }
                    .testTag("lang_chip_${lang.name.lowercase()}")
            ) {
                Text(
                    text = lang.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun StepTeachingTracker(
    currentStep: TeachingStep,
    modifier: Modifier = Modifier
) {
    val steps = listOf(
        TeachingStep.READING,
        TeachingStep.LISTENING,
        TeachingStep.EXPLANATION,
        TeachingStep.UNDERSTANDING_EXAMPLE,
        TeachingStep.CHECK_UNDERSTANDING
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEach { step ->
            val isDone = currentStep.stepNumber > step.stepNumber
            val isActive = currentStep == step
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isDone -> EmeraldSuccess
                                isActive -> LavenderPrimary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isDone) "✓" else step.stepNumber.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isDone || isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) LavenderPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Displays a paragraph with tappable sentences AND live word-level TTS highlighting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveParagraphReader(
    paragraphText: String,
    isCurrentParagraph: Boolean,
    spokenWordRange: IntRange?,
    isSpeakingParagraph: Boolean,
    selectedSentence: String?,
    onSentenceClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sentences = remember(paragraphText) {
        splitIntoSentences(paragraphText)
    }

    if (isCurrentParagraph && isSpeakingParagraph && spokenWordRange != null) {
        val annotated = buildAnnotatedString {
            val safeStart = spokenWordRange.first.coerceIn(0, paragraphText.length)
            val safeEnd = (spokenWordRange.last + 1).coerceIn(safeStart, paragraphText.length)
            append(paragraphText.substring(0, safeStart))
            withStyle(
                SpanStyle(
                    background = HighlightGold,
                    color = Color(0xFF1A1829),
                    fontWeight = FontWeight.Bold
                )
            ) {
                append(paragraphText.substring(safeStart, safeEnd))
            }
            append(paragraphText.substring(safeEnd))
        }
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyLarge,
            modifier = modifier.fillMaxWidth()
        )
    } else {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            sentences.forEach { sentence ->
                val isSelected = selectedSentence == sentence
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = when {
                        isSelected -> HighlightGold.copy(alpha = 0.75f)
                        isCurrentParagraph -> LavenderContainer.copy(alpha = 0.55f)
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSentenceClick(sentence) }
                ) {
                    Text(
                        text = sentence,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

fun splitIntoSentences(text: String): List<String> {
    val parts = text.split(Regex("(?<=[.!?।])\\s+")).filter { it.isNotBlank() }
    return if (parts.isEmpty()) listOf(text) else parts
}
