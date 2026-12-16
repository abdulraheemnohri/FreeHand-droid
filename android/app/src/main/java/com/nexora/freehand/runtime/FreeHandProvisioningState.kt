package com.nexora.freehand.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class FreeHandProvisioningPhase {
    IDLE,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

data class FreeHandProvisioningUiState(
    val phase: FreeHandProvisioningPhase = FreeHandProvisioningPhase.IDLE,
    val message: String = "FreeHand is not installed.",
    val logs: List<String> = emptyList(),
    val exitCode: Int? = null
)

object FreeHandProvisioningState {
    private val mutableState = MutableStateFlow(FreeHandProvisioningUiState())
    val state: StateFlow<FreeHandProvisioningUiState> = mutableState.asStateFlow()

    @Synchronized
    fun start() {
        mutableState.value = FreeHandProvisioningUiState(
            phase = FreeHandProvisioningPhase.RUNNING,
            message = "Installing FreeHand inside Debian."
        )
    }

    @Synchronized
    fun appendLog(label: String, rawLine: String) {
        val safeLine = redact(rawLine).take(MAX_LOG_LINE_LENGTH)
        val current = mutableState.value
        mutableState.value = current.copy(
            logs = (current.logs + "$label: $safeLine").takeLast(MAX_LOG_LINES)
        )
    }

    @Synchronized
    fun updateMessage(message: String) {
        mutableState.value = mutableState.value.copy(message = redact(message))
    }

    @Synchronized
    fun finish(
        phase: FreeHandProvisioningPhase,
        message: String,
        exitCode: Int? = null
    ) {
        mutableState.value = mutableState.value.copy(
            phase = phase,
            message = redact(message),
            exitCode = exitCode
        )
    }

    private fun redact(value: String): String =
        value.replace(BEARER_PATTERN, "\$1[REDACTED]")
            .replace(TOKEN_PATTERN, "\$1[REDACTED]")

    private const val MAX_LOG_LINES = 100
    private const val MAX_LOG_LINE_LENGTH = 1_000
    private val BEARER_PATTERN = Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/-]+")
    private val TOKEN_PATTERN = Regex("""(?i)(["']?(?:api[_-]?key|access[_-]?token|refresh[_-]?token|token)["']?\s*[:=]\s*["']?)[^\s,;&"']+""")
}
