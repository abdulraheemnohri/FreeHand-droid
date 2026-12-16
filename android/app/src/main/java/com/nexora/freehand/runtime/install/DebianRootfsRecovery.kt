package com.nexora.freehand.runtime.install

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

enum class RootfsRecoveryStatus {
    INSTALLED,
    NOT_INSTALLED,
    NEEDS_MANUAL_RECOVERY
}

data class RootfsRecoveryResult(
    val status: RootfsRecoveryStatus,
    val removedStagingDirectories: Int,
    val removedPartialArchives: Int
)

/**
 * Reconciles interrupted rootfs installation files after an app process restart.
 *
 * It never deletes the published rootfs directory. An existing but invalid rootfs
 * is reported for manual recovery instead of being silently destroyed.
 */
class DebianRootfsRecovery {
    fun recover(rootfsDirectory: File, archiveFile: File): RootfsRecoveryResult {
        val root = rootfsDirectory.absoluteFile.toPath().normalize()
        val parent = requireNotNull(root.parent) { "Rootfs directory must have a parent" }
        val archive = archiveFile.absoluteFile.toPath().normalize()
        val archiveParent = requireNotNull(archive.parent) { "Archive file must have a parent" }

        val stagingPrefix = ".${root.fileName}.staging-"
        var removedStaging = 0
        if (Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent.toFile().listFiles().orEmpty()
                .filter { it.name.startsWith(stagingPrefix) }
                .forEach { candidate ->
                    if (Files.isDirectory(candidate.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                        !Files.isSymbolicLink(candidate.toPath())
                    ) {
                        check(candidate.deleteRecursively()) {
                            "Could not remove interrupted rootfs staging directory"
                        }
                        removedStaging++
                    }
                }
        }

        val publishedExists = Files.exists(root, LinkOption.NOFOLLOW_LINKS)
        val valid = !Files.isSymbolicLink(root) &&
            Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) &&
            isRegularFile(root.resolve("etc/debian_version")) &&
            isRegularFile(root.resolve("usr/bin/bash")) &&
            isRegularFile(root.resolve("usr/bin/apt-get")) &&
            isRegularFile(root.resolve("usr/bin/dpkg"))

        if (publishedExists && !valid) {
            return RootfsRecoveryResult(
                RootfsRecoveryStatus.NEEDS_MANUAL_RECOVERY,
                removedStaging,
                0
            )
        }

        var removedArchives = 0
        listOf(archive, archive.resolveSibling(archive.fileName.toString() + ".part"))
            .forEach { candidate ->
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) &&
                    !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)
                ) {
                    Files.delete(candidate)
                    removedArchives++
                }
            }

        return RootfsRecoveryResult(
            if (valid) RootfsRecoveryStatus.INSTALLED else RootfsRecoveryStatus.NOT_INSTALLED,
            removedStaging,
            removedArchives
        )
    }

    private fun isRegularFile(path: java.nio.file.Path): Boolean =
        Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
}
