package com.nexora.freehand.runtime.install

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import java.util.concurrent.CancellationException

class SafeTarGzExtractorTest {
    @Test
    fun extractsRealDebianRootfsArchiveWhenCiProvidesIt() {
        val archivePath = System.getenv("FREEHAND_DEBIAN_ROOTFS_ARCHIVE") ?: return
        val expectedHash = requireNotNull(System.getenv("FREEHAND_DEBIAN_ROOTFS_SHA256")) {
            "CI must provide the pinned rootfs SHA-256 with the archive"
        }
        val archive = File(archivePath)
        val destination = Files.createTempDirectory("freehand-real-rootfs").resolve("debian").toFile()
        try {
            val root = SafeTarGzExtractor().extract(
                archive = archive,
                destination = destination,
                expectedSha256 = expectedHash
            )
            assertTrue(File(root, "etc/debian_version").readText().contains("12"))
            assertTrue(File(root, "usr/bin/bash").canExecute())
            assertTrue(File(root, "usr/bin/apt-get").isFile)
            assertTrue(File(root, "usr/bin/dpkg").isFile)
            val tmpMode = Files.getAttribute(File(root, "tmp").toPath(), "unix:mode") as Int
            val passwdMode = Files.getAttribute(File(root, "usr/bin/passwd").toPath(), "unix:mode") as Int
            val chageMode = Files.getAttribute(File(root, "usr/bin/chage").toPath(), "unix:mode") as Int
            assertEquals(Integer.parseInt("1777", 8), tmpMode and 0xFFF)
            assertEquals(Integer.parseInt("4755", 8), passwdMode and 0xFFF)
            assertEquals(Integer.parseInt("2755", 8), chageMode and 0xFFF)
            Files.walk(root.toPath()).use { paths ->
                assertTrue("Expected Debian symlinks to be preserved", paths.anyMatch { Files.isSymbolicLink(it) })
            }
        } finally {
            destination.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun extractsDebianRootAndPreservesExecutableBits() = withArchive(validEntries()) { archive, hash ->
        val destination = File(archive.parentFile, "rootfs")
        val root = SafeTarGzExtractor().extract(archive, destination, hash)
        assertTrue(File(root, "etc/debian_version").readText().contains("12.15"))
        val bash = File(root, "usr/bin/bash")
        assertTrue(bash.isFile)
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
            assertTrue(bash.canExecute())
        }
        assertTrue(File(root, "usr/bin/apt-get").isFile)
        assertTrue(File(root, "usr/bin/dpkg").isFile)
    }

    @Test
    fun copiesDebianHardlinksWhenFilesystemRejectsLinkCreation() =
        withArchive(validEntries() + hardlink("usr/bin/bash-copy", "usr/bin/bash")) { archive, hash ->
            val extractor = SafeTarGzExtractor { _, _ ->
                throw IOException("hard links are not supported by this filesystem")
            }
            val root = extractor.extract(archive, File(archive.parentFile, "rootfs"), hash)
            val copied = File(root, "usr/bin/bash-copy")
            assertTrue(copied.isFile)
            assertEquals("bash", copied.readText())
            if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
                val mode = Files.getAttribute(copied.toPath(), "unix:mode") as Int
                assertEquals(Integer.parseInt("755", 8), mode and 0xFFF)
            }
        }

    @Test
    fun preservesStickySetuidAndSetgidModeBits() {
        assumeFalse(System.getProperty("os.name").startsWith("Windows", ignoreCase = true))
        withArchive(
            validEntries() + directory("tmp", Integer.parseInt("1777", 8)) +
                regular("usr/bin/suid-demo", "suid", Integer.parseInt("4755", 8)) +
                regular("usr/bin/sgid-demo", "sgid", Integer.parseInt("2755", 8))
        ) { archive, hash ->
            val root = SafeTarGzExtractor().extract(
                archive,
                File(archive.parentFile, "rootfs"),
                hash
            )
            val tmpMode = Files.getAttribute(File(root, "tmp").toPath(), "unix:mode") as Int
            val suidMode = Files.getAttribute(File(root, "usr/bin/suid-demo").toPath(), "unix:mode") as Int
            val sgidMode = Files.getAttribute(File(root, "usr/bin/sgid-demo").toPath(), "unix:mode") as Int
            assertEquals(Integer.parseInt("1777", 8), tmpMode and 0xFFF)
            assertEquals(Integer.parseInt("4755", 8), suidMode and 0xFFF)
            assertEquals(Integer.parseInt("2755", 8), sgidMode and 0xFFF)
        }
    }

