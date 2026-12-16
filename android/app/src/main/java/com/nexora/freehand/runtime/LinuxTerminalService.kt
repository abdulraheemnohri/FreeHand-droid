package com.nexora.freehand.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.nexora.freehand.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Process-local live status exposed to the dashboard without binding a second service client. */
object LinuxTerminalRuntime {
    private val mutableRunning = MutableStateFlow(false)
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    internal fun publish(active: Boolean) {
        mutableRunning.value = active
    }
}

/** Owns the interactive PTY independently of the Compose screen lifecycle. */
class LinuxTerminalService : Service() {
    inner class LocalBinder : Binder() {
        fun getService(): LinuxTerminalService = this@LinuxTerminalService
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var session: PtyTerminalSession? = null
    private val mutableOutput = MutableStateFlow("Debian ARM64 terminal is stopped.\n")
    val output: StateFlow<String> = mutableOutput.asStateFlow()
    private val mutableRunning = MutableStateFlow(false)
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_START -> {
                promoteToForeground("Starting Debian terminal…")
                startSession()
            }
            ACTION_STOP -> stopSession()
        }
        return START_NOT_STICKY
    }

    fun startSession() {
        if (session != null) return
        mutableError.value = null
        try {
            val started = PtyTerminalSession.start(this)
            session = started
            mutableOutput.value = ""
            mutableRunning.value = true
            LinuxTerminalRuntime.publish(true)
            scope.launch {
                started.output.collect { mutableOutput.value = it }
            }
            scope.launch {
                started.running.collect { active ->
                    mutableRunning.value = active
                    LinuxTerminalRuntime.publish(active)
                    if (!active && session === started) {
                        updateNotification("Debian terminal session ended.")
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
            updateNotification("Debian terminal is running.")
        } catch (failure: Exception) {
            mutableError.value = failure.message ?: "Terminal could not start."
            mutableRunning.value = false
            LinuxTerminalRuntime.publish(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    fun send(text: String) {
        val active = session ?: return
        scope.launch {
            runCatching { active.send(text) }
                .onFailure { mutableError.value = it.message ?: "Terminal input failed." }
        }
    }

    fun interrupt() {
        session?.interrupt()
    }

    fun resize(columns: Int, rows: Int) {
        session?.resize(columns, rows)
    }

    fun stopSession() {
        session?.close()
        session = null
        mutableRunning.value = false
        LinuxTerminalRuntime.publish(false)
        mutableOutput.value += "\n[terminal stopped]\n"
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        session?.close()
        session = null
        LinuxTerminalRuntime.publish(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun promoteToForeground(message: String) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(message), type)
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun notification(message: String): Notification {
        val stop = PendingIntent.getService(
            this, STOP_REQUEST,
            Intent(this, LinuxTerminalService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this, OPEN_REQUEST, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("FreeHand Droid · Linux Terminal")
            .setContentText(message.take(120))
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Linux terminal", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.nexora.freehand.action.TERMINAL_START"
        const val ACTION_STOP = "com.nexora.freehand.action.TERMINAL_STOP"
        private const val CHANNEL_ID = "freehand-linux-terminal"
        private const val NOTIFICATION_ID = 2411
        private const val STOP_REQUEST = 2412
        private const val OPEN_REQUEST = 2413
    }
}
