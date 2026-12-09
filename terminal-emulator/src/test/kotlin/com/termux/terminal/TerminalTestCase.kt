package com.termux.terminal

import junit.framework.AssertionFailedError
import junit.framework.TestCase
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.HashSet

abstract class TerminalTestCase : TestCase() {

    companion object {
        const val INITIAL_CELL_WIDTH_PIXELS = 13
        const val INITIAL_CELL_HEIGHT_PIXELS = 15
    }

    class MockTerminalOutput : TerminalOutput() {
        val baos = ByteArrayOutputStream()
        val titleChanges = ArrayList<ChangedTitle>()
        val clipboardPuts = ArrayList<String>()
        var bellsRung = 0
        var colorsChanged = 0

        override fun write(data: ByteArray, offset: Int, count: Int) {
            baos.write(data, offset, count)
        }

        fun getOutputAndClear(): String {
            val result = String(baos.toByteArray(), StandardCharsets.UTF_8)
            baos.reset()
            return result
        }

        override fun titleChanged(oldTitle: String?, newTitle: String?) {
            titleChanges.add(ChangedTitle(oldTitle, newTitle))
        }

        override fun onCopyTextToClipboard(text: String) {
            clipboardPuts.add(text)
        }

        override fun onPasteTextFromClipboard() {
        }

        override fun onBell() {
            bellsRung++
        }

        override fun onColorsChanged() {
            colorsChanged++
        }
    }

    lateinit var mTerminal: TerminalEmulator
    lateinit var mOutput: MockTerminalOutput

    data class ChangedTitle(val oldTitle: String?, val newTitle: String?)

    fun enterString(s: String): TerminalTestCase {
        val bytes = s.toByteArray(StandardCharsets.UTF_8)
        mTerminal.append(bytes, bytes.size)
        assertInvariants()
        return this
    }

    fun assertEnteringStringGivesResponse(input: String, expectedResponse: String) {
        enterString(input)
        val response = mOutput.getOutputAndClear()
        assertEquals(expectedResponse, response)
    }

    override fun setUp() {
        super.setUp()
        mOutput = MockTerminalOutput()
    }

    protected fun withTerminalSized(columns: Int, rows: Int): TerminalTestCase {
        // The tests aren't currently using the client, so a null client will suffice, a dummy client should be implemented if needed
        mTerminal = TerminalEmulator(mOutput, columns, rows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, rows * 2, null)
        return this
    }

    fun assertHistoryStartsWith(vararg rows: String) {
        assertTrue(
            "About to check " + rows.size + " lines, but only " + mTerminal.getScreen().getActiveTranscriptRows() + " in history",
            mTerminal.getScreen().getActiveTranscriptRows() >= rows.size
        )
        for (i in rows.indices) {
            assertLineIs(-i - 1, rows[i])
        }
    }

    private class LineWrapper(val mLine: TerminalRow) {
        override fun hashCode(): Int {
            return System.identityHashCode(mLine)
        }

        override fun equals(other: Any?): Boolean {
            return other is LineWrapper && other.mLine === mLine
        }
    }

    protected fun assertInvariants(): TerminalTestCase {
        val screen = mTerminal.getScreen()
        val lines = screen.mLines

        val linesSet = HashSet<LineWrapper>()
        for (i in lines.indices) {
            val line = lines[i] ?: continue
            assertTrue("Line exists at multiple places: $i", linesSet.add(LineWrapper(line)))
            val text = line.mText
            val usedChars = line.getSpaceUsed()
            var currentColumn = 0
            var j = 0
            while (j < usedChars) {
                val c = text[j]
                val codePoint: Int
                if (Character.isHighSurrogate(c)) {
                    val lowSurrogate = text[++j]
                    assertTrue("High surrogate without following low surrogate", Character.isLowSurrogate(lowSurrogate))
                    codePoint = Character.toCodePoint(c, lowSurrogate)
                } else {
                    assertFalse("Low surrogate without preceding high surrogate", Character.isLowSurrogate(c))
                    codePoint = c.code
                }
                assertFalse("Screen should never contain unassigned characters", Character.getType(codePoint) == Character.UNASSIGNED.toInt())
                val width = WcWidth.width(codePoint)
                assertFalse("The first column should not start with combining character", currentColumn == 0 && width < 0)
                if (width > 0) currentColumn += width
                j++
            }
            assertEquals(
                "Line whose width does not match screens. line=" + String(line.mText, 0, line.getSpaceUsed()),
                screen.mColumns, currentColumn
            )
        }

        assertEquals("The alt buffer should have have no history", mTerminal.mAltBuffer.mTotalRows, mTerminal.mAltBuffer.mScreenRows)
        if (mTerminal.isAlternateBufferActive()) {
            assertEquals("The alt buffer should be the same size as the screen", mTerminal.mRows, mTerminal.mAltBuffer.mTotalRows)
        }

        return this
    }

    protected fun assertLineIs(line: Int, expected: String) {
        val l = mTerminal.getScreen().allocateFullLineIfNecessary(mTerminal.getScreen().externalToInternalRow(line))
        val chars = l.mText
        val textLen = l.getSpaceUsed()
        if (textLen != expected.length) fail(
            "Expected '" + expected + "' (len=" + expected.length + "), was='"
                + String(chars, 0, textLen) + "' (len=" + textLen + ")"
        )
        for (i in 0 until textLen) {
            if (expected[i] != chars[i])
                fail("Expected '" + expected + "', was='" + String(chars, 0, textLen) + "' - first different at index=" + i)
        }
    }

