package com.nexora.freehand.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VtTerminalEmulatorTest {
    @Test fun writesTextAndHandlesCarriageReturnAndLineFeed() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("hello\\rX\\nworld")
        val lines = vt.snapshot().lines
        assertEquals("Xello", lines[0].take(5).joinToString("") { it.char.toString() })
        assertEquals("world", lines[1].take(5).joinToString("") { it.char.toString() })
    }

    @Test fun cursorPositionAndEraseLineWork() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("abcdef\\u001b[1;3H\\u001b[K")
        assertEquals("ab                  ", vt.snapshot().lines[0].joinToString("") { it.char.toString() })
    }

    @Test fun cursorMovesAndOverwrites() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("abc\\u001b[2DXY")
        assertEquals("aXY", vt.snapshot().lines[0].take(3).joinToString("") { it.char.toString() })
    }

    @Test fun sgrStyleIsStoredPerCell() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("\\u001b[1;31mA\\u001b[0mB")
        val line = vt.snapshot().lines[0]
        assertEquals(1, line[0].style.foreground)
        assertTrue(line[0].style.bold)
        assertEquals(null, line[1].style.foreground)
        assertEquals(false, line[1].style.bold)
    }

    @Test fun scrollbackIsBoundedAndAvailable() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5, scrollbackLimit = 2)
        vt.feed("1\\n2\\n3\\n4\\n5\\n6\\n7")
        val lines = vt.snapshot(includeScrollback = true).lines
        assertTrue(lines.size <= 7)
        assertEquals("1", lines.first().takeWhile { it.char != ' ' }.joinToString("") { it.char.toString() })
    }

    @Test fun alternateScreenCanBeEnteredAndLeft() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("main\\u001b[?1049hALT\\u001b[?1049l")
        assertEquals("main", vt.snapshot().lines[0].take(4).joinToString("") { it.char.toString() })
    }

    @Test fun parserRetainsIncompleteEscapeAcrossChunks() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("hello\\u001b[")
        vt.feed("2;3H!")
        assertEquals('!', vt.snapshot().lines[1][2].char)
    }
}

    @Test fun scrollRegionKeepsRowsOutsideMarginsInPlace() {
        val vt = VtTerminalEmulator(columns = 20, rows = 5)
        vt.feed("one\\r\\ntwo\\r\\nthree\\r\\nfour\\r\\nfive")
        vt.feed("\\u001b[2;4r\\u001b[4;1H\\n")
        val lines = vt.snapshot().lines
        assertEquals("one", lines[0].takeWhile { it.char != ' ' }.joinToString("") { it.char.toString() })
        assertEquals("three", lines[1].takeWhile { it.char != ' ' }.joinToString("") { it.char.toString() })
    }
