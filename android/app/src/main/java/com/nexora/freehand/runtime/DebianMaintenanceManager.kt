package com.nexora.freehand.runtime

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DebianMaintenanceTask(val title: String, internal val script: String) {
    CHECK("Check for updates", "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get -s upgrade"),
    UPDATE("Update installed packages", "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold upgrade"),
    FULL_UPGRADE("Full system upgrade and cleanup", "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold full-upgrade && apt-get -y autoremove && apt-get clean")
}

data class DebianMaintenanceResult(
    val task: DebianMaintenanceTask,
    val exitCode: Int,
    val output: String
) {
    val succeeded: Boolean get() = exitCode == 0
}

/**
 * Runs fixed, app-defined APT maintenance tasks inside the installed Debian rootfs.
 * No user-provided shell text is accepted. PRoot remains rootless and is not a sandbox.
 */
object DebianMaintenanceManager {
    private const val MAX_OUTPUT_CHARS = 48_000

    suspend fun run(
        context: Context,
        task: DebianMaintenanceTask,
        onOutput: suspend (String) -> Unit
    ): DebianMaintenanceResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val rootfs = File(app.filesDir, "linux/debian-arm64")
        check(rootfs.isDirectory && File(rootfs, "etc/debian_version").isFile) {
            "Install and verify Debian before running system maintenance."
        }
        check(File(rootfs, "usr/bin/apt-get").isFile) {
            "Debian APT is missing. Run Debian recovery before updating."
        }
        val paths = ProotRuntimePaths.from(app)
        check(paths.isAvailable) { "The packaged ARM64 PRoot executable or loader is missing." }
        AndroidNetworkConfigWriter(app).configure(rootfs)

        val command = ProotCommandBuilder.build(
            prootBinary = paths.executable,
            rootfs = rootfs,
            command = listOf("/bin/bash", "-lc", task.script),
            workingDirectory = "/root"
        )
        val process = ProcessBuilder(command)
            .directory(rootfs)
            .redirectErrorStream(true)
            .apply { environment().putAll(ProotCommandBuilder.loaderEnvironment(paths.loader)) }
            .start()
        val captured = StringBuilder()
        try {
            process.outputStream.close()
            process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val safeLine = line.take(1_000)
                    synchronized(captured) {
                        captured.append(safeLine).append('\n')
                        if (captured.length > MAX_OUTPUT_CHARS) {
                            captured.delete(0, captured.length - MAX_OUTPUT_CHARS)
                        }
                    }
                    withContext(Dispatchers.Main.immediate) { onOutput(safeLine) }
                }
            }
            val code = process.waitFor()
            DebianMaintenanceResult(task, code, synchronized(captured) { captured.toString() })
        } catch (failure: Throwable) {
            process.destroy()
            if (process.isAlive) process.destroyForcibly()
            throw failure
        }
    }
}
