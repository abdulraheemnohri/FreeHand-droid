package com.nexora.freehand.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import android.widget.Toast
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.LinuxTerminalService
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
fun LinuxTerminalScreen(padding: PaddingValues) {
    val context = LocalContext.current
    val serviceState = remember { mutableStateOf<LinuxTerminalService?>(null) }
    val service = serviceState.value
    var output by remember { mutableStateOf("Debian ARM64 interactive terminal\nStart a session to open Bash inside PRoot.\n") }
    var command by remember { mutableStateOf("") }
    var commandHistory by remember { mutableStateOf(emptyList<String>()) }
    var sessionRunning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val emulator = remember { VtTerminalEmulator() }
    var screenVersion by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val terminalPrefs = remember(context) { context.getSharedPreferences("terminal_settings", Context.MODE_PRIVATE) }
    var fontScale by remember { mutableStateOf(terminalPrefs.getFloat("font_scale", 1f).coerceIn(0.75f, 1.5f)) }
    var terminalTheme by remember { mutableStateOf(terminalPrefs.getString("terminal_theme", "default") ?: "default") }
    val terminalBackground = when (terminalTheme) { "matrix" -> Color(0xFF06140B); "amber" -> Color(0xFF1B1206); else -> MaterialTheme.colorScheme.surfaceVariant }
    val terminalForeground = when (terminalTheme) { "matrix" -> Color(0xFF8CFF9B); "amber" -> Color(0xFFFFC66D); else -> MaterialTheme.colorScheme.onSurfaceVariant }

    DisposableEffect(context) {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                serviceState.value = (binder as? LinuxTerminalService.LocalBinder)?.getService()
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                serviceState.value = null
                sessionRunning = false
            }
        }
        val intent = Intent(context, LinuxTerminalService::class.java)
        val bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        onDispose {
            if (bound) runCatching { context.unbindService(connection) }
            // Deliberately do not stop the PTY here: the foreground service owns it
            // across navigation and Activity recreation.
        }
    }

    LaunchedEffect(service) {
        emulator.clear()
        output = ""
        screenVersion++
        var previous = ""
        service?.output?.collect { value ->
            val delta = if (value.startsWith(previous)) value.substring(previous.length) else {
                emulator.clear()
                value
            }
            emulator.feed(delta)
            previous = value
            output = value
            screenVersion++
        }
    }
    LaunchedEffect(service) {
        service?.running?.collect { sessionRunning = it }
    }
    LaunchedEffect(service) {
        service?.error?.collect { error = it }
    }

    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }

    fun copyTerminal() {
        val text = emulator.snapshot(includeScrollback = true).lines.joinToString("\n") { row -> row.joinToString("") { it.char.toString() } }
        if (text.isBlank()) {
            Toast.makeText(context, "Terminal is empty", Toast.LENGTH_SHORT).show()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("FreeHand terminal", text))
            Toast.makeText(context, "Terminal output copied", Toast.LENGTH_SHORT).show()
        }
    }

    fun pasteTerminal(bracketed: Boolean = false) {
        val clip = clipboard.primaryClip
        val text = if (clip != null && clip.itemCount > 0) runCatching { clip.getItemAt(0).coerceToText(context).toString() }.getOrNull() else null
        if (text.isNullOrEmpty()) {
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
        } else if (text.length > 8192) {
            Toast.makeText(context, "Clipboard text exceeds the 8 KiB paste limit", Toast.LENGTH_LONG).show()
        } else {
            service?.send(if (bracketed) "\u001b[200~" + text + "\u001b[201~" else text)
        }
    }

    fun sendControl(sequence: String) {
        service?.send(sequence)
    }

    fun submit() {
        val line = command
        if (line.isBlank()) return
        command = ""
        if (commandHistory.lastOrNull() != line) commandHistory = (commandHistory + line).takeLast(30)
        service?.send("$line\n")
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Linux Terminal", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (sessionRunning) "Bash · Debian ARM64 · persistent PRoot PTY" else "Session stopped",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (!sessionRunning) {
                Button(onClick = {
                    error = null
                    val intent = Intent(context, LinuxTerminalService::class.java)
                        .setAction(LinuxTerminalService.ACTION_START)
                    runCatching { ContextCompat.startForegroundService(context, intent) }
                        .onFailure { error = it.message ?: "Terminal service could not start." }
                }) { Text("Start") }
            } else {
                TextButton(onClick = { service?.stopSession() }) { Text("Stop") }
            }
        }

        val terminalSnapshot = remember(screenVersion) { emulator.snapshot(includeScrollback = true) }
        val terminalText = remember(screenVersion) {
            buildVtAnnotatedText(terminalSnapshot.lines)
        }
        SelectionContainer {
            Text(
                text = terminalText,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(terminalBackground, RoundedCornerShape(10.dp))
                    .padding(12.dp)
                    .onSizeChanged { size ->
                        val charWidth = with(density) { 8.dp.toPx() }.coerceAtLeast(1f)
                        val lineHeight = with(density) { 18.dp.toPx() }.coerceAtLeast(1f)
                        val columns = (size.width / charWidth).toInt().coerceIn(20, 240)
                        val rows = (size.height / lineHeight).toInt().coerceIn(5, 100)
                        emulator.resize(columns, rows)
                        screenVersion++
                        service?.resize(columns, rows)
                    }
                    .verticalScroll(rememberScrollState()),
                color = terminalForeground,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize * fontScale)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = { copyTerminal() }) { Text("Copy screen") }
            TextButton(enabled = sessionRunning, onClick = { pasteTerminal() }) { Text("Paste") }
            TextButton(enabled = sessionRunning, onClick = { pasteTerminal(bracketed = true) }) { Text("Bracketed paste") }
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (commandHistory.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                commandHistory.takeLast(8).asReversed().forEach { previousCommand ->
                    TextButton(onClick = { command = previousCommand }) { Text(previousCommand.take(22), maxLines = 1) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || !sessionRunning) return@onPreviewKeyEvent false
                        val sequence = when {
                            event.isCtrlPressed && event.key == Key.C -> "\u0003"
                            event.isCtrlPressed && event.key == Key.D -> "\u0004"
                            event.isCtrlPressed && event.key == Key.L -> "\u000c"
                            event.key == Key.Tab -> "\t"
                            event.key == Key.DirectionUp -> "\u001b[A"
                            event.key == Key.DirectionDown -> "\u001b[B"
                            event.key == Key.DirectionRight -> "\u001b[C"
                            event.key == Key.DirectionLeft -> "\u001b[D"
                            else -> null
                        }
                        if (sequence != null) {
                            sendControl(sequence)
                            true
                        } else false
                    },
                enabled = sessionRunning,
                singleLine = true,
                label = { Text("Command / terminal input") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() })
            )
            Button(onClick = { submit() }, enabled = sessionRunning && command.isNotBlank()) {
                Text("Run")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b") }) { Text("Esc") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[A") }) { Text("↑") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[B") }) { Text("↓") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[D") }) { Text("←") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[C") }) { Text("→") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[H") }) { Text("Home") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[F") }) { Text("End") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("F1" to "\u001bOP", "F2" to "\u001bOQ", "F3" to "\u001bOR", "F4" to "\u001bOS").forEach { (label, sequence) ->
                TextButton(enabled = sessionRunning, onClick = { sendControl(sequence) }) { Text(label) }
            }
            listOf("F5" to "\u001b[15~", "F6" to "\u001b[17~", "F7" to "\u001b[18~", "F8" to "\u001b[19~").forEach { (label, sequence) ->
                TextButton(enabled = sessionRunning, onClick = { sendControl(sequence) }) { Text(label) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("F9" to "\u001b[20~", "F10" to "\u001b[21~", "F11" to "\u001b[23~", "F12" to "\u001b[24~").forEach { (label, sequence) ->
                TextButton(enabled = sessionRunning, onClick = { sendControl(sequence) }) { Text(label) }
            }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[5~") }) { Text("PgUp") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u001b[6~") }) { Text("PgDn") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = terminalTheme == "default", onClick = { terminalTheme = "default"; terminalPrefs.edit().putString("terminal_theme", terminalTheme).apply() }, label = { Text("Default") })
            FilterChip(selected = terminalTheme == "matrix", onClick = { terminalTheme = "matrix"; terminalPrefs.edit().putString("terminal_theme", terminalTheme).apply() }, label = { Text("Matrix") })
            FilterChip(selected = terminalTheme == "amber", onClick = { terminalTheme = "amber"; terminalPrefs.edit().putString("terminal_theme", terminalTheme).apply() }, label = { Text("Amber") })
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Font", style = MaterialTheme.typography.labelMedium)
            Slider(value = fontScale, onValueChange = { fontScale = it; terminalPrefs.edit().putFloat("font_scale", it).apply() }, valueRange = 0.75f..1.5f, modifier = Modifier.weight(1f))
            Text((fontScale * 100).toInt().toString() + "%", style = MaterialTheme.typography.labelSmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = sessionRunning, onClick = { service?.interrupt() }) { Text("Ctrl+C") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u0004") }) { Text("Ctrl+D") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u000c") }) { Text("Ctrl+L") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\t") }) { Text("Tab") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u007f") }) { Text("Backspace") }
        }

        Text(
            "Long-press output to select and copy a range. Copy screen copies the rendered buffer; Paste sends clipboard text to the PTY (maximum 8 KiB). VT screen buffer supports cursor movement, erase, scrolling, SGR colours, save/restore and alternate screen. Viewport size is sent to the PTY. This is a practical VT subset, not complete xterm compatibility: mouse reporting, sixel graphics, advanced keyboard protocols and every DEC private mode are not implemented. PRoot is not a security sandbox; Linux processes retain the Android app's available permissions.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}


private fun buildVtAnnotatedText(lines: List<List<VtTerminalEmulator.Cell>>): AnnotatedString = buildAnnotatedString {
    lines.forEachIndexed { row, cells ->
        var activeStyle: VtTerminalEmulator.Style? = null
        var spanStart = 0
        cells.forEach { cell ->
            if (cell.style != activeStyle) {
                if (activeStyle != null && length > spanStart) pop()
                activeStyle = cell.style
                pushStyle(vtSpanStyle(cell.style))
                spanStart = length
            }
            append(cell.char)
        }
        if (activeStyle != null && length > spanStart) pop()
        if (row != lines.lastIndex) append('\n')
    }
}

private fun vtSpanStyle(style: VtTerminalEmulator.Style): SpanStyle {
    val foreground = style.foreground?.let(::vtColor)
    val background = style.background?.let(::vtColor)
    return SpanStyle(
        color = if (style.inverse) background ?: Color.Unspecified else foreground ?: Color.Unspecified,
        background = if (style.inverse) foreground ?: Color.Unspecified else background ?: Color.Unspecified,
        fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
        textDecoration = if (style.underline) androidx.compose.ui.text.style.TextDecoration.Underline else null
    )
}

private fun vtColor(value: Int): Color {
    if (value and 0x1000000 != 0) {
        val rgb = value and 0xffffff
        return Color(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
    }
    val palette = listOf(0x000000,0xAA0000,0x00AA00,0xAA5500,0x0000AA,0xAA00AA,0x00AAAA,0xAAAAAA,
        0x555555,0xFF5555,0x55FF55,0xFFFF55,0x5555FF,0xFF55FF,0x55FFFF,0xFFFFFF)
    val rgb = if (value < 16) palette[value.coerceAtLeast(0)] else if (value >= 232) {
        val g = 8 + (value - 232).coerceIn(0,23) * 10
        (g shl 16) or (g shl 8) or g
    } else {
        val n = (value - 16).coerceIn(0,215)
        fun ch(v: Int) = if (v == 0) 0 else 55 + v * 40
        (ch(n / 36) shl 16) or (ch((n / 6) % 6) shl 8) or ch(n % 6)
    }
    return Color(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
}
