package com.nexora.freehand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.PtyTerminalSession
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
fun LinuxTerminalScreen(padding: PaddingValues) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PtyTerminalSession?>(null) }
    var output by remember { mutableStateOf("Debian ARM64 interactive terminal\nStart a session to open Bash inside PRoot.\n") }
    var command by remember { mutableStateOf("") }
    var sessionRunning by remember(session) { mutableStateOf(session != null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session) {
        sessionRunning = session?.running?.value == true
        session?.output?.collect { output = it }
    }
    LaunchedEffect(session) {
        session?.running?.collect { sessionRunning = it }
    }
    DisposableEffect(session) {
        onDispose { session?.close() }
    }

    fun sendControl(sequence: String) {
        val active = session ?: return
        scope.launch {
            runCatching { active.send(sequence) }
                .onFailure { error = it.message ?: "Terminal input failed." }
        }
    }

    fun submit() {
        val active = session ?: return
        val line = command
        if (line.isBlank()) return
        command = ""
        error = null
        scope.launch {
            runCatching { active.send("$line\n") }
                .onFailure { error = it.message ?: "Could not send terminal input." }
        }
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
                    if (sessionRunning) "Bash · Debian ARM64 · PRoot PTY" else "Session stopped",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (!sessionRunning) {
                Button(onClick = {
                    error = null
                    runCatching { PtyTerminalSession.start(context) }
                        .onSuccess { session = it; sessionRunning = true }
                        .onFailure { error = it.message ?: "Terminal could not start." }
                }) { Text("Start") }
            } else {
                TextButton(onClick = { session = null; sessionRunning = false }) { Text("Stop") }
            }
        }

        SelectionContainer {
            Text(
                text = renderAnsiTerminalText(output),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall
            )
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u0003") }) { Text("Ctrl+C") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u0004") }) { Text("Ctrl+D") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\u000c") }) { Text("Ctrl+L") }
            TextButton(enabled = sessionRunning, onClick = { sendControl("\t") }) { Text("Tab") }
        }

        Text(
            "Supports ANSI SGR text colours and common terminal keys. Full-screen TUI apps, cursor-addressed rendering, " +
                "mouse reporting and terminal scrollback emulation are not implemented yet. PRoot is not a security sandbox; " +
                "Linux processes retain the Android app's available permissions.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
