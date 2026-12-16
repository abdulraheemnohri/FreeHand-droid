package com.nexora.freehand.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.nexora.freehand.runtime.FreeHandInstallVerifier
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.ProotRuntimePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nexora.freehand.runtime.FreeHandServerSession
import com.nexora.freehand.runtime.install.DebianRootfsArtifact

private enum class Destination(val label: String) {
    HOME("Home"), TERMINAL("Terminal"), FILES("Files"), FREEHAND("FreeHand"), SETTINGS("Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeHandDroidApp() {
    val appContext = LocalContext.current
    val rootfsPath = remember(appContext) { File(appContext.filesDir, "linux/debian-arm64") }
    var selected by remember { mutableIntStateOf(0) }
    LaunchedEffect(rootfsPath) {
        if (!isValidDebianRootfs(rootfsPath)) selected = Destination.SETTINGS.ordinal
    }
    var activeServerSession by remember { mutableStateOf<FreeHandServerSession?>(null) }
    val destination = Destination.entries[selected]

    Scaffold(
        topBar = { TopAppBar(title = { Text("FreeHand Droid") }) },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEachIndexed { index, item ->
                    val icon = when (item) {
                        Destination.HOME -> Icons.Default.Home
                        Destination.TERMINAL -> Icons.Default.Terminal
                        Destination.FILES -> Icons.Default.Folder
                        Destination.FREEHAND -> Icons.Default.Code
                        Destination.SETTINGS -> Icons.Default.Settings
                    }
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        when (destination) {
            Destination.HOME -> HomeScreen(padding) { selected = Destination.SETTINGS.ordinal }
            Destination.TERMINAL -> InformationScreen(
                padding, "Linux Terminal",
                "A real Bash terminal will attach to the Debian ARM64 process. " +
                    "It is unavailable until the verified PRoot runtime is installed."
            )
            Destination.FILES -> InformationScreen(
                padding, "Linux Files",
                "The file browser will expose the Debian filesystem and user-approved shared folders."
            )
            Destination.FREEHAND -> FreeHandScreen(padding, activeServerSession) {
                activeServerSession = it
            }
            Destination.SETTINGS -> DebianInstallerScreen(
                padding = padding,
                artifact = DebianRootfsArtifact.verifiedDownload()
            )
        }
    }
}

@Composable
private fun HomeScreen(padding: PaddingValues, onSettings: () -> Unit) {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    val prootReady = remember(context) { ProotRuntimePaths.from(context).isAvailable }
    var rootfsReady by remember(rootfs) { mutableStateOf(isValidDebianRootfs(rootfs)) }
    var freeHandReady by remember(rootfs) { mutableStateOf(isFreeHandInstalled(rootfs)) }
    LaunchedEffect(rootfs) {
        val statuses = withContext(Dispatchers.IO) {
            isValidDebianRootfs(rootfs) to isFreeHandInstalled(rootfs)
        }
        rootfsReady = statuses.first
        freeHandReady = statuses.second
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Your Linux environment", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "A real Debian userspace for running the original Microsoft FreeHand agent.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(18.dp)) {
                    Text("DEBIAN ARM64", style = MaterialTheme.typography.labelMedium)
                    Text(
                        if (rootfsReady) "Debian Bookworm installed" else "Not installed",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        when {
                            !rootfsReady -> "Select a verified Debian archive in Settings."
                            !prootReady -> "Debian ready · PRoot runtime unavailable"
                            freeHandReady -> "Debian + PRoot + original FreeHand ready"
                            else -> "Debian + PRoot ready · FreeHand not installed"
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "No simulated shell is provided. Linux controls become available after " +
                            "the real root filesystem and native runtime pass verification."
                    )
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(18.dp)) {
                    Text("Original FreeHand", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "The upstream FreeHand repository will be installed inside Debian. " +
                            "Android integration stays outside its source tree."
                    )
                }
            }
        }
        item {
            Button(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Runtime configuration")
            }
        }
        item {
            Text(
                "Security note: PRoot provides a rootless userspace, not a kernel-level security sandbox. " +
                    "FreeHand commands can access the files and permissions available to the Linux process.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun InformationScreen(padding: PaddingValues, title: String, message: String) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(message, style = MaterialTheme.typography.bodyLarge)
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
