package com.nexora.freehand.runtime

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test

class FreeHandBootstrapAssetInstallerTest {
    @Test
    fun copiesBootstrapIntoDebianTmpAtomically() {
        val parent = Files.createTempDirectory("freehand-bootstrap-copy").toFile()
        try {
            val rootfs = createRootfs(parent)
            val script = "#!/usr/bin/env bash\necho provision\n"
            val result = FreeHandBootstrapAssetInstaller().install(
                ByteArrayInputStream(script.toByteArray()),
                rootfs
            )
            assertEquals(File(rootfs, "tmp/freehand-bootstrap.sh").canonicalFile, result.canonicalFile)
            assertEquals(script, result.readText())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun rejectsSymlinkedDebianTmp() {
        assumeFalse(System.getProperty("os.name").startsWith("Windows", ignoreCase = true))
        val parent = Files.createTempDirectory("freehand-bootstrap-symlink").toFile()
        try {
            val rootfs = createRootfs(parent)
            val outside = File(parent, "outside").apply { mkdirs() }
            Files.delete(File(rootfs, "tmp").toPath())
            Files.createSymbolicLink(File(rootfs, "tmp").toPath(), outside.toPath())
            try {
                FreeHandBootstrapAssetInstaller().install(
                    ByteArrayInputStream("script".toByteArray()),
                    rootfs
                )
                throw AssertionError("Expected /tmp symlink rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(File(outside, "freehand-bootstrap.sh").exists())
            }
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun createRootfs(parent: File): File =
        File(parent, "debian").apply {
            mkdirs()
            File(this, "etc").mkdirs()
            File(this, "etc/debian_version").writeText("12.15\n")
            File(this, "tmp").mkdirs()
        }
}
