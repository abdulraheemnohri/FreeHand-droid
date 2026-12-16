package com.nexora.freehand.ui

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class DeviceSnapshot(
    val memoryUsedMb: Long,
    val memoryTotalMb: Long,
    val storageFreeMb: Long,
    val networkAvailable: Boolean
)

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
    val serverState by FreeHandServerRuntime.state.collectAsState()
    val terminalRunning by LinuxTerminalRuntime.running.collectAsState()
    var rootfsReady by remember(rootfs) { mutableStateOf(isValidDebianRootfs(rootfs)) }
    var prootReady by remember(context) { mutableStateOf(ProotRuntimePaths.from(context).isAvailable) }
    var freeHandReady by remember(rootfs) { mutableStateOf(isFreeHandInstalled(rootfs)) }
    var device by remember(context) { mutableStateOf(readDeviceSnapshot(context)) }
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(rootfs) {
        while (true) {
            refreshing = true
            val result = withContext(Dispatchers.IO) {
                Triple(isValidDebianRootfs(rootfs), isFreeHandInstalled(rootfs), ProotRuntimePaths.from(context).isAvailable) to readDeviceSnapshot(context)
            }
            rootfsReady = result.first.first
            freeHandReady = result.first.second
            prootReady = result.first.third
            device = result.second
            refreshing = false
            delay(2_500)
        }
    }

    val ready = rootfsReady && prootReady && freeHandReady
    val serverUrl = when (val state = serverState) {
        is FreeHandServerState.Running -> state.url
        is FreeHandServerState.Busy -> state.url
        is FreeHandServerState.Failed -> state.url
        else -> null
    }
    val address = remember(serverUrl) { serverUrl?.let { runCatching { FreeHandServerAddress.parse(it) }.getOrNull() } }
    val serverRunning = serverState is FreeHandServerState.Running || serverState is FreeHandServerState.Busy
    val serverLabel = when (serverState) {
        FreeHandServerState.Starting -> "Starting"
        FreeHandServerState.Stopping -> "Stopping"
        is FreeHandServerState.Running -> "Online"
        is FreeHandServerState.Busy -> "Online · Busy"
        is FreeHandServerState.Failed -> "Error"
        FreeHandServerState.Stopped -> "Stopped"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF070B14), Color(0xFF0B1726), Color(0xFF080D18)))).padding(padding),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("F R E E H A N D   /   D R O I D", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Command Center", style = MaterialTheme.typography.headlineLarge)
                    Text("LOCAL LINUX ENVIRONMENT  •  ARM64", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (refreshing) CircularProgressIndicator()
                else TextButton(onClick = {
                    rootfsReady = isValidDebianRootfs(rootfs)
                    freeHandReady = isFreeHandInstalled(rootfs)
                    prootReady = ProotRuntimePaths.from(context).isAvailable
                    device = readDeviceSnapshot(context)
                }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)) {
                Column(
                    Modifier.fillMaxWidth().background(
                        Brush.linearGradient(listOf(Color(0xFF123D52), Color(0xFF25234A), Color(0xFF101B2B)))
                    ).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("01  /  SYSTEM OVERVIEW", style = MaterialTheme.typography.labelLarge, color = Color(0xFF78E7FF))
                    Text(if (ready) "All systems ready" else "Initialization required", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFF0F7FF))
                    Text(
                        when {
                            !rootfsReady -> "Debian Bookworm ARM64 is missing or incomplete."
                            !prootReady -> "Debian exists, but the native ARM64 PRoot runtime is unavailable."
                            !freeHandReady -> "Debian and PRoot are ready. Complete original FreeHand installation."
                            else -> "Core installation checks passed. Runtime services are shown below."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        StatusPill("Debian", rootfsReady)
                        StatusPill("PRoot", prootReady)
                        StatusPill("FreeHand", freeHandReady)
                    }
                    Button(onClick = onFreeHand, modifier = Modifier.fillMaxWidth(), enabled = ready, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF78E7FF), contentColor = Color(0xFF002B35))) { Text("Launch workspace") }
                    if (!ready) OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("Open installer and recovery") }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("FreeHand local server", style = MaterialTheme.typography.titleMedium)
                        StatusPill(serverLabel, serverRunning)
                    }
                    Text(
                        if (serverRunning && address != null) "Loopback service is active on this device."
                        else when (serverState) {
                            FreeHandServerState.Starting -> "Starting Debian and checking the authenticated local endpoint…"
                            FreeHandServerState.Stopping -> "Server shutdown requested…"
                            is FreeHandServerState.Failed -> (serverState as FreeHandServerState.Failed).message
                            else -> "Server is stopped. Start it to open the original FreeHand web application."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    RuntimeValue("IP address", if (serverRunning && address != null) "127.0.0.1" else "—")
                    RuntimeValue("Active port", if (serverRunning && address != null) address.port.toString() else "—")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = ready && !serverRunning && serverState !is FreeHandServerState.Starting && serverState !is FreeHandServerState.Stopping,
                            onClick = { FreeHandServerRuntime.start(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Start server") }
                        OutlinedButton(
                            enabled = serverRunning && serverState !is FreeHandServerState.Stopping,
                            onClick = { FreeHandServerRuntime.stop(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Stop") }
                    }
                    if (serverRunning) TextButton(onClick = onFreeHand) { Text("Open web interface") }
                }
            }
        }
        item {
            Text("02  /  LIVE TELEMETRY", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Memory used", device.memoryUsedMb.toString() + " / " + device.memoryTotalMb + " MB", Modifier.weight(1f))
                MetricCard("Storage free", device.storageFreeMb.toString() + " MB", Modifier.weight(1f))
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeValue("Network", if (device.networkAvailable) "Connected" else "Offline")
                    RuntimeValue("Linux terminal", if (terminalRunning) "Running" else "Stopped")
                    RuntimeValue("Debian rootfs", if (rootfsReady) "Verified" else "Not ready")
                    RuntimeValue("PRoot runtime", if (prootReady) "Available" else "Missing")
                }
            }
        }
        item {
            Text("03  /  QUICK MODULES", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("Terminal", Icons.Default.Terminal, onTerminal, Modifier.weight(1f))
                QuickAction("Files", Icons.Default.Folder, onFiles, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction("FreeHand", Icons.Default.Code, onFreeHand, Modifier.weight(1f))
                QuickAction("Settings", Icons.Default.Settings, onSettings, Modifier.weight(1f))
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Runtime architecture", style = MaterialTheme.typography.titleMedium)
                    RuntimeValue("Architecture", "Android · ARM64")
                    RuntimeValue("Linux distribution", "Debian Bookworm")
                    RuntimeValue("Execution", "Rootless PRoot")
                    RuntimeValue("Web interface", "Original FreeHand · WebView")
                    Text("The service uses loopback only. Its bearer token is never displayed on the dashboard.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RuntimeValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun StatusPill(label: String, ready: Boolean) {
    Card(
        shape = RoundedCornerShape(50),
        colors = CardDefaults.cardColors(containerColor = if (ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
    ) {
        val text = label + " · " + if (ready) "Ready" else "Pending"
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall)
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
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun readDeviceSnapshot(context: Context): DeviceSnapshot {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(memory)
    val totalMb = memory.totalMem / (1024 * 1024)
    val usedMb = ((memory.totalMem - memory.availMem).coerceAtLeast(0)) / (1024 * 1024)
    val stat = StatFs(context.filesDir.absolutePath)
    val freeStorage = stat.availableBytes / (1024 * 1024)
    val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = connectivity.activeNetwork
    val capabilities = network?.let(connectivity::getNetworkCapabilities)
    val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    return DeviceSnapshot(usedMb, totalMb, freeStorage, connected)
}

private fun isValidDebianRootfs(rootfs: File): Boolean =
    rootfs.isDirectory &&
        File(rootfs, "etc/debian_version").isFile &&
        File(rootfs, "usr/bin/bash").isFile &&
        File(rootfs, "usr/bin/apt-get").isFile &&
        File(rootfs, "usr/bin/dpkg").isFile

private fun isFreeHandInstalled(rootfs: File): Boolean =
    FreeHandInstallVerifier.isInstalled(rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT)
