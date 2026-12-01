package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = LavenderPrimary,
    onPrimary = PureWhite,
    primaryContainer = LavenderContainer,
    onPrimaryContainer = OnLavenderContainer,
    secondary = SoftBlueAccent,
    onSecondary = PureWhite,
    secondaryContainer = SoftBlueContainer,
    onSecondaryContainer = OnSoftBlueContainer,
    tertiary = WarmAmber,
    onTertiary = InkDark,
    tertiaryContainer = WarmAmberContainer,
    background = SoftGreyBackground,
    onBackground = InkDark,
    surface = PureWhite,
    onSurface = InkDark,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkMuted,
    error = CoralError,
    errorContainer = CoralContainer,
    outline = Color(0xFFD6D3EA)
)

private val DarkColorScheme = darkColorScheme(
    primary = LavenderDarkPrimary,
    onPrimary = Color(0xFF1F1260),
    primaryContainer = LavenderDarkContainer,
    onPrimaryContainer = LavenderContainer,
    secondary = SoftBlueDark,
    onSecondary = Color(0xFF0A244D),
    secondaryContainer = Color(0xFF1B3A6B),
    onSecondaryContainer = SoftBlueContainer,
    tertiary = WarmAmber,
    background = DarkBackground,
    onBackground = Color(0xFFF3F2FA),
    surface = DarkSurface,
    onSurface = Color(0xFFF3F2FA),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFBDB9D4),
    error = CoralError,
    outline = Color(0xFF3F3B5C)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun VidyaTutorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
