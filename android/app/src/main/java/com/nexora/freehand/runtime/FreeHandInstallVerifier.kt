package com.nexora.freehand.runtime

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Verifies the install manifest and launcher without following guest-controlled symlinks.
 *
 * PRoot guest root can modify the Debian tree. Android must never follow a guest-created
 * absolute symlink while reading status files from the host-side rootfs directory.
 */
object FreeHandInstallVerifier {
    fun isInstalled(rootfs: File, expectedCommit: String): Boolean {
        if (!expectedCommit.matches(Regex("[a-fA-F0-9]{40}"))) return false
        val root = rootfs.toPath().toAbsolutePath().normalize()
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return false
        }

        val manifest = safeRegularFile(
            root,
            "var/lib/freehand-droid/freehand-install-manifest.txt"
        ) ?: return false
        val launcher = safeRegularFile(root, "usr/local/bin/freehand") ?: return false
        val windowsHost = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        if (Files.size(manifest) !in 1L..MAX_MANIFEST_BYTES ||
            (!windowsHost && !launcher.toFile().canExecute())
        ) {
            return false
        }

        return runCatching {
            Files.readAllLines(manifest).any { it == "freehand_commit=$expectedCommit" }
        }.getOrDefault(false)
    }

    private fun safeRegularFile(root: Path, relative: String): Path? {
        var current = root
        for (part in relative.split('/')) {
            if (part.isBlank() || part == "." || part == "..") return null
            current = current.resolve(part)
            if (Files.isSymbolicLink(current)) return null
        }
        if (!Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)) return null
        if (!current.toAbsolutePath().normalize().startsWith(root)) return null
        return current
    }

    private const val MAX_MANIFEST_BYTES = 64L * 1024L
}
