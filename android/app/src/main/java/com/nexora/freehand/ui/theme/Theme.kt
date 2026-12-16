package com.nexora.freehand.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FreeHandColors = darkColorScheme(
    primary = Color(0xFFB9A7FF),
    onPrimary = Color(0xFF24105B),
    primaryContainer = Color(0xFF39266F),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFF82D9D0),
    onSecondary = Color(0xFF003733),
    secondaryContainer = Color(0xFF174F4A),
    onSecondaryContainer = Color(0xFFA0F2E8),
    tertiary = Color(0xFF9EC9FF),
    background = Color(0xFF0B0B12),
    surface = Color(0xFF15151F),
    surfaceVariant = Color(0xFF292936),
    surfaceContainer = Color(0xFF1D1D29),
    outline = Color(0xFF777487)
)

private val FreeHandShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FreeHandDroidTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FreeHandColors,
        typography = Typography(),
        shapes = FreeHandShapes,
        content = content
    )
}
