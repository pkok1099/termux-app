package com.termux.app.terminal

import android.app.Service
import com.termux.app.TermuxService
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase
import com.termux.terminal.TerminalSession

/** The TerminalSessionClient implementation that may require a [Service] for its interface methods. */
class TermuxTerminalSessionServiceClient(private val mService: TermuxService) : TermuxTerminalSessionClientBase() {

    companion object {

        private const val LOG_TAG = "TermuxTerminalSessionServiceClient"
    }

    override fun setTerminalShellPid(terminalSession: TerminalSession, pid: Int) {
        val termuxSession = mService.getTermuxSessionForTerminalSession(terminalSession)
        if (termuxSession != null)
            termuxSession.getExecutionCommand().mPid = pid
    }

}
