package com.nexora.freehand.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Test

class FreeHandInstallVerifierTest {
    private val commit = "09a136c062cfeeb550eeffc3d58883e01315a882"

    @Test
    fun acceptsPinnedManifestAndExecutableLauncher() {
        val root = Files.createTempDirectory("freehand-install-verifier").toFile()
        try {
            createValidInstall(root, commit)
            assertTrue(FreeHandInstallVerifier.isInstalled(root, commit))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsDifferentUpstreamCommit() {
        val root = Files.createTempDirectory("freehand-install-verifier").toFile()
        try {
            createValidInstall(root, commit)
            assertFalse(FreeHandInstallVerifier.isInstalled(root, "a".repeat(40)))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsManifestReadThroughGuestSymlinkDirectory() {
        val root = Files.createTempDirectory("freehand-install-verifier").toFile()
        val outside = Files.createTempDirectory("freehand-install-outside").toFile()
        try {
            File(outside, "freehand-install-manifest.txt").writeText("freehand_commit=$commit\n")
            File(outside, "freehand").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
            File(root, "var/lib").mkdirs()
            File(root, "usr/local/bin").mkdirs()
            val link = File(root, "var/lib/freehand-droid").toPath()
            try {
                Files.createSymbolicLink(link, outside.toPath())
            } catch (failure: Exception) {
                assumeNoException(failure)
            }
            File(root, "usr/local/bin/freehand").apply {
                writeText("#!/bin/sh\n")
                setExecutable(true)
            }
            assertFalse(FreeHandInstallVerifier.isInstalled(root, commit))
        } finally {
            root.deleteRecursively()
            outside.deleteRecursively()
        }
    }

    @Test
    fun rejectsSymlinkedLauncher() {
        val root = Files.createTempDirectory("freehand-install-verifier").toFile()
        val outside = Files.createTempDirectory("freehand-install-outside").toFile()
        try {
            File(outside, "freehand").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
            File(root, "var/lib/freehand-droid").mkdirs()
            File(root, "var/lib/freehand-droid/freehand-install-manifest.txt")
                .writeText("freehand_commit=$commit\n")
            File(root, "usr/local/bin").mkdirs()
            try {
                Files.createSymbolicLink(
                    File(root, "usr/local/bin/freehand").toPath(),
                    File(outside, "freehand").toPath()
                )
            } catch (failure: Exception) {
                assumeNoException(failure)
            }
            assertFalse(FreeHandInstallVerifier.isInstalled(root, commit))
        } finally {
            root.deleteRecursively()
            outside.deleteRecursively()
        }
    }

    private fun createValidInstall(root: File, revision: String) {
        File(root, "var/lib/freehand-droid").mkdirs()
        File(root, "usr/local/bin").mkdirs()
        File(root, "var/lib/freehand-droid/freehand-install-manifest.txt")
            .writeText("distribution=Debian Bookworm\nfreehand_commit=$revision\n")
        File(root, "usr/local/bin/freehand").apply {
            writeText("#!/bin/sh\n")
            setExecutable(true)
        }
    }
}