    @Test
    fun checksumMismatchDoesNotPublishRootfs() = withArchive(validEntries()) { archive, _ ->
        val destination = File(archive.parentFile, "rootfs")
        try {
            SafeTarGzExtractor().extract(archive, destination, "0".repeat(64))
            throw AssertionError("Expected checksum rejection")
        } catch (_: IllegalArgumentException) {
            assertFalse(destination.exists())
        }
    }

    @Test
    fun rejectsParentTraversal() = withArchive(validEntries() + regular("../outside", "bad")) { archive, hash ->
        val destination = File(archive.parentFile, "rootfs")
        try {
            SafeTarGzExtractor().extract(archive, destination, hash)
            throw AssertionError("Expected traversal rejection")
        } catch (_: IllegalArgumentException) {
            assertFalse(destination.exists())
            assertFalse(File(archive.parentFile, "outside").exists())
        }
    }

    @Test
    fun rejectsSymlinkTargetEscapingRootfs() =
        withArchive(validEntries() + symlink("usr/bin/escape", "../../../../../../outside")) { archive, hash ->
            val destination = File(archive.parentFile, "rootfs")
            try {
                SafeTarGzExtractor().extract(archive, destination, hash)
                throw AssertionError("Expected symlink rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(destination.exists())
            }
        }

    @Test
    fun rejectsSymlinkPivotBeforeWritingThroughIt() =
        withArchive(validEntries() + symlink("etc/pivot", "/tmp") + regular("etc/pivot/payload", "bad")) { archive, hash ->
            val destination = File(archive.parentFile, "rootfs")
            try {
                SafeTarGzExtractor().extract(archive, destination, hash)
                throw AssertionError("Expected symlink pivot rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(destination.exists())
            }
        }

    @Test
    fun cancellationRemovesStagingAndDoesNotPublishRootfs() = withArchive(validEntries()) { archive, hash ->
        val destination = File(archive.parentFile, "rootfs")
        var checks = 0
        try {
            SafeTarGzExtractor().extract(
                archive = archive,
                destination = destination,
                expectedSha256 = hash,
                checkActive = {
                    checks++
                    if (checks >= 3) throw CancellationException("test cancellation")
                }
            )
            throw AssertionError("Expected cancellation")
        } catch (_: CancellationException) {
            assertFalse(destination.exists())
            assertTrue(archive.parentFile.listFiles().orEmpty().none { it.name.startsWith(".rootfs.staging-") })
        }
    }

    @Test
    fun rejectsDeviceNodes() = withArchive(validEntries() + device("dev/fake")) { archive, hash ->
        val destination = File(archive.parentFile, "rootfs")
        try {
            SafeTarGzExtractor().extract(archive, destination, hash)
            throw AssertionError("Expected special file rejection")
        } catch (_: IllegalArgumentException) {
            assertFalse(destination.exists())
        }
    }

    private fun validEntries() = listOf(
        regular("etc/debian_version", "12.15\n"),
        regular("usr/bin/bash", "bash", 493),
        regular("usr/bin/apt-get", "apt", 493),
        regular("usr/bin/dpkg", "dpkg", 493)
    )

    private fun directory(name: String, mode: Int) =
        Item(name, mode = mode, type = TarConstants.LF_DIR)

    private data class Item(
        val name: String,
        val data: ByteArray = ByteArray(0),
        val mode: Int = 420,
        val type: Byte = TarConstants.LF_NORMAL,
        val linkName: String? = null
    )

    private fun regular(name: String, data: String, mode: Int = 420) =
        Item(name, data.toByteArray(), mode)

    private fun symlink(name: String, target: String) =
        Item(name, mode = 511, type = TarConstants.LF_SYMLINK, linkName = target)

    private fun hardlink(name: String, target: String) =
        Item(name, mode = 493, type = TarConstants.LF_LINK, linkName = target)

    private fun device(name: String) =
        Item(name, mode = 384, type = TarConstants.LF_CHR)

    private fun withArchive(items: List<Item>, block: (File, String) -> Unit) {
        val directory = Files.createTempDirectory("freehand-rootfs-test").toFile()
        try {
            val archive = File(directory, "rootfs.tar.gz")
            GZIPOutputStream(FileOutputStream(archive)).use { gzip ->
                TarArchiveOutputStream(gzip).use { tar ->
                    items.forEach { item ->
                        val entry = TarArchiveEntry(item.name, item.type)
                        entry.mode = item.mode
                        entry.size = item.data.size.toLong()
                        item.linkName?.let { entry.linkName = it }
                        tar.putArchiveEntry(entry)
                        if (item.data.isNotEmpty()) tar.write(item.data)
                        tar.closeArchiveEntry()
                    }
                }
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(archive.readBytes()).joinToString("") { "%02x".format(it) }
            block(archive, hash)
        } finally {
            directory.deleteRecursively()
        }
    }
}
