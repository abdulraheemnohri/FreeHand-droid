package com.nexora.freehand.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeModelsTest {
    @Test
    fun defaultRuntimeIsNotInstalled() {
        val info = LinuxRuntimeInfo()
        assertEquals(RuntimeStatus.NOT_INSTALLED, info.status)
        assertEquals("Debian ARM64", info.distribution)
        assertEquals("PRoot (rootless)", info.executionMode)
    }
}
