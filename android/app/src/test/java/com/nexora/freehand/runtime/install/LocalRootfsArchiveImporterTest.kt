package com.nexora.freehand.runtime.install

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRootfsArchiveImporterTest {
    @Test
    fun copiesAndVerifiesPinnedArchive() = runBlocking {
        val parent = Files.createTempDirectory("rootfs-local-import").toFile()
        try {
            val bytes = "verified Debian archive bytes".toByteArray()
            val hash = sha256(bytes)
            val destination = File(parent, "rootfs.tar.gz")
            val progress = mutableListOf<Long>()
            val result = LocalRootfsArchiveImporter().copyAndVerify(
                ByteArrayInputStream(bytes),
                destination,
                hash,
                onProgress = progress::add
            )
            assertEquals(destination, result)
            assertTrue(destination.readBytes().contentEquals(bytes))
            assertFalse(File(parent, "rootfs.tar.gz.part").exists())
            assertTrue(progress.isNotEmpty())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun rejectsWrongChecksumAndRemovesPartialFile() = runBlocking {
        val parent = Files.createTempDirectory("rootfs-local-import-bad").toFile()
        try {
            val destination = File(parent, "rootfs.tar.gz")
            try {
                LocalRootfsArchiveImporter().copyAndVerify(
                    ByteArrayInputStream("not the pinned archive".toByteArray()),
                    destination,
                    "0".repeat(64)
                )
                throw AssertionError("Expected checksum rejection")
            } catch (_: IllegalStateException) {
                assertFalse(destination.exists())
                assertFalse(File(parent, "rootfs.tar.gz.part").exists())
            }
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun cancellationRemovesPartialImport() = runBlocking {
        val parent = Files.createTempDirectory("rootfs-local-import-cancel").toFile()
        try {
            val destination = File(parent, "rootfs.tar.gz")
            val bytes = ByteArray(4096) { 1 }
            try {
                LocalRootfsArchiveImporter().copyAndVerify(
                    ByteArrayInputStream(bytes),
                    destination,
                    sha256(bytes),
                    onProgress = { throw CancellationException("test cancellation") }
                )
                throw AssertionError("Expected cancellation")
            } catch (_: CancellationException) {
                assertFalse(destination.exists())
                assertFalse(File(parent, "rootfs.tar.gz.part").exists())
            }
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
