package com.nexora.freehand.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeHandProvisioningStateTest {
    @Test
    fun redactsBearerAndApiTokenValuesFromLogs() {
        FreeHandProvisioningState.start()
        FreeHandProvisioningState.appendLog(
            "ERR",
            "Authorization: Bearer secretBearerValue api_key=secretApiKey"
        )
        val state = FreeHandProvisioningState.state.value
        val log = state.logs.single()
        assertTrue(log.contains("[REDACTED]"))
        assertFalse(log.contains("secretBearerValue"))
        assertFalse(log.contains("secretApiKey"))
    }

    @Test
    fun redactsGenericUrlTokenParameters() {
        FreeHandProvisioningState.start()
        FreeHandProvisioningState.appendLog(
            "OUT",
            "server=http://127.0.0.1:43127/?token=secretUrlToken123&mode=local"
        )
        val log = FreeHandProvisioningState.state.value.logs.single()
        assertTrue(log.contains("token=[REDACTED]"))
        assertTrue(log.contains("&mode=local"))
        assertFalse(log.contains("secretUrlToken123"))
    }

    @Test
    fun redactsQuotedJsonTokenFields() {
        FreeHandProvisioningState.start()
        FreeHandProvisioningState.appendLog("OUT", """{"token":"secretJsonToken123","ok":true}""")
        val log = FreeHandProvisioningState.state.value.logs.single()
        assertTrue(log.contains("token"))
        assertTrue(log.contains("[REDACTED]"))
        assertFalse(log.contains("secretJsonToken123"))
    }

    @Test
    fun keepsOnlyTheMostRecentHundredLogLines() {
        FreeHandProvisioningState.start()
        repeat(120) { FreeHandProvisioningState.appendLog("OUT", "line-$it") }
        val logs = FreeHandProvisioningState.state.value.logs
        assertTrue(logs.size <= 100)
        assertTrue(logs.last().endsWith("line-119"))
    }
}
