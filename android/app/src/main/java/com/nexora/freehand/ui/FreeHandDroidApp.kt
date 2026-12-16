package com.nexora.freehand.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.nexora.freehand.runtime.FreeHandInstallVerifier
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.install.DebianRootfsArtifact
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Destination(val label: String) {
    HOME("Home"), TERMINAL("Terminal"), FILES("Files"), FREEHAND("FreeHand"), SETTINGS("Settings"), INSTALLER("Installer")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeHandDroidApp() {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    var selected by rememberSaveable { mutableIntStateOf(Destination.HOME.ordinal) }

    LaunchedEffect(rootfs) {
        val ready = withContext(Dispatchers.IO) {
            rootfsLooksValid(rootfs) && FreeHandInstallVerifier.isInstalled(
                rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT
            )
        }
        selected = if (ready) Destination.HOME.ordinal else Destination.INSTALLER.ordinal
    }

    val destination = Destination.entries[selected]
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Text("FreeHand Droid") }) },
        bottomBar = {
            NavigationBar {
                Destination.entries.filter { it != Destination.INSTALLER }.forEach { item ->
                    val index = item.ordinal
                    val icon = when (item) {
                        Destination.HOME -> Icons.Default.Home
                        Destination.TERMINAL -> Icons.Default.Terminal
                        Destination.FILES -> Icons.Default.Folder
                        Destination.FREEHAND -> Icons.Default.Code
                        Destination.SETTINGS -> Icons.Default.Settings
                        Destination.INSTALLER -> Icons.Default.Settings
                    }
                    NavigationBarItem(
                        selected = destination == item || (destination == Destination.INSTALLER && item == Destination.SETTINGS),
                        onClick = { selected = index },
                        icon = { Icon(icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        when (destination) {
            Destination.HOME -> DashboardScreen(
                padding,
                onSettings = { selected = Destination.SETTINGS.ordinal },
                onTerminal = { selected = Destination.TERMINAL.ordinal },
                onFiles = { selected = Destination.FILES.ordinal },
                onFreeHand = { selected = Destination.FREEHAND.ordinal }
            )
            Destination.TERMINAL -> LinuxTerminalScreen(padding)
            Destination.FILES -> LinuxFilesScreen(padding)
            Destination.FREEHAND -> FreeHandScreen(padding)
            Destination.SETTINGS -> SettingsHubScreen(
                padding = padding,
                onOpenInstaller = { selected = Destination.INSTALLER.ordinal }
            )
            Destination.INSTALLER -> DebianInstallerScreen(
                padding = padding,
                artifact = DebianRootfsArtifact.verifiedDownload(),
                onComplete = {
                    val autoDashboard = context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE)
                        .getBoolean("auto_dashboard_after_setup", true)
                    if (autoDashboard) selected = Destination.HOME.ordinal
                }
            )
        }
    }
}

private fun rootfsLooksValid(rootfs: File): Boolean =
    rootfs.isDirectory &&
        File(rootfs, "etc/debian_version").isFile &&
        File(rootfs, "usr/bin/bash").isFile &&
        File(rootfs, "usr/bin/apt-get").isFile &&
        File(rootfs, "usr/bin/dpkg").isFile
