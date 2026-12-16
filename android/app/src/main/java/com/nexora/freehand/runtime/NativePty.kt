package com.nexora.freehand.runtime

import java.io.IOException

/**
 * Small Android-native PTY bridge. It launches the verified PRoot argv directly in a new
 * session and exposes the PTY master for terminal input, output and window resizing.
 */
internal object NativePty {
    init {
        System.loadLibrary("freehandpty")
    }

    @JvmStatic external fun start(command: Array<String>, loaderPath: String): LongArray
    @JvmStatic external fun read(masterFd: Int, target: ByteArray): Int
    @JvmStatic external fun write(masterFd: Int, source: ByteArray): Int
    @JvmStatic external fun resize(masterFd: Int, columns: Int, rows: Int): Boolean
    @JvmStatic external fun waitFor(pid: Int, timeoutMillis: Long): Int
    @JvmStatic external fun terminate(pid: Int)
    @JvmStatic external fun closeFd(fd: Int)
}

internal data class PtyProcessHandle(val masterFd: Int, val pid: Int) {
    init {
        require(masterFd >= 0 && pid > 0) { "Native PTY returned an invalid process handle." }
    }
}

internal fun startPtyProcess(command: List<String>, loaderPath: String): PtyProcessHandle {
    val result = NativePty.start(command.toTypedArray(), loaderPath)
    if (result.size != 2L) throw IOException("Native PTY returned an invalid process handle.")
    return PtyProcessHandle(result[0].toInt(), result[1].toInt())
}
