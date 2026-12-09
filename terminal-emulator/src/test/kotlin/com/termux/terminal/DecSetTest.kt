package com.termux.terminal

/**
 *
 * ```
 * "CSI ? Pm h", DEC Private Mode Set (DECSET)
 * ```
 *
 * and
 *
 * ```
 * "CSI ? Pm l", DEC Private Mode Reset (DECRST)
 * ```
 *
 * controls various aspects of the terminal
 */
class DecSetTest : TerminalTestCase() {

    /** DECSET 25, DECTCEM, controls visibility of the cursor. */
    fun testEnableDisableCursor() {
        withTerminalSized(3, 3)
        assertTrue("Initially the cursor should be enabled", mTerminal.isCursorEnabled())
        enterString("\u001B[?25l") // Disable Cursor (DECTCEM).
        assertFalse(mTerminal.isCursorEnabled())
        enterString("\u001B[?25h") // Enable Cursor (DECTCEM).
        assertTrue(mTerminal.isCursorEnabled())

        enterString("\u001B[?25l") // Disable Cursor (DECTCEM), again.
        assertFalse(mTerminal.isCursorEnabled())
        mTerminal.reset()
        assertTrue("Resetting the terminal should enable the cursor", mTerminal.isCursorEnabled())

        enterString("\u001B[?25l")
        assertFalse(mTerminal.isCursorEnabled())
        enterString("\u001Bc") // RIS resetting should enabled cursor.
        assertTrue(mTerminal.isCursorEnabled())
    }

    /** DECSET 2004, controls bracketed paste mode. */
    fun testBracketedPasteMode() {
        withTerminalSized(3, 3)

        mTerminal.paste("a")
        assertEquals("Pasting 'a' should output 'a' when bracketed paste mode is disabled", "a", mOutput.getOutputAndClear())

        enterString("\u001B[?2004h") // Enable bracketed paste mode.
        mTerminal.paste("a")
        assertEquals("Pasting when in bracketed paste mode should be bracketed", "\u001B[200~a\u001B[201~", mOutput.getOutputAndClear())

        enterString("\u001B[?2004l") // Disable bracketed paste mode.
        mTerminal.paste("a")
        assertEquals("Pasting 'a' should output 'a' when bracketed paste mode is disabled", "a", mOutput.getOutputAndClear())

        enterString("\u001B[?2004h") // Enable bracketed paste mode, again.
        mTerminal.paste("a")
        assertEquals("Pasting when in bracketed paste mode again should be bracketed", "\u001B[200~a\u001B[201~", mOutput.getOutputAndClear())

        mTerminal.paste("\u001Bab\u001Bcd\u001B")
        assertEquals("Pasting an escape character should not input it", "\u001B[200~abcd\u001B[201~", mOutput.getOutputAndClear())
        mTerminal.paste("\u0081ab\u0081cd\u009F")
        assertEquals("Pasting C1 control codes should not input it", "\u001B[200~abcd\u001B[201~", mOutput.getOutputAndClear())

        mTerminal.reset()
        mTerminal.paste("a")
        assertEquals("Terminal reset() should disable bracketed paste mode", "a", mOutput.getOutputAndClear())
    }

    /** DECSET 7, DECAWM, controls wraparound mode. */
    fun testWrapAroundMode() {
        // Default with wraparound:
        withTerminalSized(3, 3).enterString("abcd").assertLinesAre("abc", "d  ", "   ")
        // With wraparound disabled:
        withTerminalSized(3, 3).enterString("\u001B[?7labcd").assertLinesAre("abd", "   ", "   ")
        enterString("efg").assertLinesAre("abg", "   ", "   ")
        // Re-enabling wraparound:
        enterString("\u001B[?7hhij").assertLinesAre("abh", "ij ", "   ")
    }
}
