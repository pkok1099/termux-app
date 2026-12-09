package com.termux.shared.shell

import com.termux.shared.file.FileUtils
import com.termux.terminal.TerminalSession

import java.lang.reflect.Field
import java.util.Collections

object ShellUtils {

    /** Get process id of [Process]. */
    fun getPid(p: Process): Int {
        try {
            val f: Field = p.javaClass.getDeclaredField("pid")
            f.isAccessible = true
            try {
                return f.getInt(p)
            } finally {
                f.isAccessible = false
            }
        } catch (e: Throwable) {
            return -1
        }
    }

    /** Setup shell command arguments for the execute. */
    fun setupShellCommandArguments(executable: String, arguments: Array<String>?): Array<String> {
        val result = ArrayList<String>()
        result.add(executable)
        if (arguments != null) Collections.addAll(result, *arguments)
        return result.toTypedArray()
    }

    /** Get basename for executable. */
    fun getExecutableBasename(executable: String?): String? {
        return FileUtils.getFileBasename(executable)
    }

    /** Get transcript for [TerminalSession]. */
    fun getTerminalSessionTranscriptText(terminalSession: TerminalSession?, linesJoined: Boolean, trim: Boolean): String? {
        if (terminalSession == null) return null

        val terminalEmulator = terminalSession.getEmulator() ?: return null

        val terminalBuffer = terminalEmulator.getScreen() ?: return null

        var transcriptText: String? = if (linesJoined)
            terminalBuffer.getTranscriptTextWithFullLinesJoined()
        else
            terminalBuffer.getTranscriptTextWithoutJoinedLines()

        if (transcriptText == null) return null

        if (trim)
            transcriptText = transcriptText.trim()

        return transcriptText
    }

}
