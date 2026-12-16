package com.nexora.freehand.runtime

import java.net.URI

/** Validated loopback-only address returned by `freehand web --background`. */
data class FreeHandServerAddress private constructor(
    val url: String,
    val origin: String,
    val port: Int,
    val token: String
) {
    fun isSameOrigin(candidate: URI): Boolean =
        candidate.scheme == "http" &&
            candidate.host == LOOPBACK &&
            candidate.port == port &&
            candidate.userInfo == null

    companion object {
        private const val LOOPBACK = "127.0.0.1"

        fun parse(value: String): FreeHandServerAddress {
            val uri = URI(value)
            require(uri.scheme == "http") { "FreeHand must use the local HTTP service" }
            require(uri.host == LOOPBACK) { "FreeHand server must bind to IPv4 loopback" }
            require(uri.port in 1..65535) { "FreeHand returned an invalid local port" }
            require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
                "FreeHand server URL must point to its root page"
            }
            require(uri.userInfo == null && uri.fragment == null) { "Invalid FreeHand server URL" }

            val query = uri.rawQuery.orEmpty()
            require(query.startsWith("token=") && '&' !in query) {
                "FreeHand returned an invalid authentication token"
            }
            val token = query.removePrefix("token=")
            require(token.matches(Regex("[A-Za-z0-9_-]{16,}"))) {
                "FreeHand returned an invalid authentication token"
            }

            return FreeHandServerAddress(
                url = uri.toASCIIString(),
                origin = "http://$LOOPBACK:${uri.port}",
                port = uri.port,
                token = token
            )
        }
    }
}
