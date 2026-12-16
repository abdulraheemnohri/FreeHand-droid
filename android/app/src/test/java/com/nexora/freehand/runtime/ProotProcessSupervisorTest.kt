package com.nexora.freehand.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertTrue
import org.junit.Test

class ProotProcessSupervisorTest {
    @Test
    fun refusesToStartWhenNativeRuntimeIsMissing() {
        val temp = Files.createTempDirectory("freehand-supervisor-test").toFile()
        try {
            val rootfs = File(temp, "rootfs").apply { mkdirs() }
            File(rootfs, "etc").mkdirs()
            File(rootfs, "etc/debian_version").writeText("13")
            val paths = ProotRuntimePaths(
                executable = File(temp, "missing-proot"),
                loader = File(temp, "missing-loader")
            )

            try {
                ProotProcessSupervisor(paths, rootfs).start(listOf("/bin/true"))
                throw AssertionError("Expected missing PRoot runtime to be rejected")
            } catch (expected: IllegalStateException) {
                assertTrue(expected.message.orEmpty().contains("missing"))
            }
        } finally {
            temp.deleteRecursively()
        }
    }
}
