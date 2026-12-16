package com.nexora.freehand.runtime

import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreeHandServerSession internal constructor(
    val url: String,
    val version: String,
    val reused: Boolean,
    val stale: Boolean,
    internal val process: Process?
)

/**
 * Runs the upstream daemon server in the foreground under PRoot.
 *
 * Do not use `freehand web --background` here: upstream deliberately forks a detached
 * subprocess and returns, but a detached guest process cannot outlive its PRoot tracer.
 * The hidden upstream `--daemon` mode runs the same daemon server in the foreground,
 * writes the authoritative ~/.freehand/web.json state, and enables authenticated shutdown.
 */
class FreeHandServerLauncher(
    private val supervisor: ProotProcessSupervisor,
    private val rootfs: File
) {
    suspend fun start(workingDirectory: String = "/root"): FreeHandServerSession =
        withContext(Dispatchers.IO) {
            val stateFile = serverStateFile(rootfs)
            validateServerStatePath(stateFile)
            val existing = readServerState(stateFile)
            if (existing != null && runCatching { verifyLoopbackServer(existing.address) }.isSuccess) {
                return@withContext FreeHandServerSession(
                    url = existing.address.url,
                    version = existing.version,
                    reused = true,
                    stale = false,
                    process = null
                )
            }

            // An unresponsive or malformed state file is stale. Never follow a symlink here.
            if (Files.isSymbolicLink(stateFile.toPath())) {
                throw IllegalStateException("Refusing a symlink at the upstream FreeHand server state path")
            }
            Files.deleteIfExists(stateFile.toPath())

            val process = supervisor.start(
                command = SERVER_COMMAND,
                workingDirectory = workingDirectory
            )
            val outputTail = StringBuilder()
            val stdoutDrainer = drain(process.inputStream, null)
            val stderrDrainer = drain(process.errorStream, outputTail)
            try {
                val deadline = System.nanoTime() + START_TIMEOUT_SECONDS * 1_000_000_000L
                while (System.nanoTime() < deadline) {
                    if (!process.isAlive) {
                        joinDrainer(stdoutDrainer)
                        joinDrainer(stderrDrainer)
                        val detail = synchronized(outputTail) { outputTail.toString().takeLast(2_000) }
                        throw IllegalStateException(
                            detail.ifBlank { "Upstream FreeHand daemon exited before publishing web.json" }
                        )
                    }

                    val state = readServerState(stateFile)
                    if (state != null && runCatching { verifyLoopbackServer(state.address) }.isSuccess) {
                        check(process.isAlive) {
                            "The supervised FreeHand daemon exited during its authenticated health check"
                        }
                        return@withContext FreeHandServerSession(
                            url = state.address.url,
                            version = state.version,
                            reused = false,
                            stale = false,
                            process = process
                        )
                    }
                    Thread.sleep(POLL_INTERVAL_MS)
                }
                throw IllegalStateException("FreeHand daemon startup timed out before its authenticated health check")
            } catch (failure: Throwable) {
                if (process.isAlive) supervisor.terminate(process)
                joinDrainer(stdoutDrainer)
                joinDrainer(stderrDrainer)
                throw failure
            }
        }

    /** Upstream daemon shutdown atomically refuses while a FreeHand task is busy. */
    suspend fun stop(session: FreeHandServerSession): Boolean = withContext(Dispatchers.IO) {
        val address = FreeHandServerAddress.parse(session.url)
        val connection = URL(address.origin + "/api/shutdown").openConnection() as HttpURLConnection
        val accepted = try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = HTTP_TIMEOUT_MS
            connection.readTimeout = HTTP_TIMEOUT_MS
            connection.setRequestProperty("Authorization", "Bearer ${address.token}")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write("{}".toByteArray(Charsets.UTF_8)) }
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> true
                HttpURLConnection.HTTP_CONFLICT -> false
                else -> throw IllegalStateException("FreeHand refused the local server shutdown request")
            }
        } finally {
            connection.disconnect()
        }
        if (!accepted) return@withContext false

        val process = session.process
        if (process != null) {
            if (!process.waitFor(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                supervisor.terminate(process)
            }
            check(!process.isAlive) { "FreeHand daemon did not stop after authenticated shutdown" }
            check(!serverResponds(address)) {
                "FreeHand loopback server still responds after its supervised PRoot process exited"
            }
            return@withContext true
        }

        // The server was adopted from a previous app UI session; wait for its own shutdown.
        val deadline = System.nanoTime() + SHUTDOWN_TIMEOUT_SECONDS * 1_000_000_000L
        while (System.nanoTime() < deadline) {
            if (!serverResponds(address)) return@withContext true
            Thread.sleep(POLL_INTERVAL_MS)
        }
        throw IllegalStateException("FreeHand accepted shutdown but its loopback server is still responding")
    }

    private fun verifyLoopbackServer(address: FreeHandServerAddress): JSONObject {
        val connection = URL(address.origin + "/api/ping").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = HTTP_TIMEOUT_MS
            connection.readTimeout = HTTP_TIMEOUT_MS
            connection.setRequestProperty("Authorization", "Bearer ${address.token}")
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "FreeHand local service did not pass its authenticated health check"
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun serverResponds(address: FreeHandServerAddress): Boolean =
        runCatching { verifyLoopbackServer(address) }.isSuccess

    private fun validateServerStatePath(file: File) {
        val root = rootfs.toPath().toAbsolutePath().normalize()
        val target = file.toPath().toAbsolutePath().normalize()
        require(!Files.isSymbolicLink(root) && Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            "A real Debian rootfs directory is required for the FreeHand server state"
        }
        require(target.startsWith(root)) { "FreeHand server state path escaped the Debian rootfs" }

        var current = root
        for (part in root.relativize(target)) {
            current = current.resolve(part)
            require(!Files.isSymbolicLink(current)) {
                "Refusing a guest-controlled symlink in the FreeHand server state path"
            }
        }
    }

    private fun readServerState(file: File): ServerState? {
        val path = file.toPath()
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null
        if (file.length() !in 1..MAX_STATE_BYTES) return null
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            ServerState(
                address = FreeHandServerAddress.parse(json.getString("url")),
                version = json.optString("version")
            )
        }.getOrNull()
    }

    private fun drain(stream: InputStream, tail: StringBuilder?): Thread =
        Thread({
            stream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (tail != null) synchronized(tail) {
                        tail.append(line).append('\n')
                        if (tail.length > MAX_OUTPUT_TAIL_CHARS) {
                            tail.delete(0, tail.length - MAX_OUTPUT_TAIL_CHARS)
                        }
                    }
                }
            }
        }, "freehand-daemon-output").apply {
            isDaemon = true
            start()
        }

    private fun joinDrainer(thread: Thread) {
        runCatching { thread.join(DRAINER_JOIN_MS) }
    }

    private data class ServerState(
        val address: FreeHandServerAddress,
        val version: String
    )

    companion object {
        internal val SERVER_COMMAND = listOf("freehand", "web", "--daemon")
        private const val START_TIMEOUT_SECONDS = 45L
        private const val SHUTDOWN_TIMEOUT_SECONDS = 10L
        private const val HTTP_TIMEOUT_MS = 4_000
        private const val POLL_INTERVAL_MS = 100L
        private const val DRAINER_JOIN_MS = 500L
        private const val MAX_STATE_BYTES = 64 * 1024L
        private const val MAX_OUTPUT_TAIL_CHARS = 8_192

        internal fun serverStateFile(rootfs: File): File =
            File(rootfs, "root/.freehand/web.json")
    }
}
