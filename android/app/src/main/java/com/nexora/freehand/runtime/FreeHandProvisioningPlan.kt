package com.nexora.freehand.runtime

import java.io.File

data class FreeHandProvisioningPlan(
    val argv: List<String>,
    val environment: Map<String, String>
)

/**
 * Creates the exact PRoot command to execute the packaged bootstrap script inside Debian.
 * The script must be a regular file inside the selected rootfs, never an arbitrary host path.
 */
object FreeHandProvisioningPlanBuilder {
    fun build(
        prootBinary: File,
        prootLoader: File,
        rootfs: File,
        bootstrapScript: File
    ): FreeHandProvisioningPlan {
        require(bootstrapScript.isFile && bootstrapScript.canRead()) {
            "FreeHand bootstrap script is not available"
        }
        val canonicalRoot = rootfs.canonicalFile.toPath()
        val canonicalScript = bootstrapScript.canonicalFile.toPath()
        require(canonicalScript.startsWith(canonicalRoot) && canonicalScript != canonicalRoot) {
            "FreeHand bootstrap script must be stored inside the Debian rootfs"
        }
        val relative = canonicalRoot.relativize(canonicalScript)
        val guestPath = "/" + relative.joinToString("/") { it.toString() }
        require(!guestPath.contains("/../") && !guestPath.endsWith("/..")) {
            "Invalid guest bootstrap path"
        }

        val argv = ProotCommandBuilder.build(
            prootBinary = prootBinary,
            rootfs = rootfs,
            command = listOf("/bin/bash", guestPath),
            workingDirectory = "/root"
        )
        return FreeHandProvisioningPlan(
            argv = argv,
            environment = ProotCommandBuilder.loaderEnvironment(prootLoader)
        )
    }
}
