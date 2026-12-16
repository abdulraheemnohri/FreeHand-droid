package com.nexora.freehand.ui

/**
 * Stateful VT-style terminal screen buffer. Supports the core ECMA-48 controls used by
 * shells and many TUIs: cursor movement, erase, scrolling, SGR, save/restore and alternate
 * screen. It intentionally does not claim complete xterm compatibility.
 */
internal class VtTerminalEmulator(
    columns: Int = 100,
    rows: Int = 30,
    private val scrollbackLimit: Int = 2_000
) {
    internal data class Style(
        val foreground: Int? = null,
        val background: Int? = null,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val inverse: Boolean = false
    )
    internal data class Cell(val char: Char = ' ', val style: Style = Style())
    internal data class Snapshot(val lines: List<List<Cell>>, val cursorColumn: Int, val cursorRow: Int)

    private var columns = columns.coerceIn(20, 240)
    private var rows = rows.coerceIn(5, 100)
    private var screen = createScreen(rows, columns)
    private var alternate: MutableList<MutableList<Cell>>? = null
    private val scrollback = ArrayDeque<List<Cell>>()
    private var row = 0
    private var column = 0
    private var savedRow = 0
    private var savedColumn = 0
    private var alternateSavedRow = 0
    private var alternateSavedColumn = 0
    private var style = Style()
    private var parserState = 0
    private val sequence = StringBuilder()
    private var privateMode = false
    private var wrapPending = false
    private var scrollTop = 0
    private var scrollBottom = rows - 1

    @Synchronized fun feed(text: String) {
        text.forEach { ch ->
            when (parserState) {
                0 -> consumeGround(ch)
                1 -> consumeEscape(ch)
                2 -> consumeCsi(ch)
                3 -> consumeOsc(ch)
                4 -> { parserState = 0; if (ch == '\\') Unit }
            }
        }
    }

    @Synchronized fun resize(newColumns: Int, newRows: Int) {
        val c = newColumns.coerceIn(20, 240)
        val r = newRows.coerceIn(5, 100)
        if (c == columns && r == rows) return
        val resized = createScreen(r, c)
        for (y in 0 until minOf(rows, r)) {
            for (x in 0 until minOf(columns, c)) resized[y][x] = screen[y][x]
        }
        screen = resized
        columns = c
        rows = r
        row = row.coerceIn(0, rows - 1)
        column = column.coerceIn(0, columns - 1)
        scrollTop = 0
        scrollBottom = rows - 1
        wrapPending = false
    }

    @Synchronized fun clear() { reset() }

    @Synchronized fun snapshot(includeScrollback: Boolean = false): Snapshot {
        val lines = if (includeScrollback) scrollback.toList() + screen.map { it.toList() } else screen.map { it.toList() }
        return Snapshot(lines, column, row)
    }

    private fun consumeGround(ch: Char) {
        when (ch) {
            '\u001b' -> { parserState = 1; wrapPending = false }
            '\r' -> { column = 0; wrapPending = false }
            '\n', '\u000b', '\u000c' -> lineFeed()
            '\b' -> { column = (column - 1).coerceAtLeast(0); wrapPending = false }
            '\t' -> { column = ((column / 8 + 1) * 8).coerceAtMost(columns - 1); wrapPending = false }
            else -> if (ch >= ' ' && ch != '\u007f') put(ch)
        }
    }

    private fun consumeEscape(ch: Char) {
        parserState = 0
        when (ch) {
            '[' -> { parserState = 2; sequence.setLength(0); privateMode = false }
            ']' -> parserState = 3
            '7' -> { savedRow = row; savedColumn = column }
            '8' -> { row = savedRow.coerceIn(0, rows - 1); column = savedColumn.coerceIn(0, columns - 1) }
            'D' -> lineFeed()
            'E' -> { column = 0; lineFeed() }
            'M' -> reverseIndex()
            'c' -> reset()
            else -> Unit
        }
    }

    private fun consumeCsi(ch: Char) {
        if (sequence.isEmpty() && ch == '?') { privateMode = true; return }
        if (ch in '0'..'9' || ch == ';' || ch == ':' || ch == '?' || ch == '!' || ch == ' ') {
            if (sequence.length < 128) sequence.append(ch)
            return
        }
        if (ch in '@'..'~') {
            executeCsi(ch, sequence.toString())
            parserState = 0
            sequence.setLength(0)
        } else parserState = 0
    }

    private fun consumeOsc(ch: Char) {
        if (ch == '\u0007') parserState = 0
        else if (ch == '\u001b') parserState = 4
    }

    private fun executeCsi(final: Char, raw: String) {
        val p = raw.removePrefix("?").split(';').map { it.substringBefore(':').toIntOrNull() ?: 0 }
        fun arg(i: Int, default: Int = 1) = (p.getOrNull(i) ?: 0).let { if (it == 0) default else it }
        when (final) {
            'A' -> row = (row - arg(0)).coerceAtLeast(0)
            'B', 'e' -> row = (row + arg(0)).coerceAtMost(rows - 1)
            'C', 'a' -> column = (column + arg(0)).coerceAtMost(columns - 1)
            'D' -> column = (column - arg(0)).coerceAtLeast(0)
            'E' -> { row = (row + arg(0)).coerceAtMost(rows - 1); column = 0 }
            'F' -> { row = (row - arg(0)).coerceAtLeast(0); column = 0 }
            'G', '`' -> column = (arg(0) - 1).coerceIn(0, columns - 1)
            'd' -> row = (arg(0) - 1).coerceIn(0, rows - 1)
            'H', 'f' -> { row = (arg(0) - 1).coerceIn(0, rows - 1); column = (arg(1) - 1).coerceIn(0, columns - 1) }
            'J' -> eraseDisplay(p.firstOrNull() ?: 0)
            'K' -> eraseLine(p.firstOrNull() ?: 0)
            'm' -> applySgr(p)
            's' -> { savedRow = row; savedColumn = column }
            'u' -> { row = savedRow.coerceIn(0, rows - 1); column = savedColumn.coerceIn(0, columns - 1) }
            'X' -> repeat(arg(0).coerceAtMost(columns)) { putAt(row, (column + it).coerceAtMost(columns - 1), Cell()) }
            'P' -> deleteChars(arg(0))
            '@' -> insertChars(arg(0))
            'L' -> repeat(arg(0).coerceAtMost(rows)) { insertLine() }
            'M' -> repeat(arg(0).coerceAtMost(rows)) { deleteLine() }
            'S' -> repeat(arg(0).coerceAtMost(rows)) { scrollUp() }
            'T' -> repeat(arg(0).coerceAtMost(rows)) { scrollDown() }
            'r' -> {
                scrollTop = (arg(0) - 1).coerceIn(0, rows - 1)
                scrollBottom = ((p.getOrNull(1) ?: 0).let { if (it == 0) rows else it } - 1).coerceIn(scrollTop, rows - 1)
                row = scrollTop; column = 0
            }
            'h', 'l' -> if (privateMode && 1049 in p) {
                if (final == 'h') enterAlternate() else leaveAlternate()
            }
        }
    }

    private fun put(ch: Char) {
        if (wrapPending) { column = 0; lineFeed() }
        screen[row][column] = Cell(ch, style)
        if (column == columns - 1) wrapPending = true else column++
    }

    private fun lineFeed() {
        wrapPending = false
        if (row == scrollBottom) {
            if (scrollTop == 0 && scrollBottom == rows - 1 && alternate == null) {
                val removed = screen.removeAt(scrollTop)
                scrollback.addLast(removed.toList())
                while (scrollback.size > scrollbackLimit) scrollback.removeFirst()
                screen.add(scrollBottom, createLine(columns))
            } else scrollUp()
        } else if (row < rows - 1) row++
    }

    private fun reverseIndex() {
        if (row == scrollTop) scrollDown()
        else if (row > 0) row--
    }

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            0 -> { eraseLine(0); for (y in row + 1 until rows) screen[y] = createLine(columns) }
            1 -> { eraseLine(1); for (y in 0 until row) screen[y] = createLine(columns) }
            2, 3 -> { screen = createScreen(rows, columns); if (mode == 3) scrollback.clear() }
        }
    }

    private fun eraseLine(mode: Int) {
        val start = when (mode) { 1 -> 0; 2 -> 0; else -> column }
        val end = when (mode) { 0 -> columns; 1, 2 -> if (mode == 1) column + 1 else columns; else -> column }
        for (x in start until end.coerceAtMost(columns)) screen[row][x] = Cell()
    }

    private fun applySgr(values: List<Int>) {
        var next = style
        var i = 0
        while (i < values.size) {
            val v = values[i]
            next = when (v) {
                0 -> Style()
                1 -> next.copy(bold = true)
                3 -> next.copy(italic = true)
                4 -> next.copy(underline = true)
                7 -> next.copy(inverse = true)
                22 -> next.copy(bold = false)
                23 -> next.copy(italic = false)
                24 -> next.copy(underline = false)
                27 -> next.copy(inverse = false)
                39 -> next.copy(foreground = null)
                49 -> next.copy(background = null)
                in 30..37 -> next.copy(foreground = v - 30)
                in 40..47 -> next.copy(background = v - 40)
                in 90..97 -> next.copy(foreground = v - 90 + 8)
                in 100..107 -> next.copy(background = v - 100 + 8)
                38, 48 -> {
                    if (i + 2 < values.size && values[i + 1] == 5) {
                        val idx = values[i + 2].coerceIn(0, 255)
                        i += 2
                        if (v == 38) next.copy(foreground = idx) else next.copy(background = idx)
                    } else if (i + 4 < values.size && values[i + 1] == 2) {
                        val rgb = (values[i + 2].coerceIn(0,255) shl 16) or (values[i + 3].coerceIn(0,255) shl 8) or values[i + 4].coerceIn(0,255)
                        i += 4
                        if (v == 38) next.copy(foreground = 0x1000000 or rgb) else next.copy(background = 0x1000000 or rgb)
                    } else next
                }
                else -> next
            }
            i++
        }
        style = next
    }

    private fun deleteChars(count: Int) {
        val n = count.coerceAtMost(columns - column)
        for (x in column until columns - n) screen[row][x] = screen[row][x + n]
        for (x in columns - n until columns) screen[row][x] = Cell()
    }

    private fun insertChars(count: Int) {
        val n = count.coerceAtMost(columns - column)
        for (x in columns - 1 downTo column + n) screen[row][x] = screen[row][x - n]
        for (x in column until column + n) screen[row][x] = Cell()
    }

    private fun insertLine() {
        if (row !in scrollTop..scrollBottom) return
        screen.removeAt(scrollBottom)
        screen.add(row, createLine(columns))
    }

    private fun deleteLine() {
        if (row !in scrollTop..scrollBottom) return
        screen.removeAt(row)
        screen.add(scrollBottom, createLine(columns))
    }

    private fun scrollUp() {
        if (scrollTop !in 0 until rows || scrollBottom !in scrollTop until rows) return
        screen.removeAt(scrollTop)
        screen.add(scrollBottom, createLine(columns))
    }

    private fun scrollDown() {
        if (scrollTop !in 0 until rows || scrollBottom !in scrollTop until rows) return
        screen.removeAt(scrollBottom)
        screen.add(scrollTop, createLine(columns))
    }

    private fun enterAlternate() {
        if (alternate != null) return
        alternateSavedRow = row
        alternateSavedColumn = column
        alternate = screen
        screen = createScreen(rows, columns)
        row = 0; column = 0
    }

    private fun leaveAlternate() {
        val old = alternate ?: return
        screen = old
        alternate = null
        row = alternateSavedRow.coerceIn(0, rows - 1)
        column = alternateSavedColumn.coerceIn(0, columns - 1)
    }

    private fun reset() {
        screen = createScreen(rows, columns)
        scrollback.clear()
        row = 0; column = 0; style = Style()
        alternate = null; wrapPending = false
        scrollTop = 0; scrollBottom = rows - 1
    }

    private fun putAt(y: Int, x: Int, cell: Cell) { screen[y][x] = cell }

    companion object {
        private fun createLine(columns: Int) = MutableList(columns) { Cell() }
        private fun createScreen(rows: Int, columns: Int) = MutableList(rows) { createLine(columns) }
    }
}
