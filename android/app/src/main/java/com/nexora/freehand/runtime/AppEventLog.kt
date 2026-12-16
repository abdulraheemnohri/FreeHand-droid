package com.nexora.freehand.runtime

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small bounded, app-private diagnostic log. Never records tokens or command arguments. */
object AppEventLog {
    private const val FILE_NAME = "freehand-events.log"
    private const val MAX_BYTES = 512 * 1024L
    private const val KEEP_BYTES = 256 * 1024L

    @Synchronized
    fun append(context: Context, category: String, message: String) {
        if (!context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).getBoolean("detailed_diagnostics", true)) return
        val file = File(context.filesDir, FILE_NAME)
        file.parentFile?.mkdirs()
        if (file.exists() && file.length() > MAX_BYTES) {
            val tail = file.readBytes().takeLast(KEEP_BYTES.toInt()).toByteArray()
            file.writeBytes(tail)
        }
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val safeCategory = category.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(32)
        val safeMessage = message.replace(Regex("[\\r\\n\\t]+"), " ").take(500)
        file.appendText("$timestamp [$safeCategory] $safeMessage\n")
    }

    fun read(context: Context): String =
        File(context.filesDir, FILE_NAME).takeIf { it.isFile }?.readText().orEmpty()

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }
}
