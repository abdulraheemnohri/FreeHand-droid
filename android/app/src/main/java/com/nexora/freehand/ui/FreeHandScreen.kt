package com.nexora.freehand.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.AndroidNetworkConfigWriter
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.FreeHandServerLauncher
import com.nexora.freehand.runtime.FreeHandServerSession
import com.nexora.freehand.runtime.ProotProcessSupervisor
import com.nexora.freehand.runtime.ProotRuntimePaths
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun FreeHandScreen(
    padding: PaddingValues,
    serverSession: FreeHandServerSession?,
    onServerSessionChange: (FreeHandServerSession?) -> Unit
) {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    val paths = remember(context) { ProotRuntimePaths.from(context) }
    val freeHandInstalled = remember(rootfs) {
        val manifest = File(rootfs, "var/lib/freehand-droid/freehand-install-manifest.txt")
        val cli = File(rootfs, "usr/local/bin/freehand")
        manifest.isFile &&
            manifest.readText().contains("freehand_commit=${FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT}") &&
            cli.isFile
    }
    val launcher = remember(rootfs, paths, context) {
        FreeHandServerLauncher(
            supervisor = ProotProcessSupervisor(paths, rootfs) {
                AndroidNetworkConfigWriter(context).configure(rootfs)
            },
            rootfs = rootfs
        )
    }
    val scope = rememberCoroutineScope()
    var status by remember {
        mutableStateOf("Launch the original FreeHand service inside Debian. Its upstream page opens here.")
    }
    var busy by remember { mutableStateOf(false) }
    val activeSession = serverSession

    if (activeSession != null) {
        Column(Modifier.fillMaxSize().padding(padding)) {
            OriginalFreeHandWebView(activeSession.url, Modifier.weight(1f).fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Original FreeHand service is running.", style = MaterialTheme.typography.bodySmall)
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val stopped = launcher.stop(activeSession)
                                if (stopped) {
                                    onServerSessionChange(null)
                                    status = "FreeHand service stopped."
                                } else {
                                    status = "A FreeHand task is still running. Stop was refused to protect it."
                                }
                            } catch (failure: Exception) {
                                status = failure.message ?: "FreeHand service could not be stopped."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text("Stop service") }
            }
            if (status.isNotBlank()) {
                Text(status, modifier = Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Original FreeHand", style = MaterialTheme.typography.headlineSmall)
            Text(
                "This opens the original upstream web application served by the original FreeHand CLI. " +
                    "Android does not recreate or replace its interface.",
                style = MaterialTheme.typography.bodyLarge
            )
            Button(
                enabled = !busy && paths.isAvailable && freeHandInstalled,
                onClick = {
                    scope.launch {
                        busy = true
                        status = "Starting the Debian FreeHand service…"
                        try {
                            onServerSessionChange(launcher.start())
                            status = "Connected to the original FreeHand service."
                        } catch (failure: Exception) {
                            status = failure.message ?: "FreeHand could not be started."
                        } finally {
                            busy = false
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.height(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Launch original FreeHand")
                }
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
            if (!freeHandInstalled) {
                Text(
                    "Install and verify Debian plus the original FreeHand CLI from Settings before launching.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (!paths.isAvailable) {
                Text(
                    "The packaged ARM64 PRoot runtime is not available.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                "Requires a verified Debian ARM64 rootfs, packaged PRoot runtime, and upstream FreeHand installation. " +
                    "The server URL and bearer token are kept out of the visible UI.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
