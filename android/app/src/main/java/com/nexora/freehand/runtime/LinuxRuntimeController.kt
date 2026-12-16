package com.nexora.freehand.runtime

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reports verified Debian, native PRoot and foreground-server state. */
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
        if (current.status == RuntimeStatus.NOT_INSTALLED) return RuntimeResult.RuntimeMissing
        if (!ProotRuntimePaths.from(appContext).isAvailable) {
            return RuntimeResult.Failed("The packaged ARM64 PRoot executable or loader is missing.")
        }
        return runCatching {
            FreeHandServerRuntime.start(appContext)
            RuntimeResult.Started
        }.getOrElse { failure ->
            RuntimeResult.Failed(failure.message ?: "The FreeHand foreground service could not start.")
        }
    }

    private fun inspect(): LinuxRuntimeInfo {
        val rootfs = File(appContext.filesDir, "linux/debian-arm64")
        val validRootfs = rootfs.isDirectory &&
            File(rootfs, "etc/debian_version").isFile &&
            File(rootfs, "usr/bin/bash").isFile &&
            File(rootfs, "usr/bin/apt-get").isFile &&
            File(rootfs, "usr/bin/dpkg").isFile
        if (!validRootfs) return LinuxRuntimeInfo()

        val paths = ProotRuntimePaths.from(appContext)
        if (!paths.isAvailable) {
            return LinuxRuntimeInfo(
                status = RuntimeStatus.ERROR,
                rootfsPath = rootfs.absolutePath,
                detail = "Debian is installed, but the packaged ARM64 PRoot executable or loader is missing."
            )
        }

        val state = FreeHandServerRuntime.state.value
        val status = when (state) {
            FreeHandServerState.Starting, FreeHandServerState.Stopping -> RuntimeStatus.INSTALLING
            is FreeHandServerState.Running, is FreeHandServerState.Busy -> RuntimeStatus.RUNNING
            is FreeHandServerState.Failed -> RuntimeStatus.ERROR
            FreeHandServerState.Stopped -> RuntimeStatus.STOPPED
        }
        val detail = when (state) {
            FreeHandServerState.Starting -> "Starting the original FreeHand server under PRoot."
            FreeHandServerState.Stopping -> "Stopping the original FreeHand server."
            is FreeHandServerState.Running -> "Debian, PRoot and the original FreeHand server are running."
            is FreeHandServerState.Busy -> state.message
            is FreeHandServerState.Failed -> state.message
            FreeHandServerState.Stopped -> "Debian and PRoot are ready. The FreeHand server is stopped."
        }
        return LinuxRuntimeInfo(
            status = status,
            rootfsPath = rootfs.absolutePath,
            detail = detail
        )
    }
}
