package com.nexora.freehand.runtime

import java.io.File

/**
 * Starts real Linux commands through the packaged Android PRoot executable.
 * The returned Process exposes separate stdin, stdout and stderr streams.
 * Interactive terminal emulation still requires the native PTY bridge.
 */
class ProotProcessSupervisor(
    private val paths: ProotRuntimePaths,
    private val rootfs: File,
    private val prepareRootfs: () -> Unit = {}
) {
    fun start(
        command: List<String>,
        workingDirectory: String = "/root",
        sharedWorkspace: File? = null
    ): Process {
        check(paths.isAvailable) { "The packaged ARM64 PRoot executable or loader is missing" }
        prepareRootfs()
        val argv = ProotCommandBuilder.build(
            prootBinary = paths.executable,
            rootfs = rootfs,
            command = command,
            workingDirectory = workingDirectory,
            sharedWorkspace = sharedWorkspace
        )

        val processBuilder = ProcessBuilder(argv)
        val environment = processBuilder.environment()
        environment[PROOT_LOADER_ENV] = paths.loader.absolutePath
        environment.remove("LD_PRELOAD")
        return processBuilder.start()
    }

    fun terminate(process: Process, gracePeriodMillis: Long = DEFAULT_GRACE_PERIOD_MS) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(gracePeriodMillis, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            process.waitFor(gracePeriodMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private companion object {
        const val PROOT_LOADER_ENV = "PROOT_LOADER"
        const val DEFAULT_GRACE_PERIOD_MS = 1_500L
    }
}
