package com.nexora.freehand.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.AppEventLog

private enum class SettingsPage { HOME, LOGS, APP, MAINTENANCE }

@Composable
fun SettingsHubScreen(
    padding: PaddingValues,
    onOpenInstaller: () -> Unit
) {
    var page by remember { mutableStateOf(SettingsPage.HOME) }
    val context = LocalContext.current
    when (page) {
        SettingsPage.HOME -> LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("CONTROL  /  CENTER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text("Settings", style = MaterialTheme.typography.headlineLarge)
                Text("Configure your local Linux workspace, appearance and diagnostics.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                SettingsEntry("Linux environment", "Debian installation, recovery and provisioning", "Open installer", onInstaller = onOpenInstaller)
            }
            item {
                SettingsEntry("Debian system updates", "Recheck repositories, update packages and run full system maintenance", "Manage updates", onInstaller = { page = SettingsPage.MAINTENANCE })
            }
            item {
                SettingsEntry("Application settings", "Appearance, behaviour and diagnostics preferences", "Configure", onInstaller = { page = SettingsPage.APP })
            }
            item {
                SettingsEntry("Logs & diagnostics", "Installation history and app diagnostic events", "View logs", onInstaller = { page = SettingsPage.LOGS })
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SECURITY  /  LOCAL FIRST", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                        Text("Runtime security", style = MaterialTheme.typography.titleMedium)
                        Text("Debian runs in app-private storage through rootless PRoot. PRoot is not a kernel security sandbox. Avoid running untrusted commands or exposing the local FreeHand server to untrusted networks.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        SettingsPage.LOGS -> LogsPage(padding) { page = SettingsPage.HOME }
        SettingsPage.APP -> AppPreferencesPage(padding) { page = SettingsPage.HOME }
        SettingsPage.MAINTENANCE -> DebianMaintenanceScreen(padding) { page = SettingsPage.HOME }
    }
}

@Composable
private fun SettingsEntry(
    title: String,
    description: String,
    action: String,
    onInstaller: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onInstaller) { Text(action) }
        }
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun LogsPage(padding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    var contents by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { contents = AppEventLog.read(context) }
    val allLines = contents.lineSequence().filter { it.isNotBlank() }.toList().asReversed()
    val lines = allLines.filter { it.contains(query, ignoreCase = true) }
    val clipboard = remember(context) { context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val saveLogLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(contents.toByteArray(Charsets.UTF_8)) } }
                .onSuccess { Toast.makeText(context, "Log file saved", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "Could not save log: " + (it.message ?: "unknown error"), Toast.LENGTH_LONG).show() }
        }
    }
    fun copyText(text: String, label: String) {
        if (text.isBlank()) return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, label + " copied", Toast.LENGTH_SHORT).show()
    }
    Column(
        Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PageHeader("Logs & diagnostics", onBack)
        Text("Recent app and installation events. Sensitive credentials and command arguments are not intentionally recorded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search logs") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { contents = AppEventLog.read(context) }) { Text("Refresh") }
            OutlinedButton(onClick = { copyText(contents, "Diagnostic logs") }, enabled = contents.isNotBlank()) { Text("Copy all") }
            OutlinedButton(onClick = {
                if (contents.isNotBlank()) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "FreeHand Droid diagnostics")
                        .putExtra(Intent.EXTRA_TEXT, contents)
                    context.startActivity(Intent.createChooser(send, "Share diagnostic logs"))
                }
            }, enabled = contents.isNotBlank()) { Text("Share") }
        }
        OutlinedButton(onClick = { saveLogLauncher.launch("freehand-droid-logs.txt") }, enabled = contents.isNotBlank()) { Text("Save .txt") }
        OutlinedButton(onClick = { AppEventLog.clear(context); contents = "" }) {
            Icon(Icons.Default.CleaningServices, contentDescription = null)
            Text(" Clear logs")
        }
        if (lines.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Icon(Icons.Default.BugReport, contentDescription = null)
                    Text("No diagnostic events yet", style = MaterialTheme.typography.titleMedium)
                    Text("Installation and runtime events will appear here.", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(lines) { line ->
                    Text(line, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { copyText(line, "Log entry") }) { Text("Copy entry") }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun AppPreferencesPage(padding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE) }
    var keepAwake by remember { mutableStateOf(prefs.getBoolean("keep_awake_during_install", true)) }
    var autoDashboard by remember { mutableStateOf(prefs.getBoolean("auto_dashboard_after_setup", true)) }
    var detailedLogs by remember { mutableStateOf(prefs.getBoolean("detailed_diagnostics", true)) }
    Column(
        Modifier.fillMaxSize().padding(padding).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageHeader("Application settings", onBack)
        Text("Preferences are stored locally on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PreferenceRow("Keep screen awake during setup", "Avoid display sleep while a long install is running.", keepAwake) {
            keepAwake = it; prefs.edit().putBoolean("keep_awake_during_install", it).apply()
        }
        PreferenceRow("Open dashboard after setup", "Return to Home when Debian and FreeHand are verified.", autoDashboard) {
            autoDashboard = it; prefs.edit().putBoolean("auto_dashboard_after_setup", it).apply()
        }
        PreferenceRow("Detailed diagnostics", "Record installation milestones and non-sensitive errors.", detailedLogs) {
            detailedLogs = it; prefs.edit().putBoolean("detailed_diagnostics", it).apply()
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Text("Midnight interface with cyan and violet accents, layered surfaces, high-contrast controls and rounded panels. Terminal colour themes remain independently configurable from the terminal screen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PreferenceRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}
