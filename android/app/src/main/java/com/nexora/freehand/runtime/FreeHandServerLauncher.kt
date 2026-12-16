package com.nexora.freehand.runtime

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreeHandServerSession internal constructor(
    val url: String,
    val version: String,
    val reused: Boolean,
    val stale: Boolean,
    internal val process: Process
)

/** Starts upstream FreeHand and retains PRoot as the tracer for its detached daemon. */
class FreeHandServerLauncher(private val supervisor: ProotProcessSupervisor) {
    suspend fun start(workingDirectory: String = "/root"): FreeHandServerSession =
        withContext(Dispatchers.IO) {
            val process = supervisor.start(
                command = listOf("freehand", "web", "--background"),
                workingDirectory = workingDirectory
            )
            try {
                val outputTask = FutureTask<String?> {
                    process.inputStream.bufferedReader().use { it.readLine() }
                }
                Thread(outputTask, "freehand-startup-reader").apply {
                    isDaemon = true
                    start()
                }
                val output = try {
                    outputTask.get(45, TimeUnit.SECONDS)
                } catch (_: TimeoutException) {
                    supervisor.terminate(process)
                    throw IllegalStateException("FreeHand local service startup timed out")
                }
                if (output.isNullOrBlank()) {
                    val errorOutput = process.errorStream.bufferedReader().use { it.readText() }
                        .takeLast(2000)
                    throw IllegalStateException(
                        errorOutput.ifBlank { "FreeHand CLI returned no startup response" }
                    )
                }

                val json = JSONObject(output)
                val address = FreeHandServerAddress.parse(json.getString("url"))
                val session = FreeHandServerSession(
                    url = address.url,
                    version = json.optString("version"),
                    reused = json.optBoolean("reused"),
                    stale = json.optBoolean("stale"),
                    process = process
                )
                verifyLoopbackServer(address)
                check(process.isAlive) {
                    "The PRoot process exited after FreeHand startup; the local server is no longer supervised"
                }
                session
            } catch (failure: Throwable) {
                if (process.isAlive) supervisor.terminate(process)
                throw failure
            }
        }

    /** Requests authenticated shutdown; a busy upstream server refuses with HTTP 409. */
    suspend fun stop(session: FreeHandServerSession): Boolean = withContext(Dispatchers.IO) {
        val address = FreeHandServerAddress.parse(session.url)
        if (serverIsBusy(address)) return@withContext false
        val connection = URL(address.origin + "/api/shutdown").openConnection() as HttpURLConnection
        val accepted = try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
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
        if (!session.process.waitFor(10, TimeUnit.SECONDS)) supervisor.terminate(session.process)
        true
    }

    private fun serverIsBusy(address: FreeHandServerAddress): Boolean {
        val connection = URL(address.origin + "/api/ping").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.setRequestProperty("Authorization", "Bearer ${address.token}")
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "FreeHand local service did not respond to its authenticated status check"
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .optBoolean("busy")
        } finally {
            connection.disconnect()
        }
    }

    private fun verifyLoopbackServer(address: FreeHandServerAddress) {
        val connection = URL(address.origin + "/api/ping").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.setRequestProperty("Authorization", "Bearer ${address.token}")
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "FreeHand local service did not pass its authenticated health check"
            }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
