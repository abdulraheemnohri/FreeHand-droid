package com.nexora.freehand.runtime.install

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class LocalRootfsArchiveImporter {
    suspend fun copyAndVerify(
        input: InputStream,
        destination: File,
        expectedSha256: String,
        maxBytes: Long = DebianRootfsArtifact.MAX_ARCHIVE_BYTES,
        onProgress: (Long) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) {
            "A pinned Debian rootfs SHA-256 is required"
        }
        require(maxBytes > 0L) { "Archive size limit must be positive" }
        destination.parentFile?.let { parent ->
            check(parent.isDirectory || parent.mkdirs()) { "Cannot create archive cache directory" }
        }
        val temporary = File(destination.parentFile, destination.name + ".part")
        Files.deleteIfExists(temporary.toPath())
        val context = currentCoroutineContext()
        val digest = MessageDigest.getInstance("SHA-256")
        var copied = 0L
        var lastProgress = 0L
        try {
            FileOutputStream(temporary).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    copied += count
                    require(copied <= maxBytes) { "Debian rootfs archive exceeds size limit" }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    if (copied - lastProgress >= PROGRESS_INTERVAL_BYTES) {
                        lastProgress = copied
                        onProgress(copied)
                    }
                }
                output.fd.sync()
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            check(MessageDigest.isEqual(
                actual.lowercase().toByteArray(),
                expectedSha256.lowercase().toByteArray()
            )) { "Selected Debian rootfs archive SHA-256 does not match the pinned build" }
            context.ensureActive()
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
            onProgress(copied)
            destination
        } catch (failure: Throwable) {
            Files.deleteIfExists(temporary.toPath())
            throw failure
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val PROGRESS_INTERVAL_BYTES = 1024L * 1024L
    }
}
