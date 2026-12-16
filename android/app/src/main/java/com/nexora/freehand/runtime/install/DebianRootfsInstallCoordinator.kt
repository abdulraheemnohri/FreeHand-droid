package com.nexora.freehand.runtime.install

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Coordinates a checksum-pinned rootfs download and staged extraction.
 *
 * The caller must provide a stable artifact descriptor; temporary Actions artifact
 * URLs must never be embedded in the app. Keep the destination in app-private storage.
 */
class DebianRootfsInstallCoordinator(
    private val downloader: VerifiedArtifactDownloader = VerifiedArtifactDownloader(),
    private val extractor: SafeTarGzExtractor = SafeTarGzExtractor()
) {
    /**
     * Installs an archive imported from the Android document picker.
     * The extractor independently verifies the pinned hash before publishing the rootfs.
     */
    suspend fun installLocalArchive(
        archiveFile: File,
        expectedSha256: String,
        rootfsDirectory: File,
        minimumFreeBytes: Long,
        onState: (RootfsInstallState) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        require(minimumFreeBytes > 0L) { "Minimum free-space requirement must be positive" }
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) {
            "A pinned rootfs SHA-256 is required"
        }
        require(archiveFile.isFile) { "Selected Debian archive is missing" }
        val parent = requireNotNull(rootfsDirectory.absoluteFile.parentFile) {
            "Rootfs destination must have a parent directory"
        }
        check(parent.isDirectory || parent.mkdirs()) { "Cannot create rootfs parent directory" }
        check(!rootfsDirectory.exists()) { "A rootfs installation already exists" }
        val context = currentCoroutineContext()
        var published = false
        try {
            context.ensureActive()
            val availableBytes = parent.usableSpace
            onState(RootfsInstallState.Preparing(availableBytes, minimumFreeBytes))
            check(availableBytes >= minimumFreeBytes) {
                "Insufficient free storage: need at least $minimumFreeBytes bytes"
            }
            onState(RootfsInstallState.Extracting())
            val installed = extractor.extract(
                archive = archiveFile,
                destination = rootfsDirectory,
                expectedSha256 = expectedSha256,
                checkActive = { context.ensureActive() },
                onProgress = { progress ->
                    onState(
                        RootfsInstallState.Extracting(
                            progress.entriesProcessed,
                            progress.maximumEntries,
                            progress.expandedBytes,
                            progress.maximumExpandedBytes
                        )
                    )
                }
            )
            published = true
            onState(RootfsInstallState.Installed(installed))
            archiveFile.delete()
            installed
        } catch (cancelled: CancellationException) {
            if (!published) {
                archiveFile.delete()
                onState(RootfsInstallState.Cancelled)
            }
            throw cancelled
        } catch (failure: Throwable) {
            if (!published) {
                archiveFile.delete()
                onState(RootfsInstallState.Failed(failure.message ?: "Rootfs installation failed"))
            }
            throw failure
        }
    }

    suspend fun install(
        artifact: VerifiedArtifact,
        archiveFile: File,
        rootfsDirectory: File,
        minimumFreeBytes: Long,
        onState: (RootfsInstallState) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        require(minimumFreeBytes > 0L) { "Minimum free-space requirement must be positive" }
        val parent = requireNotNull(rootfsDirectory.absoluteFile.parentFile) {
            "Rootfs destination must have a parent directory"
        }
        check(parent.isDirectory || parent.mkdirs()) { "Cannot create rootfs parent directory" }
        check(!rootfsDirectory.exists()) { "A rootfs installation already exists" }

        val context = currentCoroutineContext()
        var published = false
        try {
            context.ensureActive()
            val availableBytes = parent.usableSpace
            onState(RootfsInstallState.Preparing(availableBytes, minimumFreeBytes))
            check(availableBytes >= minimumFreeBytes) {
                "Insufficient free storage: need at least $minimumFreeBytes bytes"
            }
            val downloaded = downloader.download(artifact, archiveFile) { progress ->
                when (progress) {
                    is DownloadProgress.Started ->
                        onState(RootfsInstallState.Downloading(0L, progress.totalBytes))
                    is DownloadProgress.BytesReceived ->
                        onState(RootfsInstallState.Downloading(progress.received, progress.totalBytes))
                    is DownloadProgress.Verified ->
                        onState(RootfsInstallState.ArchiveVerified(progress.file.length()))
                }
            }
            context.ensureActive()
            onState(RootfsInstallState.Extracting())
            val installed = extractor.extract(
                archive = downloaded,
                destination = rootfsDirectory,
                expectedSha256 = artifact.sha256,
                checkActive = { context.ensureActive() },
                onProgress = { progress ->
                    onState(
                        RootfsInstallState.Extracting(
                            progress.entriesProcessed,
                            progress.maximumEntries,
                            progress.expandedBytes,
                            progress.maximumExpandedBytes
                        )
                    )
                }
            )
            published = true
            onState(RootfsInstallState.Installed(installed))
            downloaded.delete()
            installed
        } catch (cancelled: CancellationException) {
            if (!published) {
                archiveFile.delete()
                onState(RootfsInstallState.Cancelled)
            }
            throw cancelled
        } catch (failure: Throwable) {
            if (!published) {
                archiveFile.delete()
                onState(RootfsInstallState.Failed(failure.message ?: "Rootfs installation failed"))
            }
            throw failure
        }
    }
}

sealed interface RootfsInstallState {
    data class Preparing(val availableBytes: Long, val requiredBytes: Long) : RootfsInstallState
    data class Downloading(val receivedBytes: Long, val totalBytes: Long?) : RootfsInstallState
    data class ArchiveVerified(val archiveBytes: Long) : RootfsInstallState
    data class Extracting(
        val entriesProcessed: Int = 0,
        val maximumEntries: Int = 0,
        val expandedBytes: Long = 0L,
        val maximumExpandedBytes: Long = 0L
    ) : RootfsInstallState
    data class Installed(val rootfsDirectory: File) : RootfsInstallState
    data object Cancelled : RootfsInstallState
    data class Failed(val reason: String) : RootfsInstallState
}
