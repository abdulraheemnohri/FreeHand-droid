package com.nexora.freehand.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.nexora.freehand.runtime.AppEventLog
import androidx.compose.ui.unit.dp
import com.nexora.freehand.runtime.install.DebianRootfsArtifact
import com.nexora.freehand.runtime.install.DebianRootfsInstallCoordinator
import com.nexora.freehand.runtime.install.LocalRootfsArchiveImporter
import com.nexora.freehand.runtime.install.DebianRootfsRecovery
import com.nexora.freehand.runtime.install.RootfsRecoveryStatus
import com.nexora.freehand.runtime.install.RootfsInstallState
import com.nexora.freehand.runtime.install.VerifiedArtifact
import com.nexora.freehand.runtime.FreeHandInstallVerifier
import com.nexora.freehand.runtime.FreeHandProvisioningPhase
import com.nexora.freehand.runtime.FreeHandProvisioningService
import com.nexora.freehand.runtime.FreeHandProvisioningState
import com.nexora.freehand.runtime.ProotRuntimePaths
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DebianInstallerScreen(padding: PaddingValues, artifact: VerifiedArtifact?, onComplete: () -> Unit = {}) {
    val context = LocalContext.current
    val view = LocalView.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64") }
    val archive = remember(context) { File(context.cacheDir, "debian-bookworm-arm64.tar.gz") }
    val coordinator = remember { DebianRootfsInstallCoordinator() }
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("debian_installer", android.content.Context.MODE_PRIVATE) }
    var rootfsValid by remember(rootfs) { mutableStateOf(isValidDebianRootfs(rootfs)) }
    val provisioningState by FreeHandProvisioningState.state.collectAsState()
    val prootAvailable = remember(context) { ProotRuntimePaths.from(context).isAvailable }
    var state by remember {
        mutableStateOf(
            when {
                rootfsValid -> "Debian rootfs validation passed."
                rootfs.exists() -> "An incomplete or invalid rootfs directory exists. Automatic deletion is disabled."
                else -> preferences.getString("last_state", "Debian ARM64 is not installed.") ?: "Debian ARM64 is not installed."
            }
        )
    }
    var busy by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf<RootfsInstallState?>(null) }
    var installJob by remember { mutableStateOf<Job?>(null) }
    var completionHandled by remember { mutableStateOf(false) }
    val keepAwake = remember(context) { context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).getBoolean("keep_awake_during_install", true) }
    androidx.compose.runtime.SideEffect { view.keepScreenOn = busy && keepAwake }
    androidx.compose.runtime.DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
    val archivePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !busy && !rootfs.exists()) {
            installJob = scope.launch {
                busy = true
                try {
                    state = "Importing and verifying the selected Debian archive..."
                    val source = context.contentResolver.openInputStream(uri)
                        ?: error("Could not open the selected archive")
                    source.use {
                        LocalRootfsArchiveImporter().copyAndVerify(
                            input = it,
                            destination = archive,
                            expectedSha256 = DebianRootfsArtifact.SHA256,
                            maxBytes = DebianRootfsArtifact.MAX_ARCHIVE_BYTES
                        )
                    }
                    state = "Archive SHA-256 verified. Extracting Debian..."
                    coordinator.installLocalArchive(
                        archiveFile = archive,
                        expectedSha256 = DebianRootfsArtifact.SHA256,
                        rootfsDirectory = rootfs,
                        minimumFreeBytes = MINIMUM_FREE_BYTES
                    ) { next ->
                        installProgress = next
                        state = next.toDisplayText()
                        if (next !is RootfsInstallState.Downloading && next !is RootfsInstallState.Extracting) AppEventLog.append(context, "debian-install", state)
                        if (next is RootfsInstallState.Installed) rootfsValid = true
                        if (next !is RootfsInstallState.Downloading &&
                            next !is RootfsInstallState.Extracting
                        ) {
                            preferences.edit().putString("last_state", state).apply()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    state = "Local archive import cancelled; partial data was removed."
                    preferences.edit().putString("last_state", state).apply()
                    throw cancelled
                } catch (failure: Exception) {
                    installProgress = RootfsInstallState.Failed(failure.message ?: "Local Debian installation failed.")
                    state = failure.message ?: "Local Debian installation failed."
                    preferences.edit().putString("last_state", state).apply()
                } finally {
                    busy = false
                    installJob = null
                }
            }
        }
    }

    LaunchedEffect(rootfs, archive, artifact?.id) {
        val recovery = withContext(Dispatchers.IO) {
            DebianRootfsRecovery().recover(rootfs, archive)
        }
        rootfsValid = recovery.status == RootfsRecoveryStatus.INSTALLED
        AppEventLog.append(context, "debian-recovery", "Recovery status: " + recovery.status + "; removed staging: " + recovery.removedStagingDirectories + "; removed partial archives: " + recovery.removedPartialArchives)
        if (rootfsValid && isFreeHandInstalled(rootfs)) {
            FreeHandProvisioningState.finish(
                FreeHandProvisioningPhase.SUCCEEDED,
                "Original FreeHand is installed at the pinned upstream commit."
            )
        }
        state = when (recovery.status) {
            RootfsRecoveryStatus.INSTALLED -> "Debian rootfs validation passed. Interrupted temporary files were reconciled."
            RootfsRecoveryStatus.NOT_INSTALLED -> "No Debian rootfs is installed. Interrupted temporary files were cleaned."
            RootfsRecoveryStatus.NEEDS_MANUAL_RECOVERY ->
                "An incomplete or invalid rootfs directory exists. It was preserved for manual recovery."
        }
        preferences.edit().putString("last_state", state).apply()

        // First-run bootstrap: download the pinned repository asset and install it without
        // requiring the user to open a browser, download an Actions artifact, or pick a file.
        if (recovery.status == RootfsRecoveryStatus.NOT_INSTALLED && artifact != null) {
            busy = true
            try {
                coordinator.install(
                    artifact = artifact,
                    archiveFile = archive,
                    rootfsDirectory = rootfs,
                    minimumFreeBytes = MINIMUM_FREE_BYTES
                ) { next ->
                    installProgress = next
                    state = next.toDisplayText()
                    if (next is RootfsInstallState.Installed) rootfsValid = true
                    if (next !is RootfsInstallState.Downloading &&
                        next !is RootfsInstallState.Extracting
                    ) {
                        preferences.edit().putString("last_state", state).apply()
                    }
                }
            } catch (cancelled: CancellationException) {
                state = "Automatic Debian installation cancelled."
                preferences.edit().putString("last_state", state).apply()
                throw cancelled
            } catch (failure: Exception) {
                installProgress = RootfsInstallState.Failed(failure.message ?: "Automatic Debian download or installation failed.")
                state = failure.message ?: "Automatic Debian download or installation failed."
                preferences.edit().putString("last_state", state).apply()
            } finally {
                busy = false
            }
        }
    }

    // Once Debian is verified and the packaged PRoot runtime is available, install the
    // pinned upstream FreeHand CLI automatically. A cancelled/failed attempt is not looped;
    // the user can explicitly retry from this screen.
    LaunchedEffect(rootfsValid, prootAvailable, provisioningState.phase) {
        if (!rootfsValid || !prootAvailable) return@LaunchedEffect
        if (provisioningState.phase != FreeHandProvisioningPhase.IDLE) return@LaunchedEffect

        val alreadyInstalled = withContext(Dispatchers.IO) {
            FreeHandInstallVerifier.isInstalled(
                rootfs,
                FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT
            )
        }
        if (alreadyInstalled) {
            FreeHandProvisioningState.finish(
                FreeHandProvisioningPhase.SUCCEEDED,
                "Original FreeHand is already installed and verified."
            )
        } else {
            context.startForegroundService(
                Intent(context, FreeHandProvisioningService::class.java)
                    .setAction(FreeHandProvisioningService.ACTION_START)
            )
        }
    }

    LaunchedEffect(provisioningState.phase, provisioningState.message) {
        if (provisioningState.phase != FreeHandProvisioningPhase.IDLE) {
            AppEventLog.append(context, "freehand-provisioning", provisioningState.phase.toString() + ": " + provisioningState.message)
        }
    }
    LaunchedEffect(rootfsValid, provisioningState.phase) {
        if (!completionHandled && rootfsValid && provisioningState.phase == FreeHandProvisioningPhase.SUCCEEDED) {
            val installed = withContext(Dispatchers.IO) {
                FreeHandInstallVerifier.isInstalled(rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT)
            }
            if (installed) {
                completionHandled = true
                AppEventLog.append(context, "setup-complete", "Debian and original FreeHand verified; setup screen can close.")
                onComplete()
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("SYSTEM / INSTALLATION", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text("Debian ARM64", style = MaterialTheme.typography.headlineMedium)
        Text("Deploy a real Debian Bookworm userspace into private app storage. The environment runs through rootless PRoot.", style = MaterialTheme.typography.bodyLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ROOT FILESYSTEM", style = MaterialTheme.typography.labelLarge)
                    Text(when { rootfsValid -> "READY"; rootfs.exists() -> "RECOVERY"; busy -> "IN PROGRESS"; else -> "NOT INSTALLED" }, style = MaterialTheme.typography.labelLarge, color = if (rootfsValid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary)
                }
                Text(when { rootfsValid -> "Debian environment verified"; rootfs.exists() -> "Manual recovery required"; busy -> "Setting up your Linux environment"; else -> "Ready for first-time setup" }, style = MaterialTheme.typography.titleLarge)
                Text(state, style = MaterialTheme.typography.bodyMedium)
                if (busy) {
                    val progress = installProgress?.let(::rootfsProgressFraction)
                    if (progress == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    else {
                        LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                        Text("${(progress * 100).toInt()}% complete", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text("Install location · ${rootfs.absolutePath}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("SETUP PIPELINE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                InstallerStep("01", "Storage check", "Verify available space before installation.", installProgress is RootfsInstallState.Preparing || rootfsValid)
                InstallerStep("02", "Secure download", "Fetch the pinned ARM64 archive and verify SHA-256.", installProgress is RootfsInstallState.Downloading || installProgress is RootfsInstallState.ArchiveVerified || installProgress is RootfsInstallState.Extracting || rootfsValid)
                InstallerStep("03", "Rootfs extraction", "Safely unpack Debian into a staging directory.", installProgress is RootfsInstallState.Extracting || rootfsValid)
                InstallerStep("04", "Environment validation", "Check Debian binaries and activate the root filesystem.", rootfsValid)
            }
        }
        if (rootfs.exists() && !rootfsValid) {
            Text(
                "A directory exists at the installation path but is not a validated Debian rootfs. " +
                    "It has not been deleted automatically; inspect or recover it before retrying.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (artifact != null) {
                Button(enabled = !busy && !rootfs.exists(), onClick = {
                    val selectedArtifact = artifact
                    installJob = scope.launch {
                        busy = true
                        installProgress = null
                        try {
                            coordinator.install(selectedArtifact, archive, rootfs, MINIMUM_FREE_BYTES) { next ->
                                installProgress = next
                                state = next.toDisplayText()
                                if (next !is RootfsInstallState.Downloading && next !is RootfsInstallState.Extracting) AppEventLog.append(context, "debian-install", state)
                                if (next is RootfsInstallState.Installed) rootfsValid = true
                                if (next !is RootfsInstallState.Downloading &&
                                    next !is RootfsInstallState.Extracting
                                ) {
                                    preferences.edit().putString("last_state", state).apply()
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            installProgress = RootfsInstallState.Failed(failure.message ?: "Installation failed.")
                            state = failure.message ?: "Installation failed."
                            AppEventLog.append(context, "debian-error", state)
                            preferences.edit().putString("last_state", state).apply()
                        } finally {
                            busy = false
                            installJob = null
                        }
                    }
                }) { if (busy) CircularProgressIndicator() else Text("Install Debian") }
            } else {
                Button(
                    enabled = !busy && !rootfs.exists(),
                    onClick = { archivePicker.launch(arrayOf("*/*")) }
                ) { Text("Select verified Debian archive") }
            }
            OutlinedButton(enabled = busy, onClick = { installJob?.cancel() }) { Text("Cancel") }
        }
        if (artifact == null && !rootfs.exists()) {
            Text(
                "Download the debian-bookworm-arm64-rootfs artifact from the project Actions workflow, " +
                    "extract its ZIP, then select debian-bookworm-arm64-rootfs.tar.gz here. " +
                    "The app verifies the pinned SHA-256 before installing.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(ROOTFS_WORKFLOW_URL)
                    )
                    context.startActivity(intent)
                }
            ) { Text("Open Debian build workflow") }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Original FreeHand provisioning", style = MaterialTheme.typography.titleMedium)
                Text(provisioningState.message, style = MaterialTheme.typography.bodyMedium)
                when {
                    provisioningState.phase == FreeHandProvisioningPhase.RUNNING -> {
                        Text(
                            "Downloading and installing the pinned Microsoft FreeHand CLI automatically…",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = {
                                context.startService(
                                    Intent(context, FreeHandProvisioningService::class.java)
                                        .setAction(FreeHandProvisioningService.ACTION_CANCEL)
                                )
                            }
                        ) { Text("Cancel FreeHand setup") }
                    }
                    provisioningState.phase == FreeHandProvisioningPhase.SUCCEEDED -> {
                        Text(
                            "Original FreeHand is installed and verified. Open the FreeHand tab to launch it.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    rootfsValid && !prootAvailable -> {
                        Text(
                            "Verified ARM64 PRoot runtime is not available yet.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    rootfsValid -> {
                        Text(
                            if (provisioningState.phase == FreeHandProvisioningPhase.FAILED)
                                "Automatic installation failed. Review the output and retry."
                            else
                                "Debian is ready. FreeHand will install automatically.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (provisioningState.phase == FreeHandProvisioningPhase.FAILED ||
                            provisioningState.phase == FreeHandProvisioningPhase.CANCELLED
                        ) {
                            Button(
                                onClick = {
                                    context.startForegroundService(
                                        Intent(context, FreeHandProvisioningService::class.java)
                                            .setAction(FreeHandProvisioningService.ACTION_START)
                                    )
                                }
                            ) { Text("Retry FreeHand installation") }
                        }
                    }
                    else -> Text(
                        "FreeHand installation will start automatically after Debian is installed.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (provisioningState.logs.isNotEmpty()) {
                    Text("Recent provisioning output", style = MaterialTheme.typography.labelLarge)
                    provisioningState.logs.takeLast(8).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Text("The installer verifies SHA-256 before extraction, stages the root filesystem before activation, and rejects unsafe archive paths and special files. Cancellation is checked during extraction.", style = MaterialTheme.typography.bodySmall)
        Text("PRoot is rootless userspace compatibility, not a kernel security sandbox. Do not treat it as isolation from Android app permissions.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InstallerStep(number: String, title: String, description: String, complete: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (complete) "✓" else number, color = if (complete) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun rootfsProgressFraction(state: RootfsInstallState): Float? = when (state) {
    is RootfsInstallState.Downloading -> state.totalBytes?.takeIf { it > 0L }?.let { (state.receivedBytes.toDouble() / it).toFloat().coerceIn(0f, 1f) }
    is RootfsInstallState.Extracting -> when {
        state.maximumEntries > 0 -> (state.entriesProcessed.toFloat() / state.maximumEntries).coerceIn(0f, 1f)
        state.maximumExpandedBytes > 0L -> (state.expandedBytes.toDouble() / state.maximumExpandedBytes).toFloat().coerceIn(0f, 1f)
        else -> null
    }
    is RootfsInstallState.Installed -> 1f
    else -> null
}
private fun RootfsInstallState.toDisplayText(): String = when (this) {
    is RootfsInstallState.Preparing -> "Checking storage: ${formatBytes(availableBytes)} available; ${formatBytes(requiredBytes)} required."
    is RootfsInstallState.Downloading -> if (totalBytes != null) "Downloading: ${formatBytes(receivedBytes)} / ${formatBytes(totalBytes)}." else "Downloading: ${formatBytes(receivedBytes)} received."
    is RootfsInstallState.ArchiveVerified -> "Archive checksum verified (${formatBytes(archiveBytes)})."
    is RootfsInstallState.Extracting -> "Extracting: ${entriesProcessed} entries processed; ${formatBytes(expandedBytes)} expanded."
    is RootfsInstallState.Installed -> "Debian rootfs installed successfully."
    RootfsInstallState.Cancelled -> "Installation cancelled; incomplete staging data was removed."
    is RootfsInstallState.Failed -> "Installation failed: ${reason}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GiB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MiB".format(bytes / (1024.0 * 1024.0))
    else -> "${bytes} bytes"
}

private const val MINIMUM_FREE_BYTES = 1024L * 1024L * 1024L

private fun isValidDebianRootfs(rootfs: File): Boolean =
    rootfs.isDirectory &&
        File(rootfs, "etc/debian_version").isFile &&
        File(rootfs, "usr/bin/bash").isFile &&
        File(rootfs, "usr/bin/apt-get").isFile &&
        File(rootfs, "usr/bin/dpkg").isFile


private const val ROOTFS_WORKFLOW_URL =
    "https://github.com/abdulraheemnohri/FreeHand-droid/actions/workflows/build-debian-rootfs.yml"


private fun isFreeHandInstalled(rootfs: File): Boolean =
    FreeHandInstallVerifier.isInstalled(rootfs, FreeHandProvisioningService.EXPECTED_FREEHAND_COMMIT)
