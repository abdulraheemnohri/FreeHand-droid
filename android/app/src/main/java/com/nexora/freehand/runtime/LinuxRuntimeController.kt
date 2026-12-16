package com.nexora.freehand.runtime

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reports verified runtime state only. It deliberately does not emulate Linux.
 * The PRoot launcher and Debian installer are separate, independently verifiable components.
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
                "A verified PRoot launcher is not bundled yet; refusing to report a false Linux start."
            )
        }
    }

    private fun inspect(): LinuxRuntimeInfo {
        val rootfs = File(appContext.filesDir, "linux/debian-arm64")
        val marker = File(rootfs, "etc/debian_version")
        return if (marker.isFile) {
            LinuxRuntimeInfo(
                status = RuntimeStatus.STOPPED,
                rootfsPath = rootfs.absolutePath,
                detail = "Debian root filesystem detected. Runtime launcher verification is pending."
            )
        } else {
            LinuxRuntimeInfo()
        }
    }
}