    fun assertLinesAre(vararg lines: String): TerminalTestCase {
        assertEquals(lines.size, mTerminal.getScreen().mScreenRows)
        for (i in lines.indices)
            try {
                assertLineIs(i, lines[i])
            } catch (e: AssertionFailedError) {
                throw AssertionFailedError("Line: " + i + " - " + e.message)
            }
        return this
    }

    fun resize(cols: Int, rows: Int): TerminalTestCase {
        mTerminal.resize(cols, rows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS)
        assertInvariants()
        return this
    }

    fun assertLineWraps(vararg lines: Boolean): TerminalTestCase {
        for (i in lines.indices)
            assertEquals("line=$i", lines[i], mTerminal.getScreen().mLines[mTerminal.getScreen().externalToInternalRow(i)]?.mLineWrap)
        return this
    }

    protected fun assertLineStartsWith(line: Int, vararg codePoints: Int): TerminalTestCase {
        val chars = mTerminal.getScreen().mLines[mTerminal.getScreen().externalToInternalRow(line)]!!.mText
        var charIndex = 0
        for (i in codePoints.indices) {
            var lineCodePoint = chars[charIndex++].code
            if (Character.isHighSurrogate(lineCodePoint.toChar())) {
                lineCodePoint = Character.toCodePoint(lineCodePoint.toChar(), chars[charIndex++])
            }
            assertEquals("Differing a code point index=$i", codePoints[i], lineCodePoint)
        }
        return this
    }

    fun placeCursorAndAssert(row: Int, col: Int): TerminalTestCase {
        // +1 due to escape sequence being one based.
        enterString("\u001B[" + (row + 1) + ";" + (col + 1) + "H")
        assertCursorAt(row, col)
        return this
    }

    fun assertCursorAt(row: Int, col: Int): TerminalTestCase {
        val actualRow = mTerminal.getCursorRow()
        val actualCol = mTerminal.getCursorCol()
        if (!(row == actualRow && col == actualCol))
            fail("Expected cursor at (row,col)=(" + row + ", " + col + ") but was (" + actualRow + ", " + actualCol + ")")
        return this
    }

    /** For testing only. Encoded style according to [TextStyle]. */
    fun getStyleAt(externalRow: Int, column: Int): Long {
        return mTerminal.getScreen().getStyleAt(externalRow, column)
    }

    class EffectLine(val styles: IntArray)

    protected fun effectLine(vararg bits: Int): EffectLine {
        return EffectLine(bits)
    }

    fun assertEffectAttributesSet(vararg lines: EffectLine): TerminalTestCase {
        assertEquals(lines.size, mTerminal.getScreen().mScreenRows)
        for (i in lines.indices) {
            val line = lines[i].styles
            for (j in line.indices) {
                val effectsAtCell = TextStyle.decodeEffect(getStyleAt(i, j))
                val attributes = line[j]
                if ((effectsAtCell and attributes) != attributes) fail(
                    "Line=" + i + ", column=" + j + ", expected "
                        + describeStyle(attributes) + " set, was " + describeStyle(effectsAtCell)
                )
            }
        }
        return this
    }

    fun assertForegroundIndices(vararg lines: EffectLine): TerminalTestCase {
        assertEquals(lines.size, mTerminal.getScreen().mScreenRows)
        for (i in lines.indices) {
            val line = lines[i].styles
            for (j in line.indices) {
                val actualColor = TextStyle.decodeForeColor(getStyleAt(i, j))
                val expectedColor = line[j]
                if (actualColor != expectedColor) fail(
                    "Line=" + i + ", column=" + j + ", expected color "
                        + Integer.toHexString(expectedColor) + " set, was " + Integer.toHexString(actualColor)
                )
            }
        }
        return this
    }

    private fun describeStyle(styleBits: Int): String {
        return "'" + (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_BLINK) != 0) ":BLINK:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_BOLD) != 0) ":BOLD:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_INVERSE) != 0) ":INVERSE:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) != 0) ":INVISIBLE:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0) ":ITALIC:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_PROTECTED) != 0) ":PROTECTED:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0) ":STRIKETHROUGH:" else "") +
            (if ((styleBits and TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0) ":UNDERLINE:" else "") + "'"
    }

    fun assertForegroundColorAt(externalRow: Int, column: Int, color: Int) {
        val style = mTerminal.getScreen().mLines[mTerminal.getScreen().externalToInternalRow(externalRow)]!!.getStyle(column)
        assertEquals(color, TextStyle.decodeForeColor(style))
    }

    fun assertBackgroundColorAt(externalRow: Int, column: Int, color: Int) {
        val style = mTerminal.getScreen().mLines[mTerminal.getScreen().externalToInternalRow(externalRow)]!!.getStyle(column)
        assertEquals(color, TextStyle.decodeBackColor(style))
    }

    fun assertColor(colorIndex: Int, expected: Int): TerminalTestCase {
        val actual = mTerminal.mColors.mCurrentColors[colorIndex]
        if (expected != actual) {
            fail("Color index=" + colorIndex + ", expected=" + Integer.toHexString(expected) + ", was=" + Integer.toHexString(actual))
        }
        return this
    }
}
