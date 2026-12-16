package com.nexora.freehand.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FreeHandColors = darkColorScheme()

@Composable
fun FreeHandDroidTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FreeHandColors, content = content)
}
