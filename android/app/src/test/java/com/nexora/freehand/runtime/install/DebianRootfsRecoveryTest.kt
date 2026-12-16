package com.nexora.freehand.runtime.install

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebianRootfsRecoveryTest {
    @Test
    fun removesInterruptedStagingAndPartialDownloads() {
        val parent = Files.createTempDirectory("rootfs-recovery").toFile()
        val rootfs = File(parent, "debian")
        val staging = File(parent, ".debian.staging-interrupted").apply {
            mkdirs()
            File(this, "partial").writeText("partial")
        }
        val archive = File(parent, "rootfs.tar.gz").apply { writeText("incomplete") }
        File(parent, "rootfs.tar.gz.part").writeText("partial")

        try {
            val result = DebianRootfsRecovery().recover(rootfs, archive)
            assertEquals(RootfsRecoveryStatus.NOT_INSTALLED, result.status)
            assertEquals(1, result.removedStagingDirectories)
            assertEquals(2, result.removedPartialArchives)
            assertFalse(staging.exists())
            assertFalse(archive.exists())
            assertFalse(File(parent, "rootfs.tar.gz.part").exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun keepsInvalidPublishedRootfsForManualRecovery() {
        val parent = Files.createTempDirectory("rootfs-invalid").toFile()
        val rootfs = File(parent, "debian").apply {
            mkdirs()
            File(this, "unexpected.txt").writeText("keep")
        }
        val archive = File(parent, "rootfs.tar.gz").apply { writeText("archive") }
        try {
            val result = DebianRootfsRecovery().recover(rootfs, archive)
            assertEquals(RootfsRecoveryStatus.NEEDS_MANUAL_RECOVERY, result.status)
            assertTrue(rootfs.exists())
            assertTrue(archive.exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun recognizesAValidDebianRootfsAndCleansStaleArchive() {
        val parent = Files.createTempDirectory("rootfs-valid").toFile()
        val rootfs = File(parent, "debian").apply {
            File(this, "etc").mkdirs()
            File(this, "usr/bin").mkdirs()
            File(this, "etc/debian_version").writeText("12.15\n")
            File(this, "usr/bin/bash").writeText("bash")
            File(this, "usr/bin/apt-get").writeText("apt")
            File(this, "usr/bin/dpkg").writeText("dpkg")
        }
        val archive = File(parent, "rootfs.tar.gz").apply { writeText("stale") }
        try {
            val result = DebianRootfsRecovery().recover(rootfs, archive)
            assertEquals(RootfsRecoveryStatus.INSTALLED, result.status)
            assertTrue(rootfs.exists())
            assertFalse(archive.exists())
        } finally {
            parent.deleteRecursively()
        }
    }
}
