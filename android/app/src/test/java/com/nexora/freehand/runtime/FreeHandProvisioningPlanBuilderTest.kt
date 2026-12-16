package com.nexora.freehand.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeHandProvisioningPlanBuilderTest {
    @Test
    fun buildsGuestCommandForScriptInsideRootfs() {
        val parent = Files.createTempDirectory("freehand-provision-plan").toFile()
        try {
            val rootfs = File(parent, "debian").apply { mkdirs() }
            File(rootfs, "etc").mkdirs()
            File(rootfs, "etc/debian_version").writeText("12.15\n")
            val script = File(rootfs, "tmp/bootstrap-freehand.sh").apply {
                parentFile?.mkdirs()
                writeText("#!/bin/bash\n")
            }
            val proot = File(parent, "proot").apply { writeText("binary"); setExecutable(true) }
            val loader = File(parent, "loader").apply { writeText("loader"); setReadable(true) }

            val plan = FreeHandProvisioningPlanBuilder.build(proot, loader, rootfs, script)
            assertEquals("/bin/bash", plan.argv[plan.argv.lastIndex - 1])
            assertEquals("/tmp/bootstrap-freehand.sh", plan.argv.last())
            assertEquals(loader.absolutePath, plan.environment["PROOT_LOADER"])
            assertTrue(plan.argv.contains(rootfs.canonicalPath))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun rejectsBootstrapScriptOutsideRootfs() {
        val parent = Files.createTempDirectory("freehand-provision-outside").toFile()
        try {
            val rootfs = File(parent, "debian").apply { mkdirs() }
            File(rootfs, "etc").mkdirs()
            File(rootfs, "etc/debian_version").writeText("12.15\n")
            val script = File(parent, "bootstrap.sh").apply { writeText("#!/bin/bash\n") }
            val proot = File(parent, "proot").apply { writeText("binary"); setExecutable(true) }
            val loader = File(parent, "loader").apply { writeText("loader") }

            try {
                FreeHandProvisioningPlanBuilder.build(proot, loader, rootfs, script)
                throw AssertionError("Expected host-path rejection")
            } catch (_: IllegalArgumentException) {
                assertTrue(script.exists())
            }
        } finally {
            parent.deleteRecursively()
        }
    }
}
