package com.nexora.freehand.runtime.install

import java.io.File
import java.net.URL
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebianRootfsInstallCoordinatorTest {
    @Test
    fun rejectsInsufficientStorageBeforeDownloading() = runBlocking {
        val parent = Files.createTempDirectory("rootfs-preflight").toFile()
        try {
            val destination = File(parent, "debian")
            val archive = File(parent, "rootfs.tar.gz")
            val states = mutableListOf<RootfsInstallState>()
            val artifact = VerifiedArtifact(
                id = "debian-bookworm-arm64",
                url = URL("https://downloads.example.invalid/rootfs.tar.gz"),
                sha256 = "a".repeat(64),
                allowedHosts = setOf("downloads.example.invalid"),
                maxBytes = 1024L
            )

            try {
                DebianRootfsInstallCoordinator().install(
                    artifact = artifact,
                    archiveFile = archive,
                    rootfsDirectory = destination,
                    minimumFreeBytes = Long.MAX_VALUE,
                    onState = states::add
                )
                throw AssertionError("Expected storage preflight to fail")
            } catch (expected: IllegalStateException) {
                assertFalse(destination.exists())
                assertFalse(archive.exists())
                assertEquals(2, states.size)
                assertTrue(states.first() is RootfsInstallState.Preparing)
                assertTrue(states.last() is RootfsInstallState.Failed)
            }
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun rejectsExistingInstallationBeforeDownloading() = runBlocking {
        val parent = Files.createTempDirectory("rootfs-existing").toFile()
        try {
            val destination = File(parent, "debian").apply { mkdirs() }
            val archive = File(parent, "rootfs.tar.gz")
            val artifact = VerifiedArtifact(
                id = "debian-bookworm-arm64",
                url = URL("https://downloads.example.invalid/rootfs.tar.gz"),
                sha256 = "b".repeat(64),
                allowedHosts = setOf("downloads.example.invalid"),
                maxBytes = 1024L
            )
            try {
                DebianRootfsInstallCoordinator().install(
                    artifact = artifact,
                    archiveFile = archive,
                    rootfsDirectory = destination,
                    minimumFreeBytes = 1L
                )
                throw AssertionError("Expected existing rootfs rejection")
            } catch (expected: IllegalStateException) {
                assertFalse(archive.exists())
            }
        } finally {
            parent.deleteRecursively()
        }
    }
}
