package com.nexora.freehand.runtime

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns a real Linux PTY attached to an interactive Bash process inside Debian/PRoot.
 * This is a rootless userspace, not a security sandbox; commands inherit app process access.
 */
class PtyTerminalSession private constructor(
    private val handle: PtyProcessHandle
) : AutoCloseable {
    private val closed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableOutput = MutableStateFlow("")
    val output: StateFlow<String> = mutableOutput.asStateFlow()
    private val mutableRunning = MutableStateFlow(true)
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    init {
        NativePty.resize(handle.masterFd, DEFAULT_COLUMNS, DEFAULT_ROWS)
        scope.launch {
            val buffer = ByteArray(4096)
            try {
                while (!closed.get()) {
                    val count = NativePty.read(handle.masterFd, buffer)
                    if (count <= 0) break
                    val chunk = String(buffer, 0, count, StandardCharsets.UTF_8)
                    val current = mutableOutput.value
                    mutableOutput.value = (current + chunk).takeLast(MAX_OUTPUT_CHARS)
                }
            } catch (_: Exception) {
                // Closing the PTY is the normal way to end the blocking reader.
            } finally {
                mutableRunning.value = false
                mutableOutput.value = mutableOutput.value.takeLast(MAX_OUTPUT_CHARS)
            }
        }
    }

    suspend fun send(text: String) = withContext(Dispatchers.IO) {
        check(!closed.get()) { "Terminal session is closed." }
        require(text.length <= MAX_INPUT_CHARS) { "Terminal input is too large." }
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        var offset = 0
        while (offset < bytes.size) {
            val written = NativePty.write(handle.masterFd, bytes.copyOfRange(offset, bytes.size))
            check(written > 0) { "Terminal input could not be written." }
            offset += written
        }
    }

    fun resize(columns: Int, rows: Int): Boolean =
        !closed.get() && NativePty.resize(handle.masterFd, columns, rows)

    fun interrupt() {
        if (!closed.get()) runCatching { NativePty.write(handle.masterFd, byteArrayOf(3)) }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        mutableRunning.value = false
        Thread({
            try {
                NativePty.terminate(handle.pid)
            } finally {
                NativePty.closeFd(handle.masterFd)
                scope.cancel()
            }
        }, "freehand-pty-cleanup").apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private const val DEFAULT_COLUMNS = 100
        private const val DEFAULT_ROWS = 30
        private const val MAX_OUTPUT_CHARS = 48_000
        private const val MAX_INPUT_CHARS = 8_192

        fun start(context: android.content.Context): PtyTerminalSession {
            val rootfs = File(context.filesDir, "linux/debian-arm64")
            check(rootfs.isDirectory && File(rootfs, "etc/debian_version").isFile) {
                "Install a verified Debian root filesystem before opening Terminal."
            }
            val paths = ProotRuntimePaths.from(context)
            check(paths.isAvailable) { "The packaged ARM64 PRoot executable or loader is missing." }
            AndroidNetworkConfigWriter(context).configure(rootfs)
            val command = ProotCommandBuilder.build(
                prootBinary = paths.executable,
                rootfs = rootfs,
                command = listOf("/bin/bash", "--login", "-i"),
                workingDirectory = "/root"
            )
            return PtyTerminalSession(startPtyProcess(command, paths.loader.absolutePath))
        }
    }
}
