package com.nexora.freehand.runtime

enum class RuntimeStatus {
    NOT_INSTALLED,
    INSTALLING,
    STOPPED,
    RUNNING,
    ERROR
}

data class LinuxRuntimeInfo(
    val distribution: String = "Debian ARM64",
    val executionMode: String = "PRoot (rootless)",
    val status: RuntimeStatus = RuntimeStatus.NOT_INSTALLED,
    val rootfsPath: String? = null,
    val detail: String = "Debian root filesystem has not been installed."
)

sealed interface RuntimeResult {
    data object RuntimeMissing : RuntimeResult
    data object Started : RuntimeResult
    data class Failed(val reason: String) : RuntimeResult
}
