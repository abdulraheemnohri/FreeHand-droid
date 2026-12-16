package com.nexora.freehand.runtime

import java.io.File

/**
 * Builds a real PRoot invocation. Callers must verify the binary and root filesystem before launch.
 */
object ProotCommandBuilder {
    fun loaderEnvironment(loader: File): Map<String, String> {
        require(loader.isFile && loader.canRead()) { "Verified PRoot loader is not installed" }
        return mapOf("PROOT_LOADER" to loader.absolutePath)
    }

    fun build(
        prootBinary: File,
        rootfs: File,
        command: List<String>,
        workingDirectory: String = "/root",
        sharedWorkspace: File? = null
    ): List<String> {
        require(prootBinary.isFile && prootBinary.canExecute()) {
            "Verified PRoot executable is not installed"
        }
        require(rootfs.isDirectory && File(rootfs, "etc/debian_version").isFile) {
            "A verified Debian root filesystem is required"
        }
        require(command.isNotEmpty() && command.none(String::isBlank)) {
            "A non-empty command is required"
        }
        require(workingDirectory.startsWith("/") &&
            workingDirectory.split('/').none { it == ".." || it == "." }) {
            "Working directory must be an absolute Linux path without traversal segments"
        }

        val args = mutableListOf(
            prootBinary.absolutePath,
            "--link2symlink",
            "-0",
            "-r", rootfs.canonicalPath,
            "-b", "/dev/null:/dev/null",
            "-b", "/dev/zero:/dev/zero",
            "-b", "/dev/urandom:/dev/urandom",
            "-b", "/proc:/proc",
            "-w", workingDirectory,
            "/usr/bin/env", "-i",
            "HOME=/root",
            "USER=root",
            "LOGNAME=root",
            "PATH=/root/.local/bin:/root/.cargo/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "LANG=C.UTF-8",
            "TERM=xterm-256color"
        )

        if (sharedWorkspace != null) {
            require(sharedWorkspace.isDirectory) { "Shared workspace does not exist" }
            args += listOf("-b", "${sharedWorkspace.canonicalPath}:/workspace")
        }
        args += command
        return args
    }
}
