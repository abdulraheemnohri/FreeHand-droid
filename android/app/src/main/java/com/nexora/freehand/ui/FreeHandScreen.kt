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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.FreeHandInstallVerifier
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.FreeHandServerRuntime
import com.nexora.freehand.runtime.FreeHandServerState
import com.nexora.freehand.runtime.ProotRuntimePaths
import java.io.File

@Composable
fun FreeHandScreen(padding: PaddingValues) {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    val paths = remember(context) { ProotRuntimePaths.from(context) }
    val freeHandInstalled = remember(rootfs) {
        FreeHandInstallVerifier.isInstalled(rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT)
    }
    val serverState by FreeHandServerRuntime.state.collectAsState()
    val activeUrl = when (val state = serverState) {
        is FreeHandServerState.Running -> state.url
        is FreeHandServerState.Busy -> state.url
        is FreeHandServerState.Failed -> state.url
        else -> null
    }
    val busy = serverState is FreeHandServerState.Starting ||
        serverState is FreeHandServerState.Stopping

    if (activeUrl != null) {
        Column(Modifier.fillMaxSize().padding(padding)) {
            OriginalFreeHandWebView(activeUrl, Modifier.weight(1f).fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (busy) "FreeHand service is stopping…" else "Original FreeHand service is running.",
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(
                    enabled = !busy,
                    onClick = { FreeHandServerRuntime.stop(context) }
                ) { Text("Stop service") }
            }
            when (val state = serverState) {
                is FreeHandServerState.Busy -> Text(
                    state.message,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
                is FreeHandServerState.Failed -> Text(
                    state.message,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                else -> Unit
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
                    runCatching { FreeHandServerRuntime.start(context) }.onFailure { failure ->
                        FreeHandServerRuntime.publish(
                            FreeHandServerState.Failed(
                                failure.message ?: "Android could not start the FreeHand foreground service."
                            )
                        )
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
            when (val state = serverState) {
                FreeHandServerState.Starting -> Text("Starting the Debian FreeHand service…")
                FreeHandServerState.Stopping -> Text("Stopping the Debian FreeHand service…")
                is FreeHandServerState.Failed -> Text(
                    state.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                else -> Text(
                    "Launch the original FreeHand service inside Debian. Its upstream page opens here.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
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
                "The server runs under an Android foreground service with a persistent notification. " +
                    "Its URL and bearer token are kept out of notifications and service intents.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
