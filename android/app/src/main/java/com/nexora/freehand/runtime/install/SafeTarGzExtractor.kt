package com.nexora.freehand.runtime.install

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream

/** Safely extracts a checksum-pinned Debian tar.gz into a new app-private directory. */
class SafeTarGzExtractor(
    private val hardLinkCreator: (Path, Path) -> Unit = { link, source -> Files.createLink(link, source); Unit }
) {
    fun extract(
        archive: File,
        destination: File,
        expectedSha256: String,
        maxArchiveBytes: Long = DEFAULT_MAX_ARCHIVE_BYTES,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxExpandedBytes: Long = DEFAULT_MAX_EXPANDED_BYTES,
        checkActive: () -> Unit = {},
        onProgress: (ExtractionProgress) -> Unit = {}
    ): File {
        require(archive.isFile) { "Rootfs archive does not exist" }
        require(archive.length() in 1..maxArchiveBytes) { "Rootfs archive exceeds size limit" }
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "A pinned SHA-256 is required" }
        require(maxEntries > 0 && maxExpandedBytes > 0) { "Extraction limits must be positive" }
        val actualHash = sha256(archive, checkActive)
        require(MessageDigest.isEqual(
            actualHash.lowercase().toByteArray(),
            expectedSha256.lowercase().toByteArray()
        )) { "Rootfs SHA-256 verification failed" }

        val target = destination.absoluteFile.toPath().normalize()
        val parent = target.parent ?: throw IllegalArgumentException("Destination needs a parent directory")
        Files.createDirectories(parent)
        require(!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) { "Destination already exists" }
        val staging = parent.resolve(".${target.fileName}.staging-${UUID.randomUUID()}")
        Files.createDirectory(staging)
        try {
            extractInto(archive, staging, maxEntries, maxExpandedBytes, checkActive, onProgress)
            checkActive()
            validateDebianRoot(staging)
            try {
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(staging, target)
            }
            return target.toFile()
        } catch (failure: Throwable) {
            deleteTree(staging)
            throw failure
        }
    }

    private fun extractInto(
        archive: File,
        root: Path,
        maxEntries: Int,
        maxExpandedBytes: Long,
        checkActive: () -> Unit,
        onProgress: (ExtractionProgress) -> Unit
    ) {
        val explicit = HashSet<String>()
        val hardLinks = ArrayList<Pair<Path, String>>()
        val symbolicLinks = ArrayList<Pair<Path, String>>()
        val directoryModes = ArrayList<Pair<Path, Int>>()
        val fileModes = ArrayList<Pair<Path, Int>>()
        var entryCount = 0
        var expanded = 0L
        var lastProgressBytes = 0L
        var lastProgressEntries = 0

        TarArchiveInputStream(
            GZIPInputStream(BufferedInputStream(FileInputStream(archive)), BUFFER_SIZE)
        ).use { tar ->
            while (true) {
                checkActive()
                val entry = tar.nextTarEntry ?: break
                entryCount++
                if (entryCount == 1 || entryCount - lastProgressEntries >= PROGRESS_INTERVAL_ENTRIES) {
                    lastProgressEntries = entryCount
                    onProgress(ExtractionProgress(entryCount, maxEntries, expanded, maxExpandedBytes))
                }
                require(entryCount <= maxEntries) { "Rootfs contains too many entries" }
                val relative = normalizeEntryName(entry.name)
                if (relative.isEmpty()) {
                    require(entry.isDirectory) { "Rootfs root entry must be a directory" }
                    continue
                }
                require(explicit.add(relative)) { "Rootfs contains duplicate path: $relative" }
                require(entry.size >= 0) { "Negative tar entry size" }
                val output = root.resolve(relative).normalize()
                require(output.startsWith(root)) { "Tar entry escapes rootfs" }

                // Inspect the TAR type flag directly. Commons Compress' convenience
                // predicates can classify non-regular POSIX entries too broadly.
                when (entry.linkFlag) {
                    TarConstants.LF_DIR -> {
                        ensureDirectoryTree(root, output)
                        directoryModes += output to entry.mode
                    }
                    TarConstants.LF_NORMAL, TarConstants.LF_OLDNORM -> {
                        require(entry.size <= maxExpandedBytes) { "Rootfs file exceeds size limit" }
                        ensureDirectoryTree(root, output.parent)
                        require(!Files.exists(output, LinkOption.NOFOLLOW_LINKS)) {
                            "Rootfs path already exists: $relative"
                        }
                        var copied = 0L
                        Files.newOutputStream(output).use { out ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (true) {
                                checkActive()
                                val count = tar.read(buffer)
                                if (count < 0) break
                                copied += count
                                expanded += count
                                require(copied <= entry.size && expanded <= maxExpandedBytes) {
                                    "Rootfs expanded size limit exceeded"
                                }
                                out.write(buffer, 0, count)
                                if (expanded - lastProgressBytes >= PROGRESS_INTERVAL_BYTES) {
                                    lastProgressBytes = expanded
                                    onProgress(ExtractionProgress(entryCount, maxEntries, expanded, maxExpandedBytes))
                                }
                            }
                        }
                        require(copied == entry.size) { "Truncated tar entry: $relative" }
                        fileModes += output to entry.mode
                    }
                    TarConstants.LF_LINK -> {
                        require(entry.size == 0L) { "Hardlink entry has unexpected data" }
                        validateHardLinkTarget(root, entry.linkName)
                        hardLinks += output to entry.linkName
                    }
                    TarConstants.LF_SYMLINK -> {
                        require(entry.size == 0L) { "Symlink entry has unexpected data" }
                        validateSymlinkTarget(root, output, entry.linkName)
                        symbolicLinks += output to entry.linkName
                    }
                    else -> throw IllegalArgumentException("Unsupported special rootfs entry: $relative")
                }
            }
        }

        hardLinks.forEach { (link, targetName) ->
            checkActive()
            ensureDirectoryTree(root, link.parent)
            require(!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) { "Duplicate hardlink path" }
            val source = resolveHardLinkTarget(root, targetName)
            require(Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(source)) { "Hardlink target is not a regular file" }
            try {
                hardLinkCreator(link, source)
            } catch (failure: IOException) {
                // Some Android app-private filesystems reject hard links even when both
                // paths are on the same volume. A byte-for-byte regular-file copy is a
                // safe semantic fallback for Debian package files.
                require(!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                    "Hardlink destination already exists: $link"
                }
                val copyBytes = Files.size(source)
                require(expanded <= maxExpandedBytes - copyBytes) {
                    "Rootfs expanded size limit exceeded while materializing hardlink"
                }
                Files.copy(source, link, StandardCopyOption.COPY_ATTRIBUTES)
                val sourceMode = Files.getAttribute(source, "unix:mode", LinkOption.NOFOLLOW_LINKS) as? Int
                if (sourceMode != null) applyMode(link, sourceMode)
                expanded += copyBytes
            } catch (failure: UnsupportedOperationException) {
                require(!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                    "Hardlink destination already exists: $link"
                }
                val copyBytes = Files.size(source)
                require(expanded <= maxExpandedBytes - copyBytes) {
                    "Rootfs expanded size limit exceeded while materializing hardlink"
                }
                Files.copy(source, link, StandardCopyOption.COPY_ATTRIBUTES)
                val sourceMode = Files.getAttribute(source, "unix:mode", LinkOption.NOFOLLOW_LINKS) as? Int
                if (sourceMode != null) applyMode(link, sourceMode)
                expanded += copyBytes
            } catch (failure: SecurityException) {
                require(!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                    "Hardlink destination already exists: $link"
                }
                val copyBytes = Files.size(source)
                require(expanded <= maxExpandedBytes - copyBytes) {
                    "Rootfs expanded size limit exceeded while materializing hardlink"
                }
                Files.copy(source, link, StandardCopyOption.COPY_ATTRIBUTES)
                val sourceMode = Files.getAttribute(source, "unix:mode", LinkOption.NOFOLLOW_LINKS) as? Int
                if (sourceMode != null) applyMode(link, sourceMode)
                expanded += copyBytes
            }
        }
        symbolicLinks.forEach { (link, targetName) ->
            checkActive()
            ensureDirectoryTree(root, link.parent)
            require(!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) { "Duplicate symlink path" }
            Files.createSymbolicLink(link, java.nio.file.Paths.get(targetName))
        }
        fileModes.forEach { (path, mode) -> checkActive(); applyMode(path, mode) }
        directoryModes.sortedByDescending { it.first.nameCount }
            .forEach { (path, mode) -> checkActive(); applyMode(path, mode) }
    }

    private fun normalizeEntryName(raw: String): String {
        require(raw.isNotBlank() && !raw.contains('\u0000')) { "Empty or invalid tar path" }
        require(!raw.startsWith("/") && !raw.startsWith("\\")) { "Absolute tar path rejected" }
        require(!Regex("^[A-Za-z]:").containsMatchIn(raw)) { "Drive-qualified tar path rejected" }
        require(!raw.contains('\\')) { "Backslash in tar path rejected" }
        var value = raw
        while (value.startsWith("./")) value = value.substring(2)
        if (value.isEmpty() || value == ".") return ""
        value = value.removeSuffix("/")
        val parts = value.split('/')
        require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Tar traversal path rejected" }
        require(value.length <= MAX_PATH_LENGTH && parts.size <= MAX_PATH_DEPTH) {
            "Tar path too long or deep"
        }
        return parts.joinToString("/")
    }

    private fun ensureDirectoryTree(root: Path, directory: Path?) {
        if (directory == null) return
        require(directory.startsWith(root)) { "Directory escapes rootfs" }
        var current = root
        for (part in root.relativize(directory)) {
            current = current.resolve(part)
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                require(!Files.isSymbolicLink(current) &&
                    Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                    "A non-directory or symlink blocks rootfs extraction"
                }
            } else {
                Files.createDirectory(current)
            }
        }
    }

    private fun validateSymlinkTarget(root: Path, link: Path, targetName: String) {
        require(targetName.isNotEmpty() && !targetName.contains('\u0000')) { "Empty symlink target" }
        require(!targetName.contains('\\')) { "Invalid symlink target" }
        val target = java.nio.file.Paths.get(targetName)
        val resolved = if (target.isAbsolute) {
            root.resolve(target.toString().trimStart('/')).normalize()
        } else {
            link.parent.resolve(target).normalize()
        }
        require(resolved.startsWith(root)) { "Symlink target escapes rootfs" }
    }

    private fun validateHardLinkTarget(root: Path, name: String) {
        resolveHardLinkTarget(root, name)
    }

    private fun resolveHardLinkTarget(root: Path, name: String): Path {
        require(name.isNotBlank() && !name.contains('\u0000') && !name.contains('\\')) {
            "Invalid hardlink target"
        }
        val relative = name.removePrefix("./").removePrefix("/")
        val parts = relative.split('/')
        require(parts.none { it.isEmpty() || it == "." || it == ".." }) {
            "Hardlink traversal target rejected"
        }
        val target = root.resolve(relative).normalize()
        require(target.startsWith(root)) { "Hardlink target escapes rootfs" }
        return target
    }

    private fun applyMode(path: Path, rawMode: Int) {
        val mode = rawMode and 0xFFF
        if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
            // Windows host-side unit tests cannot represent POSIX ownership or special bits.
            // Android/Linux uses the exact unix:mode path below.
            val file = path.toFile()
            file.setReadable(mode and 0x124 != 0, false)
            file.setWritable(mode and 0x092 != 0, false)
            file.setExecutable(mode and 0x049 != 0, false)
            return
        }
        // unix:mode preserves sticky, setuid and setgid bits in addition to rwx permissions.
        // This matters for Debian paths such as /tmp and setuid utilities.
        Files.setAttribute(path, "unix:mode", mode, LinkOption.NOFOLLOW_LINKS)
    }

    private fun validateDebianRoot(root: Path) {
        require(Files.isRegularFile(root.resolve("etc/debian_version"))) {
            "Extracted rootfs is missing Debian version metadata"
        }
        require(Files.isRegularFile(root.resolve("usr/bin/apt-get"))) { "Rootfs is missing APT" }
        require(Files.isRegularFile(root.resolve("usr/bin/dpkg"))) { "Rootfs is missing dpkg" }
        require(Files.isRegularFile(root.resolve("usr/bin/bash"))) { "Rootfs is missing Bash" }
    }

    private fun sha256(file: File, checkActive: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deleteTree(root: Path) {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
        Files.walk(root).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    private companion object {
        const val BUFFER_SIZE = 32 * 1024
        const val PROGRESS_INTERVAL_BYTES = 4L * 1024 * 1024
        const val PROGRESS_INTERVAL_ENTRIES = 250
        const val DEFAULT_MAX_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024
        const val DEFAULT_MAX_ENTRIES = 200_000
        const val DEFAULT_MAX_EXPANDED_BYTES = 8L * 1024 * 1024 * 1024
        const val MAX_PATH_LENGTH = 4096
        const val MAX_PATH_DEPTH = 128
    }
}

/** Progress is approximate while the archive is streamed and exact for completed entries. */
data class ExtractionProgress(
    val entriesProcessed: Int,
    val maximumEntries: Int,
    val expandedBytes: Long,
    val maximumExpandedBytes: Long
)
