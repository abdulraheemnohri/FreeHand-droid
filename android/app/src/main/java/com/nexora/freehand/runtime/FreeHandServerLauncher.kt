package com.nexora.freehand.runtime

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreeHandServerSession(
    val url: String,
    val version: String,
    val reused: Boolean,
    val stale: Boolean
)

/**
 * Starts the upstream CLI using its documented desktop integration protocol.
 * The bearer token is used only for the loopback health check and is never logged.
 */
class FreeHandServerLauncher(private val supervisor: ProotProcessSupervisor) {
    suspend fun start(workingDirectory: String = "/root"): FreeHandServerSession =
        withContext(Dispatchers.IO) {
            val process = supervisor.start(
                command = listOf("freehand", "web", "--background"),
                workingDirectory = workingDirectory
            )
            try {
                val output = process.inputStream.bufferedReader().use { it.readLine() }
                    ?: throw IllegalStateException("FreeHand CLI returned no startup response")
                if (!process.waitFor(10, TimeUnit.SECONDS)) {
                    supervisor.terminate(process)
                    throw IllegalStateException("FreeHand startup command did not exit")
                }
                val errorOutput = process.errorStream.bufferedReader().use { it.readText() }
                    .takeLast(2000)
                if (process.exitValue() != 0) {
                    throw IllegalStateException(
                        errorOutput.ifBlank { "FreeHand CLI exited with status ${process.exitValue()}" }
                    )
                }

                val json = JSONObject(output)
                val address = FreeHandServerAddress.parse(json.getString("url"))
                val session = FreeHandServerSession(
                    url = address.url,
                    version = json.optString("version"),
                    reused = json.optBoolean("reused"),
                    stale = json.optBoolean("stale")
                )
                verifyLoopbackServer(address)
                session
            } catch (failure: Throwable) {
                if (process.isAlive) supervisor.terminate(process)
                throw failure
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
