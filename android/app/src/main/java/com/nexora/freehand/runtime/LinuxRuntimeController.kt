package com.nexora.freehand.runtime

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reports verified runtime state only. It deliberately does not emulate Linux.
 * PRoot and its loader are expected in Android's extracted native-library directory.
 */
class LinuxRuntimeController(context: Context) {
    private val appContext = context.applicationContext
    private val _info = MutableStateFlow(inspect())
    val info: StateFlow<LinuxRuntimeInfo> = _info.asStateFlow()

    fun refresh() {
        _info.value = inspect()
    }

    suspend fun start(): RuntimeResult {
        val current = inspect()
        _info.value = current
        return if (current.status == RuntimeStatus.NOT_INSTALLED) {
            RuntimeResult.RuntimeMissing
        } else {
            RuntimeResult.Failed(
                "The Linux process supervisor and PTY bridge are not connected yet."
            )
        }
    }

    private fun inspect(): LinuxRuntimeInfo {
        val rootfs = File(appContext.filesDir, "linux/debian-arm64")
        val marker = File(rootfs, "etc/debian_version")
        if (!marker.isFile) return LinuxRuntimeInfo()

        val paths = ProotRuntimePaths.from(appContext)
        return LinuxRuntimeInfo(
            status = RuntimeStatus.STOPPED,
            rootfsPath = rootfs.absolutePath,
            detail = if (paths.isAvailable) {
                "Debian and the packaged PRoot executable/loader are present. Process startup is not enabled yet."
            } else {
                "Debian root filesystem detected. This APK does not contain the ARM64 PRoot runtime."
            }
        )
    }
}
