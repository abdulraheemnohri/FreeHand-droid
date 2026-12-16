package com.nexora.freehand.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Renders the common ANSI SGR styling subset while safely discarding unsupported terminal
 * control sequences. This is text styling, not a full VT100/xterm screen emulator.
 */
internal fun renderAnsiTerminalText(input: String): AnnotatedString = buildAnnotatedString {
    var foreground: Color? = null
    var background: Color? = null
    var bold = false
    var italic = false
    var underline = false
    var inverse = false
    var index = 0
    var plainStart = 0

    fun appendStyled(value: String) {
        if (value.isEmpty()) return
        val fg = if (inverse) background else foreground
        val bg = if (inverse) foreground else background
        pushStyle(
            SpanStyle(
                color = fg ?: Color.Unspecified,
                background = bg ?: Color.Unspecified,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None
            )
        )
        append(value)
        pop()
    }

    while (index < input.length) {
        if (input[index] != '\u001b') {
            index++
            continue
        }
        appendStyled(input.substring(plainStart, index))
        if (index + 1 >= input.length || input[index + 1] != '[') {
            index++
            while (index < input.length && input[index] != '\u0007' && input[index] != '\u001b') index++
            if (index < input.length && input[index] == '\u0007') index++
            plainStart = index
            continue
        }
        val end = input.indexOfFirstFrom(index + 2) { it in '@'..'~' }
        if (end < 0) {
            index = input.length
            plainStart = index
            break
        }
        val final = input[end]
        val parameters = input.substring(index + 2, end)
        if (final == 'm') {
            val values = parameters.split(';').map { it.toIntOrNull() ?: 0 }.ifEmpty { listOf(0) }
            var p = 0
            while (p < values.size) {
                when (val code = values[p]) {
                    0 -> { foreground = null; background = null; bold = false; italic = false; underline = false; inverse = false }
                    1 -> bold = true
                    2 -> bold = false
                    3 -> italic = true
                    4 -> underline = true
                    7 -> inverse = true
                    22 -> bold = false
                    23 -> italic = false
                    24 -> underline = false
                    27 -> inverse = false
                    39 -> foreground = null
                    49 -> background = null
                    in 30..37 -> foreground = ansiColor(code - 30, bright = false)
                    in 90..97 -> foreground = ansiColor(code - 90, bright = true)
                    in 40..47 -> background = ansiColor(code - 40, bright = false)
                    in 100..107 -> background = ansiColor(code - 100, bright = true)
                    38, 48 -> {
                        val isForeground = code == 38
                        if (p + 2 < values.size && values[p + 1] == 5) {
                            val color = ansi256(values[p + 2])
                            if (isForeground) foreground = color else background = color
                            p += 2
                        } else if (p + 4 < values.size && values[p + 1] == 2) {
                            val color = Color(
                                values[p + 2].coerceIn(0, 255) / 255f,
                                values[p + 3].coerceIn(0, 255) / 255f,
                                values[p + 4].coerceIn(0, 255) / 255f
                            )
                            if (isForeground) foreground = color else background = color
                            p += 4
                        }
                    }
                }
                p++
            }
        }
        index = end + 1
        plainStart = index
    }
    appendStyled(input.substring(plainStart))
}

private fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
    for (i in start until length) if (predicate(this[i])) return i
    return -1
}

private fun ansiColor(index: Int, bright: Boolean): Color {
    val normal = listOf(
        0x000000, 0xAA0000, 0x00AA00, 0xAA5500,
        0x0000AA, 0xAA00AA, 0x00AAAA, 0xAAAAAA
    )
    val vivid = listOf(
        0x555555, 0xFF5555, 0x55FF55, 0xFFFF55,
        0x5555FF, 0xFF55FF, 0x55FFFF, 0xFFFFFF
    )
    val rgb = (if (bright) vivid else normal)[index.coerceIn(0, 7)]
    return Color(
        ((rgb shr 16) and 0xff) / 255f,
        ((rgb shr 8) and 0xff) / 255f,
        (rgb and 0xff) / 255f
    )
}

private fun ansi256(value: Int): Color {
    val n = value.coerceIn(0, 255)
    if (n < 16) return ansiColor(n % 8, bright = n >= 8)
    if (n >= 232) {
        val gray = (8 + (n - 232) * 10) / 255f
        return Color(gray, gray, gray)
    }
    val cube = n - 16
    fun channel(v: Int): Float = (if (v == 0) 0 else 55 + v * 40) / 255f
    return Color(channel(cube / 36), channel((cube / 6) % 6), channel(cube % 6))
}
