package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AvatarExpression
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LavenderContainer
import com.example.ui.theme.LavenderLight
import com.example.ui.theme.LavenderPrimary
import com.example.ui.theme.SoftBlueAccent
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay
import kotlin.math.sin

@Composable
fun AnimatedTeacherAvatar(
    expression: AvatarExpression,
    speechAmplitude: Float,
    teacherName: String = "Vidya Ma'am",
    size: Dp = 180.dp,
    showWaveform: Boolean = true,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "avatar_motion")
    val breathPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath"
    )

    var isBlinking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3100L)
            isBlinking = true
            delay(130L)
            isBlinking = false
            delay(1800L)
            if (expression == AvatarExpression.ENCOURAGING) {
                isBlinking = true
                delay(110L)
                isBlinking = false
            }
        }
    }

    val eyeOpenFraction by animateFloatAsState(
        targetValue = if (isBlinking) 0.08f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "blink"
    )

    val mouthOpen by animateFloatAsState(
        targetValue = when (expression) {
            AvatarExpression.SPEAKING -> speechAmplitude.coerceIn(0.12f, 1f)
            AvatarExpression.ENCOURAGING -> 0.25f
            else -> 0.04f
        },
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "mouth"
    )

    val headTilt by animateFloatAsState(
        targetValue = when (expression) {
            AvatarExpression.LISTENING -> 5.5f
            AvatarExpression.THINKING -> -4.0f
            AvatarExpression.ENCOURAGING -> 2.5f
            else -> sin(breathPhase) * 1.4f
        },
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 220f),
        label = "headTilt"
    )

    val statusColor = when (expression) {
        AvatarExpression.SPEAKING -> LavenderPrimary
        AvatarExpression.LISTENING -> EmeraldSuccess
        AvatarExpression.THINKING -> SoftBlueAccent
        AvatarExpression.ENCOURAGING -> WarmAmber
        AvatarExpression.IDLE -> LavenderLight
    }

    val statusText = when (expression) {
        AvatarExpression.SPEAKING -> "Teaching..."
        AvatarExpression.LISTENING -> "Listening to you..."
        AvatarExpression.THINKING -> "Preparing explanation..."
        AvatarExpression.ENCOURAGING -> "Great job!"
        AvatarExpression.IDLE -> "Ready to teach"
    }

    Column(
        modifier = modifier.semantics {
            contentDescription = "$teacherName animated avatar, currently $statusText"
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            LavenderContainer,
                            Color(0xFFE0EBFF),
                            Color(0xFFF6F5FF)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f
                val bobY = sin(breathPhase) * (h * 0.012f)

                // Soft aura ring when active
                if (expression == AvatarExpression.SPEAKING || expression == AvatarExpression.LISTENING) {
                    val pulseScale = 0.44f + (speechAmplitude * 0.05f)
                    drawCircle(
                        color = statusColor.copy(alpha = 0.14f),
                        radius = w * pulseScale,
                        center = Offset(cx, h * 0.5f)
                    )
                }

                // Hair bun behind head
                rotate(degrees = headTilt, pivot = Offset(cx, h * 0.5f)) {
                    drawCircle(
                        color = Color(0xFF282032),
                        radius = w * 0.135f,
                        center = Offset(cx + w * 0.14f, h * 0.25f + bobY)
                    )
                    // Lavender hair clip
                    drawCircle(
                        color = LavenderLight,
                        radius = w * 0.032f,
                        center = Offset(cx + w * 0.10f, h * 0.27f + bobY)
                    )

                    // Shoulders & pastel lavender kurta
                    val bodyPath = Path().apply {
                        moveTo(cx - w * 0.34f, h * 1.02f)
                        quadraticTo(cx - w * 0.30f, h * 0.68f + bobY, cx - w * 0.11f, h * 0.64f + bobY)
                        lineTo(cx + w * 0.11f, h * 0.64f + bobY)
                        quadraticTo(cx + w * 0.30f, h * 0.68f + bobY, cx + w * 0.34f, h * 1.02f)
                        close()
                    }
                    drawPath(
                        path = bodyPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF8C73FF), Color(0xFF6B4EFF))
                        )
                    )

                    // Pastel dupatta drape
                    val dupattaPath = Path().apply {
                        moveTo(cx - w * 0.18f, h * 0.68f + bobY)
                        quadraticTo(cx - w * 0.03f, h * 0.85f + bobY, cx + w * 0.22f, h * 0.72f + bobY)
                        lineTo(cx + w * 0.27f, h * 0.90f)
                        quadraticTo(cx - w * 0.02f, h * 0.98f, cx - w * 0.24f, h * 0.84f)
                        close()
                    }
                    drawPath(
                        path = dupattaPath,
                        color = Color(0xFFE9E4FF).copy(alpha = 0.85f)
                    )

                    // Neck
                    drawRoundRect(
                        color = Color(0xFFE0A57F),
                        topLeft = Offset(cx - w * 0.065f, h * 0.54f + bobY),
                        size = Size(w * 0.13f, h * 0.13f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                    )

                    // Ears
                    drawCircle(
                        color = Color(0xFFE5AC87),
                        radius = w * 0.036f,
                        center = Offset(cx - w * 0.195f, h * 0.415f + bobY)
                    )
                    drawCircle(
                        color = Color(0xFFE5AC87),
                        radius = w * 0.036f,
                        center = Offset(cx + w * 0.195f, h * 0.415f + bobY)
                    )
                    // Small earrings
                    drawCircle(
                        color = Color(0xFFFBBF24),
                        radius = w * 0.014f,
                        center = Offset(cx - w * 0.198f, h * 0.448f + bobY)
                    )
                    drawCircle(
                        color = Color(0xFFFBBF24),
                        radius = w * 0.014f,
                        center = Offset(cx + w * 0.198f, h * 0.448f + bobY)
                    )

                    // Back hair halo
                    drawCircle(
                        color = Color(0xFF282032),
                        radius = w * 0.225f,
                        center = Offset(cx, h * 0.36f + bobY)
                    )

                    // Face oval
                    drawRoundRect(
                        color = Color(0xFFF0BC96),
                        topLeft = Offset(cx - w * 0.185f, h * 0.205f + bobY),
                        size = Size(w * 0.37f, h * 0.40f),
                        cornerRadius = CornerRadius(w * 0.19f, w * 0.21f)
                    )

                    // Front parted hair
                    val hairPath = Path().apply {
                        moveTo(cx - w * 0.19f, h * 0.36f + bobY)
                        quadraticTo(cx - w * 0.18f, h * 0.18f + bobY, cx, h * 0.185f + bobY)
                        quadraticTo(cx + w * 0.18f, h * 0.18f + bobY, cx + w * 0.19f, h * 0.36f + bobY)
                        quadraticTo(cx + w * 0.11f, h * 0.26f + bobY, cx, h * 0.255f + bobY)
                        quadraticTo(cx - w * 0.11f, h * 0.26f + bobY, cx - w * 0.19f, h * 0.36f + bobY)
                        close()
                    }
                    drawPath(path = hairPath, color = Color(0xFF282032))

                    // Warm blush cheeks
                    drawCircle(
                        color = Color(0xFFFB7185).copy(alpha = if (expression == AvatarExpression.ENCOURAGING) 0.28f else 0.16f),
                        radius = w * 0.042f,
                        center = Offset(cx - w * 0.115f, h * 0.455f + bobY)
                    )
                    drawCircle(
                        color = Color(0xFFFB7185).copy(alpha = if (expression == AvatarExpression.ENCOURAGING) 0.28f else 0.16f),
                        radius = w * 0.042f,
                        center = Offset(cx + w * 0.115f, h * 0.455f + bobY)
                    )

                    // Bindi
                    drawCircle(
                        color = Color(0xFF9D174D),
                        radius = w * 0.011f,
                        center = Offset(cx, h * 0.315f + bobY)
                    )

                    // Expressive eyebrows
                    val browLift = when (expression) {
                        AvatarExpression.ENCOURAGING -> -h * 0.012f
                        AvatarExpression.LISTENING -> -h * 0.008f
                        else -> 0f
                    }
                    val browStroke = Stroke(width = w * 0.014f, cap = StrokeCap.Round)
                    val leftBrow = Path().apply {
                        moveTo(cx - w * 0.12f, h * 0.34f + bobY + browLift)
                        quadraticTo(cx - w * 0.08f, h * 0.325f + bobY + browLift, cx - w * 0.04f, h * 0.34f + bobY + browLift)
                    }
                    val rightBrow = Path().apply {
                        moveTo(cx + w * 0.04f, h * 0.34f + bobY + browLift)
                        quadraticTo(cx + w * 0.08f, h * 0.325f + bobY + browLift, cx + w * 0.12f, h * 0.34f + bobY + browLift)
                    }
                    drawPath(leftBrow, Color(0xFF282032), style = browStroke)
                    drawPath(rightBrow, Color(0xFF282032), style = browStroke)

                    // Eyes with blinking
                    val eyeHeight = (w * 0.045f) * eyeOpenFraction
                    val leftEyeCenter = Offset(cx - w * 0.078f, h * 0.39f + bobY)
                    val rightEyeCenter = Offset(cx + w * 0.078f, h * 0.39f + bobY)

                    if (eyeOpenFraction > 0.25f) {
                        // Whites
                        drawOval(
                            color = Color.White,
                            topLeft = Offset(leftEyeCenter.x - w * 0.032f, leftEyeCenter.y - eyeHeight / 2f),
                            size = Size(w * 0.064f, eyeHeight)
                        )
                        drawOval(
                            color = Color.White,
                            topLeft = Offset(rightEyeCenter.x - w * 0.032f, rightEyeCenter.y - eyeHeight / 2f),
                            size = Size(w * 0.064f, eyeHeight)
                        )
                        // Irises
                        val lookOffsetX = if (expression == AvatarExpression.THINKING) w * 0.008f else 0f
                        drawCircle(
                            color = Color(0xFF2A1E24),
                            radius = w * 0.019f,
                            center = Offset(leftEyeCenter.x + lookOffsetX, leftEyeCenter.y)
                        )
                        drawCircle(
                            color = Color(0xFF2A1E24),
                            radius = w * 0.019f,
                            center = Offset(rightEyeCenter.x + lookOffsetX, rightEyeCenter.y)
                        )
                        // Eye catchlights
                        drawCircle(
                            color = Color.White,
                            radius = w * 0.006f,
                            center = Offset(leftEyeCenter.x - w * 0.006f, leftEyeCenter.y - w * 0.007f)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = w * 0.006f,
                            center = Offset(rightEyeCenter.x - w * 0.006f, rightEyeCenter.y - w * 0.007f)
                        )
                    } else {
                        // Closed eyelid arc
                        val lidStroke = Stroke(width = w * 0.012f, cap = StrokeCap.Round)
                        drawLine(
                            color = Color(0xFF282032),
                            start = Offset(leftEyeCenter.x - w * 0.03f, leftEyeCenter.y),
                            end = Offset(leftEyeCenter.x + w * 0.03f, leftEyeCenter.y),
                            strokeWidth = lidStroke.width,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color(0xFF282032),
                            start = Offset(rightEyeCenter.x - w * 0.03f, rightEyeCenter.y),
                            end = Offset(rightEyeCenter.x + w * 0.03f, rightEyeCenter.y),
                            strokeWidth = lidStroke.width,
                            cap = StrokeCap.Round
                        )
                    }

                    // Gentle modern glasses
                    val glassStroke = Stroke(width = w * 0.009f)
                    drawCircle(
                        color = Color(0xFF4C3D99).copy(alpha = 0.72f),
                        radius = w * 0.056f,
                        center = leftEyeCenter,
                        style = glassStroke
                    )
                    drawCircle(
                        color = Color(0xFF4C3D99).copy(alpha = 0.72f),
                        radius = w * 0.056f,
                        center = rightEyeCenter,
                        style = glassStroke
                    )
                    drawLine(
                        color = Color(0xFF4C3D99).copy(alpha = 0.72f),
                        start = Offset(leftEyeCenter.x + w * 0.056f, leftEyeCenter.y),
                        end = Offset(rightEyeCenter.x - w * 0.056f, rightEyeCenter.y),
                        strokeWidth = w * 0.009f
                    )

                    // Subtle nose
                    drawArc(
                        color = Color(0xFFC98B63),
                        startAngle = 15f,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = Offset(cx - w * 0.014f, h * 0.44f + bobY),
                        size = Size(w * 0.028f, h * 0.024f),
                        style = Stroke(width = w * 0.009f, cap = StrokeCap.Round)
                    )

                    // Synchronized lip-sync mouth
                    val mouthY = h * 0.515f + bobY
                    if (expression == AvatarExpression.SPEAKING && mouthOpen > 0.14f) {
                        val openHeight = w * (0.022f + mouthOpen * 0.048f)
                        val openWidth = w * (0.075f - mouthOpen * 0.012f)
                        drawOval(
                            color = Color(0xFF9F3A4E),
                            topLeft = Offset(cx - openWidth / 2f, mouthY - openHeight / 2f),
                            size = Size(openWidth, openHeight)
                        )
                        // Subtle teeth glint on open vowels
                        if (mouthOpen > 0.45f) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.9f),
                                topLeft = Offset(cx - openWidth * 0.32f, mouthY - openHeight * 0.38f),
                                size = Size(openWidth * 0.64f, openHeight * 0.28f),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    } else {
                        // Warm gentle smile
                        val smileDepth = if (expression == AvatarExpression.ENCOURAGING) h * 0.045f else h * 0.03f
                        val smilePath = Path().apply {
                            moveTo(cx - w * 0.055f, mouthY)
                            quadraticTo(cx, mouthY + smileDepth, cx + w * 0.055f, mouthY)
                        }
                        drawPath(
                            path = smilePath,
                            color = Color(0xFFA33E52),
                            style = Stroke(width = w * 0.014f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        if (showWaveform) {
            Spacer(Modifier.height(10.dp))
            AudioWaveformRow(
                active = expression == AvatarExpression.SPEAKING || expression == AvatarExpression.LISTENING,
                amplitude = speechAmplitude,
                barColor = statusColor
            )
        }

        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = statusColor.copy(alpha = 0.14f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(statusColor, CircleShape)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$teacherName • $statusText",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )
            }
        }
    }
}

@Composable
fun AudioWaveformRow(
    active: Boolean,
    amplitude: Float,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "waveform")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Row(
        modifier = modifier.height(26.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val barCount = 9
        for (i in 0 until barCount) {
            val centerWeight = 1f - (kotlin.math.abs(i - 4) / 5f)
            val wave = if (active) {
                val osc = ((sin(phase + i * 0.85f) + 1.0) / 2.0).toFloat()
                (0.22f + (amplitude.coerceAtLeast(0.25f) * 0.78f) * osc * (0.55f + 0.45f * centerWeight))
            } else {
                0.18f
            }
            val barHeight by animateFloatAsState(
                targetValue = (wave * 24f).coerceIn(4f, 24f),
                animationSpec = tween(80),
                label = "bar_$i"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(barHeight.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor.copy(alpha = if (active) 0.9f else 0.35f))
            )
        }
    }
}
