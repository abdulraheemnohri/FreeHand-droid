package com.nexora.freehand.runtime

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeHandServerAddressTest {
    @Test
    fun launcherUsesForegroundUpstreamDaemonUnderProot() {
        assertEquals(
            listOf("freehand", "web", "--daemon"),
            FreeHandServerLauncher.SERVER_COMMAND
        )
    }

    @Test
    fun acceptsUpstreamLoopbackUrlWithToken() {
        val address = FreeHandServerAddress.parse("http://127.0.0.1:43127/?token=abc_1234567890123456")
        assertTrue(address.isSameOrigin(URI("http://127.0.0.1:43127/api/ping")))
        assertFalse(address.isSameOrigin(URI("http://localhost:43127/")))
        assertFalse(address.isSameOrigin(URI("http://127.0.0.1:43128/")))
        assertFalse(address.isSameOrigin(URI("https://127.0.0.1:43127/")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonLoopbackHost() {
        FreeHandServerAddress.parse("http://192.168.1.20:43127/?token=secret")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonRootPath() {
        FreeHandServerAddress.parse("http://127.0.0.1:43127/admin?token=abc_1234567890123456")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingToken() {
        FreeHandServerAddress.parse("http://127.0.0.1:43127/")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsExtraQueryParameters() {
        FreeHandServerAddress.parse("http://127.0.0.1:43127/?token=abc&next=https://evil.example")
    }
}
