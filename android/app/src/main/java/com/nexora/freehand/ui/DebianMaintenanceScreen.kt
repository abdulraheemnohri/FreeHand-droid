package com.nexora.freehand.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.DebianMaintenanceManager
import com.nexora.freehand.runtime.DebianMaintenanceTask
import com.nexora.freehand.runtime.AppEventLog
import kotlinx.coroutines.launch

@Composable
fun DebianMaintenanceScreen(padding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var confirmingFullUpgrade by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready to check Debian package repositories.") }
    var output by remember { mutableStateOf("") }
    var lastSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun runTask(task: DebianMaintenanceTask) {
        if (running) return
        running = true
        output = ""
        lastSuccess = null
        status = when (task) {
            DebianMaintenanceTask.CHECK -> "Refreshing package indexes and checking available updates…"
            DebianMaintenanceTask.UPDATE -> "Updating installed Debian packages…"
            DebianMaintenanceTask.FULL_UPGRADE -> "Running full upgrade and removing unused packages…"
        }
        scope.launch {
            try {
                val result = DebianMaintenanceManager.run(context, task) { line ->
                    output = (output + line + "\n").takeLast(48_000)
                }
                lastSuccess = result.succeeded
                status = if (result.succeeded) {
                    when (task) {
                        DebianMaintenanceTask.CHECK -> "Repository check completed. Review the output for packages marked upgradeable."
                        DebianMaintenanceTask.UPDATE -> "Package update completed successfully."
                        DebianMaintenanceTask.FULL_UPGRADE -> "Full system upgrade and cleanup completed successfully."
                    }
                } else "APT finished with exit code ${result.exitCode}. Review the log and retry after fixing the reported issue."
                AppEventLog.append(context, "debian-maintenance", "${task.name}: exit ${result.exitCode}")
            } catch (failure: Exception) {
                lastSuccess = false
                status = failure.message ?: "Debian maintenance failed."
                output = (output + "\n" + status).takeLast(48_000)
                AppEventLog.append(context, "debian-maintenance", "Failed: ${failure.javaClass.simpleName}: ${failure.message}")
            } finally {
                running = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("DEBIAN / MAINTENANCE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("System updates", style = MaterialTheme.typography.headlineMedium)
            }
            TextButton(onClick = onBack, enabled = !running) { Text("Back") }
        }
        Text("Manage packages inside your installed Debian ARM64 environment. Updates run locally through rootless PRoot; no cloud account is required.", style = MaterialTheme.typography.bodyMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MAINTENANCE STATUS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = when (lastSuccess) {
                    true -> MaterialTheme.colorScheme.tertiary
                    false -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.onSurface
                })
                if (running) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator()
                        Text("APT is running. Keep the app open until the operation finishes.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SYSTEM OPERATIONS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Button(onClick = { runTask(DebianMaintenanceTask.CHECK) }, modifier = Modifier.fillMaxWidth(), enabled = !running) {
                    Text("Recheck all updates")
                }
                OutlinedButton(onClick = { runTask(DebianMaintenanceTask.UPDATE) }, modifier = Modifier.fillMaxWidth(), enabled = !running) {
                    Text("Update installed packages")
                }
                OutlinedButton(onClick = { confirmingFullUpgrade = true }, modifier = Modifier.fillMaxWidth(), enabled = !running) {
                    Text("Full upgrade + cleanup")
                }
                Text("The full upgrade may install or remove packages and can use significant storage and mobile data. Review the operation before confirming.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("APT OUTPUT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (output.isBlank()) {
                    Text("Command output will appear here while the check or update runs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(output, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Keep the device connected to a reliable network and power source. Do not stop Android or force-close the app during package configuration. PRoot is not a kernel security sandbox.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (confirmingFullUpgrade) {
        AlertDialog(
            onDismissRequest = { confirmingFullUpgrade = false },
            title = { Text("Confirm full Debian upgrade") },
            text = { Text("This runs apt-get update, apt-get full-upgrade -y, apt-get autoremove -y and apt-get clean. Packages may be added or removed. Continue?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingFullUpgrade = false
                    runTask(DebianMaintenanceTask.FULL_UPGRADE)
                }) { Text("Run full upgrade") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingFullUpgrade = false }) { Text("Cancel") }
            }
        )
    }
}
