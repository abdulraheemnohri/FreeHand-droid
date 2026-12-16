package com.nexora.freehand.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

private val FreeHandColors = darkColorScheme(
    primary = Color(0xFF78E7FF),
    onPrimary = Color(0xFF002B35),
    primaryContainer = Color(0xFF064B5C),
    onPrimaryContainer = Color(0xFFC5F5FF),
    secondary = Color(0xFFB7A2FF),
    onSecondary = Color(0xFF27145D),
    secondaryContainer = Color(0xFF38276D),
    onSecondaryContainer = Color(0xFFE7DEFF),
    tertiary = Color(0xFF77F0C3),
    onTertiary = Color(0xFF003829),
    background = Color(0xFF070B14),
    onBackground = Color(0xFFE8F2FF),
    surface = Color(0xFF0E1624),
    onSurface = Color(0xFFE8F2FF),
    surfaceVariant = Color(0xFF182538),
    onSurfaceVariant = Color(0xFFA7B9CC),
    surfaceContainer = Color(0xFF111D2D),
    surfaceContainerHigh = Color(0xFF17263A),
    surfaceContainerHighest = Color(0xFF203149),
    outline = Color(0xFF526B83),
    outlineVariant = Color(0xFF2A3D52)
)

private val FreeHandTypography = Typography(
    headlineLarge = Typography().headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp),
    headlineMedium = Typography().headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    titleLarge = Typography().titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = Typography().titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Typography().labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
    bodyMedium = Typography().bodyMedium.copy(lineHeight = 22.sp)
)

private val FreeHandShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun FreeHandDroidTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FreeHandColors,
        typography = FreeHandTypography,
        shapes = FreeHandShapes,
        content = content
    )
}
