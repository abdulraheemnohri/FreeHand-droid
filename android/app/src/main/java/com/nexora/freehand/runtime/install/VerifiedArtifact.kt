package com.nexora.freehand.runtime.install

import java.io.File
import java.net.URL

data class VerifiedArtifact(
    val id: String,
    val url: URL,
    val sha256: String,
    val allowedHosts: Set<String>,
    val maxBytes: Long
) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,80}"))) { "Invalid artifact id" }
        require(url.protocol.equals("https", ignoreCase = true)) { "Artifacts must use HTTPS" }
        require(url.userInfo == null) { "Artifact URLs must not contain user information" }
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "A pinned SHA-256 is required" }
        require(allowedHosts.isNotEmpty()) { "At least one redirect host must be allowed" }
        require(allowedHosts.all { it.isNotBlank() && !it.contains("/") }) {
            "Invalid allowed host"
        }
        require(maxBytes > 0) { "Maximum artifact size must be positive" }
        require(url.host.lowercase() in allowedHosts.map { it.lowercase() }) {
            "Initial artifact host is not allowlisted"
        }
    }
}

sealed interface DownloadProgress {
    data class Started(val totalBytes: Long?) : DownloadProgress
    data class BytesReceived(val received: Long, val totalBytes: Long?) : DownloadProgress
    data class Verified(val file: File) : DownloadProgress
}
