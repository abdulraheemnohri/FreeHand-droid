package com.nexora.freehand.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiTerminalTextTest {
    @Test
    fun removesAnsiControlSequencesAndPreservesVisibleText() {
        val rendered = renderAnsiTerminalText("plain\u001b[2J\u001b[0m text")
        assertEquals("plain text", rendered.text)
    }

    @Test
    fun appliesAnsiForegroundAndBoldStyles() {
        val rendered = renderAnsiTerminalText("\u001b[1;31merror\u001b[0m")
        assertEquals("error", rendered.text)
        assertTrue(rendered.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(
            rendered.spanStyles.any {
                it.item.color == Color(170 / 255f, 0f, 0f)
            }
        )
    }

    @Test
    fun supportsBrightAndResetSequences() {
        val rendered = renderAnsiTerminalText("\u001b[92mgreen\u001b[39m normal")
        assertEquals("green normal", rendered.text)
        assertTrue(rendered.spanStyles.any { it.item.color == Color(85 / 255f, 1f, 85 / 255f) })
    }
}
