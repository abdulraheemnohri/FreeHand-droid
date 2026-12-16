package com.nexora.freehand.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nexora.freehand.MainActivity
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FreeHandServerState {
    data object Stopped : FreeHandServerState
    data object Starting : FreeHandServerState
    data object Stopping : FreeHandServerState
    data class Running(val url: String) : FreeHandServerState
    data class Busy(val url: String, val message: String) : FreeHandServerState
    data class Failed(val message: String, val url: String? = null) : FreeHandServerState
}

/** Process-local observable state. The bearer token is never placed in a notification or intent. */
object FreeHandServerRuntime {
    private val mutableState = MutableStateFlow<FreeHandServerState>(FreeHandServerState.Stopped)
    val state: StateFlow<FreeHandServerState> = mutableState.asStateFlow()

    internal fun publish(next: FreeHandServerState) {
        mutableState.value = next
    }

    fun start(context: Context) {
        val intent = Intent(context, FreeHandServerService::class.java).setAction(
            FreeHandServerService.ACTION_START
        )
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.startService(
            Intent(context, FreeHandServerService::class.java).setAction(
                FreeHandServerService.ACTION_STOP
            )
        )
    }
}

/**
 * Owns the PRoot tracer and original FreeHand daemon independently of the Activity lifecycle.
 *
 * specialUse is intentional: this is a user-started local agent/web server, not data transfer.
 * Android 15 limits dataSync foreground services to six hours per 24-hour period.
 */
class FreeHandServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startJob: Job? = null
    private var stopJob: Job? = null

    @Volatile
    private var session: FreeHandServerSession? = null

    private val rootfs: File
        get() = File(filesDir, "linux/debian-arm64")

    private fun launcher(): FreeHandServerLauncher {
        val paths = ProotRuntimePaths.from(this)
        check(paths.isAvailable) { "The packaged ARM64 PRoot runtime is unavailable." }
        return FreeHandServerLauncher(
            supervisor = ProotProcessSupervisor(paths, rootfs) {
                AndroidNetworkConfigWriter(this).configure(rootfs)
            },
            rootfs = rootfs
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_START -> startServer()
            ACTION_STOP -> stopServer()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        session?.process?.let { process ->
            if (process.isAlive) {
                Thread({
                    process.destroy()
                    if (!process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly()
                        process.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                }, "freehand-server-cleanup").apply {
                    isDaemon = true
                    start()
                }
            }
        }
        session = null
        FreeHandServerRuntime.publish(FreeHandServerState.Stopped)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startServer() {
        promoteToForeground("Starting original FreeHand…")
        if (startJob?.isActive == true || session != null) return
        FreeHandServerRuntime.publish(FreeHandServerState.Starting)
        startJob = serviceScope.launch {
            try {
                val started = launcher().start()
                session = started
                FreeHandServerRuntime.publish(FreeHandServerState.Running(started.url))
                updateNotification("Original FreeHand is running on this device.")
            } catch (cancelled: CancellationException) {
                FreeHandServerRuntime.publish(FreeHandServerState.Stopped)
                throw cancelled
            } catch (failure: Exception) {
                val message = failure.message ?: "FreeHand could not be started."
                FreeHandServerRuntime.publish(FreeHandServerState.Failed(message))
                updateNotification(message)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopServer() {
        if (stopJob?.isActive == true) return
        FreeHandServerRuntime.publish(FreeHandServerState.Stopping)
        updateNotification("Stopping original FreeHand…")
        stopJob = serviceScope.launch {
            startJob?.cancelAndJoin()
            val current = session
            if (current == null) {
                FreeHandServerRuntime.publish(FreeHandServerState.Stopped)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }
            try {
                if (!launcher().stop(current)) {
                    val message = "A FreeHand task is active. The server was left running."
                    FreeHandServerRuntime.publish(FreeHandServerState.Busy(current.url, message))
                    updateNotification("A FreeHand task is active; server remains running.")
                    return@launch
                }
                session = null
                FreeHandServerRuntime.publish(FreeHandServerState.Stopped)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } catch (failure: Exception) {
                val message = failure.message ?: "FreeHand could not be stopped."
                FreeHandServerRuntime.publish(FreeHandServerState.Failed(message, current.url))
                updateNotification(message)
            }
        }
    }

    private fun promoteToForeground(message: String) {
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(message), type)
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            Intent(this, FreeHandServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("FreeHand Droid")
            .setContentText(message.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.take(300)))
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "FreeHand server",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows when the original FreeHand local server is running."
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.nexora.freehand.action.SERVER_START"
        const val ACTION_STOP = "com.nexora.freehand.action.SERVER_STOP"
        private const val CHANNEL_ID = "freehand-server"
        private const val NOTIFICATION_ID = 2408
        private const val STOP_REQUEST_CODE = 2409
        private const val OPEN_REQUEST_CODE = 2410
    }
}
