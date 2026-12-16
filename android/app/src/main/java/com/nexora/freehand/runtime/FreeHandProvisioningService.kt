package com.nexora.freehand.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the long-running Debian + FreeHand bootstrap attached to a foreground service.
 * The service does not request root access; all commands execute through rootless PRoot.
 */
class FreeHandProvisioningService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelRequested = AtomicBoolean(false)

    @Volatile
    private var activeProcess: Process? = null
    private var provisioningJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelRequested.set(true)
                FreeHandProvisioningState.updateMessage("Stopping FreeHand installation…")
                updateNotification("Stopping FreeHand installation…")
                activeProcess?.let { process ->
                    serviceScope.launch { terminate(process) }
                }
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (provisioningJob?.isActive == true) return START_NOT_STICKY
                cancelRequested.set(false)
                FreeHandProvisioningState.start()
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification("Preparing Debian runtime…", ongoing = true),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
                provisioningJob = serviceScope.launch { runProvisioning() }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        cancelRequested.set(true)
        activeProcess?.let { process ->
            process.destroy()
            Thread({
                if (!process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                    process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)
                }
            }, "freehand-provisioning-cleanup").apply {
                isDaemon = true
                start()
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runProvisioning() {
        var finalPhase = FreeHandProvisioningPhase.FAILED
        var finalMessage = "FreeHand installation failed."
        var exitCode: Int? = null
        try {
            val rootfs = File(filesDir, "linux/debian-arm64")
            val paths = ProotRuntimePaths.from(this)
            check(paths.isAvailable) { "Verified ARM64 PRoot executable or loader is missing." }
            check(isValidRootfs(rootfs)) { "A validated Debian Bookworm rootfs is required." }
            check(!cancelRequested.get()) { "Provisioning cancelled." }

            FreeHandProvisioningState.updateMessage("Preparing the pinned FreeHand bootstrap script…")
            updateNotification("Preparing FreeHand bootstrap…")
            check(AndroidNetworkConfigWriter(this).configure(rootfs, requireDns = true)) {
                "No active DNS configuration is available for downloading FreeHand dependencies."
            }
            val bootstrap = FreeHandBootstrapAssetInstaller().install(assets, rootfs)
            check(!cancelRequested.get()) { "Provisioning cancelled." }

            val plan = FreeHandProvisioningPlanBuilder.build(
                prootBinary = paths.executable,
                prootLoader = paths.loader,
                rootfs = rootfs,
                bootstrapScript = bootstrap
            )
            val processBuilder = ProcessBuilder(plan.argv)
                .directory(filesDir)
            processBuilder.environment().putAll(plan.environment)
            processBuilder.environment().remove("LD_PRELOAD")

            FreeHandProvisioningState.updateMessage("Installing Debian packages, Python and upstream FreeHand…")
            updateNotification("Installing FreeHand inside Debian…")
            val process = processBuilder.start()
            activeProcess = process

            val stdoutJob = serviceScope.launch(Dispatchers.IO) {
                consume(process.inputStream, "OUT")
            }
            val stderrJob = serviceScope.launch(Dispatchers.IO) {
                consume(process.errorStream, "ERR")
            }
            exitCode = withContext(Dispatchers.IO) { process.waitFor() }
            joinAll(stdoutJob, stderrJob)
            activeProcess = null

            if (cancelRequested.get()) {
                finalPhase = FreeHandProvisioningPhase.CANCELLED
                finalMessage = "FreeHand installation cancelled."
            } else if (exitCode == 0 && isFreeHandInstalled(rootfs)) {
                finalPhase = FreeHandProvisioningPhase.SUCCEEDED
                finalMessage = "Original FreeHand installed and CLI smoke test passed."
            } else {
                finalPhase = FreeHandProvisioningPhase.FAILED
                finalMessage = "FreeHand bootstrap exited with code $exitCode or did not create a valid install manifest."
            }
        } catch (cancelled: CancellationException) {
            finalPhase = FreeHandProvisioningPhase.CANCELLED
            finalMessage = "FreeHand installation cancelled."
        } catch (failure: Exception) {
            finalPhase = if (cancelRequested.get()) {
                FreeHandProvisioningPhase.CANCELLED
            } else {
                FreeHandProvisioningPhase.FAILED
            }
            finalMessage = failure.message ?: "FreeHand installation failed."
        } finally {
            activeProcess?.let(::terminate)
            activeProcess = null
            FreeHandProvisioningState.finish(finalPhase, finalMessage, exitCode)
            updateNotification(finalMessage)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun consume(stream: InputStream, label: String) {
        stream.bufferedReader().useLines { lines ->
            lines.forEach { FreeHandProvisioningState.appendLog(label, it) }
        }
    }

    private fun isValidRootfs(rootfs: File): Boolean =
        rootfs.isDirectory &&
            File(rootfs, "etc/debian_version").isFile &&
            File(rootfs, "usr/bin/bash").isFile &&
            File(rootfs, "usr/bin/apt-get").isFile &&
            File(rootfs, "usr/bin/dpkg").isFile

    private fun isFreeHandInstalled(rootfs: File): Boolean =
        FreeHandInstallVerifier.isInstalled(rootfs, EXPECTED_FREEHAND_COMMIT)

    private fun terminate(process: Process) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "FreeHand installation",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Progress for installing the original FreeHand CLI inside Debian."
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(message: String, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("FreeHand Droid")
            .setContentText(message.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.take(300)))
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message, ongoing = true))
    }

    companion object {
        const val ACTION_START = "com.nexora.freehand.action.PROVISION_START"
        const val ACTION_CANCEL = "com.nexora.freehand.action.PROVISION_CANCEL"
        const val EXPECTED_FREEHAND_COMMIT = "09a136c062cfeeb550eeffc3d58883e01315a882"
        private const val CHANNEL_ID = "freehand-provisioning"
        private const val NOTIFICATION_ID = 2407
    }
}
