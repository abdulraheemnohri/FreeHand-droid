package com.nexora.freehand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import com.nexora.freehand.runtime.FreeHandInstallVerifier
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.ProotRuntimePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DashboardScreen(
    padding: PaddingValues,
    onSettings: () -> Unit,
    onTerminal: () -> Unit,
    onFiles: () -> Unit,
    onFreeHand: () -> Unit
) {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    val prootReady = remember(context) { ProotRuntimePaths.from(context).isAvailable }
    var rootfsReady by remember(rootfs) { mutableStateOf(isValidDebianRootfs(rootfs)) }
    var freeHandReady by remember(rootfs) { mutableStateOf(isFreeHandInstalled(rootfs)) }
    LaunchedEffect(rootfs) {
        val result = withContext(Dispatchers.IO) {
            isValidDebianRootfs(rootfs) to isFreeHandInstalled(rootfs)
        }
        rootfsReady = result.first
        freeHandReady = result.second
    }
    val ready = rootfsReady && prootReady && freeHandReady
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("GOOD TO SEE YOU", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("Your Linux workspace", style = MaterialTheme.typography.headlineLarge)
                Text("A native Android home for Debian and the original FreeHand runtime.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    Modifier.fillMaxWidth().background(
                        Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .24f), MaterialTheme.colorScheme.tertiary.copy(alpha = .12f), MaterialTheme.colorScheme.surface))
                    ).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("SYSTEM OVERVIEW", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(if (ready) "Workspace online" else "Setup in progress", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        when {
                            !rootfsReady -> "Debian Bookworm ARM64 is not ready yet. Open setup to install or recover it."
                            !prootReady -> "Debian is present, but the native ARM64 PRoot runtime is unavailable."
                            !freeHandReady -> "Debian and PRoot are ready. Original FreeHand provisioning is still required."
                            else -> "Debian, native PRoot and original FreeHand have passed local checks."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("Debian", rootfsReady)
                        StatusPill("PRoot", prootReady)
                        StatusPill("FreeHand", freeHandReady)
                    }
                    Button(onClick = if (ready) onFreeHand else onSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(if (ready) "Open FreeHand workspace" else "Continue setup")
                    }
                }
            }
        }
        item {
            Text("QUICK ACCESS", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Terminal", Icons.Default.Terminal, onTerminal, Modifier.weight(1f))
                QuickAction("Files", Icons.Default.Folder, onFiles, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("FreeHand", Icons.Default.Code, onFreeHand, Modifier.weight(1f))
                QuickAction("Settings", Icons.Default.Settings, onSettings, Modifier.weight(1f))
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Runtime architecture", style = MaterialTheme.typography.titleMedium)
                    Text("Android app · Debian Bookworm ARM64 · Native PRoot · PTY terminal · Original FreeHand web interface", style = MaterialTheme.typography.bodyMedium)
                    Text("Linux files stay in app-private storage unless you explicitly share or export them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("Manage installation and app settings") }
        }
    }
}

@Composable
private fun StatusPill(label: String, ready: Boolean) {
    Card(
        shape = RoundedCornerShape(50),
        colors = CardDefaults.cardColors(
            containerColor = if (ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Text("$label · ${if (ready) "Ready" else "Pending"}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun QuickAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun isValidDebianRootfs(rootfs: File): Boolean =
    rootfs.isDirectory &&
        File(rootfs, "etc/debian_version").isFile &&
        File(rootfs, "usr/bin/bash").isFile &&
        File(rootfs, "usr/bin/apt-get").isFile &&
        File(rootfs, "usr/bin/dpkg").isFile

private fun isFreeHandInstalled(rootfs: File): Boolean =
    FreeHandInstallVerifier.isInstalled(rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT)
