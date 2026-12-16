package com.nexora.freehand.runtime.install

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class VerifiedArtifactDownloader {
    suspend fun download(
        artifact: VerifiedArtifact,
        destination: File,
        onProgress: (DownloadProgress) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        destination.parentFile?.let { parent ->
            check(parent.isDirectory || parent.mkdirs()) { "Cannot create download directory" }
        }

        val temporary = File(destination.parentFile, destination.name + ".part")
        if (temporary.exists()) temporary.delete()
        var connection: HttpURLConnection? = null
        val coroutineContext = currentCoroutineContext()
        var lastProgressBytes = 0L

        try {
            connection = openVerifiedRedirectChain(artifact)
            val status = connection.responseCode
            check(status in 200..299) { "Artifact server returned HTTP $status" }

            val declaredSize = connection.contentLengthLong.takeIf { it >= 0L }
            if (declaredSize != null) {
                require(declaredSize <= artifact.maxBytes) { "Artifact exceeds configured size limit" }
            }
            onProgress(DownloadProgress.Started(declaredSize))

            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= artifact.maxBytes) {
                            "Artifact exceeds configured size limit"
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        if (received - lastProgressBytes >= PROGRESS_INTERVAL_BYTES) {
                            lastProgressBytes = received
                            onProgress(DownloadProgress.BytesReceived(received, declaredSize))
                        }
                    }
                    output.fd.sync()
                }
            }

            val expected = hexToBytes(artifact.sha256)
            check(MessageDigest.isEqual(digest.digest(), expected)) {
                "SHA-256 mismatch for artifact ${artifact.id}"
            }

            coroutineContext.ensureActive()
            moveAtomically(temporary, destination)
            onProgress(DownloadProgress.BytesReceived(received, declaredSize))
            onProgress(DownloadProgress.Verified(destination))
            destination
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    private fun openVerifiedRedirectChain(artifact: VerifiedArtifact): HttpURLConnection {
        var current = artifact.url
        val allowed = artifact.allowedHosts.map { it.lowercase(Locale.ROOT) }.toSet()

        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            require(current.protocol.equals("https", ignoreCase = true)) {
                "Redirect attempted to leave HTTPS"
            }
            require(current.userInfo == null && current.host.lowercase(Locale.ROOT) in allowed) {
                "Artifact redirect host is not allowlisted"
            }

            val next = (current.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept-Encoding", "identity")
            }

            val status = next.responseCode
            if (status in REDIRECT_CODES) {
                val location = next.getHeaderField("Location")
                next.disconnect()
                check(redirectCount < MAX_REDIRECTS) { "Too many artifact redirects" }
                require(!location.isNullOrBlank()) { "Redirect response has no Location" }
                current = URL(current, location)
            } else {
                return next
            }
        }
        error("Too many artifact redirects")
    }

    private fun moveAtomically(source: File, destination: File) {
        try {
            java.nio.file.Files.move(
                source.toPath(),
                destination.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(
                source.toPath(),
                destination.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun hexToBytes(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val PROGRESS_INTERVAL_BYTES = 1024L * 1024L
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_REDIRECTS = 5
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
