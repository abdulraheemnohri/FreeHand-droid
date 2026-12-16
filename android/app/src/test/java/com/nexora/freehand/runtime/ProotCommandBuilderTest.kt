package com.nexora.freehand.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProotCommandBuilderTest {
    @Test
    fun buildsRootlessDebianCommandWithExplicitEnvironment() {
        val temp = Files.createTempDirectory("freehand-proot-test").toFile()
        try {
            val proot = File(temp, "proot").apply {
                writeText("binary")
                setExecutable(true)
            }
            val rootfs = File(temp, "rootfs").apply { mkdirs() }
            File(rootfs, "etc").mkdirs()
            File(rootfs, "etc/debian_version").writeText("13")

            val command = ProotCommandBuilder.build(
                proot,
                rootfs,
                listOf("/bin/bash", "-lc", "uname -m")
            )

            assertEquals(proot.absolutePath, command.first())
            assertTrue(command.contains("--link2symlink"))
            assertTrue(command.contains("-0"))
            assertTrue(command.contains(rootfs.canonicalPath))
            assertTrue(command.contains("HOME=/root"))
            assertTrue(command.contains("PATH=/root/.local/bin:/root/.cargo/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"))
            assertTrue(command.contains("/bin/bash"))
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test
    fun exposesCompanionLoaderThroughProotEnvironment() {
        val temp = Files.createTempDirectory("freehand-proot-test").toFile()
        try {
            val loader = File(temp, "libproot-loader.so").apply { writeText("loader") }
            assertEquals(
                loader.absolutePath,
                ProotCommandBuilder.loaderEnvironment(loader)["PROOT_LOADER"]
            )
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRelativeWorkingDirectory() {
        val temp = Files.createTempDirectory("freehand-proot-test").toFile()
        try {
            val proot = File(temp, "proot").apply {
                writeText("binary")
                setExecutable(true)
            }
            val rootfs = File(temp, "rootfs").apply { mkdirs() }
            File(rootfs, "etc").mkdirs()
            File(rootfs, "etc/debian_version").writeText("13")
            ProotCommandBuilder.build(proot, rootfs, listOf("/bin/true"), "root")
        } finally {
            temp.deleteRecursively()
        }
    }
}
