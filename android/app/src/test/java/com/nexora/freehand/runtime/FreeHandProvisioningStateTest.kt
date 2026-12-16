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
    fun keepsOnlyTheMostRecentHundredLogLines() {
        FreeHandProvisioningState.start()
        repeat(120) { FreeHandProvisioningState.appendLog("OUT", "line-$it") }
        val logs = FreeHandProvisioningState.state.value.logs
        assertTrue(logs.size <= 100)
        assertTrue(logs.last().endsWith("line-119"))
    }
}
