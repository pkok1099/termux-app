package com.termux.terminal

import android.util.Log
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter

object Logger {

    fun logError(client: TerminalSessionClient?, logTag: String, message: String?) {
        if (client != null)
            client.logError(logTag, message)
        else
            Log.e(logTag, message ?: "null")
    }

    fun logWarn(client: TerminalSessionClient?, logTag: String, message: String?) {
        if (client != null)
            client.logWarn(logTag, message)
        else
            Log.w(logTag, message ?: "null")
    }

    fun logInfo(client: TerminalSessionClient?, logTag: String, message: String?) {
        if (client != null)
            client.logInfo(logTag, message)
        else
            Log.i(logTag, message ?: "null")
    }

    fun logDebug(client: TerminalSessionClient?, logTag: String, message: String?) {
        if (client != null)
            client.logDebug(logTag, message)
        else
            Log.d(logTag, message ?: "null")
    }

    fun logVerbose(client: TerminalSessionClient?, logTag: String, message: String?) {
        if (client != null)
            client.logVerbose(logTag, message)
        else
            Log.v(logTag, message ?: "null")
    }

    fun logStackTraceWithMessage(client: TerminalSessionClient?, tag: String, message: String?, throwable: Throwable?) {
        logError(client, tag, getMessageAndStackTraceString(message, throwable))
    }

    fun getMessageAndStackTraceString(message: String?, throwable: Throwable?): String? {
        if (message == null && throwable == null)
            return null
        else if (message != null && throwable != null)
            return "$message:\n${getStackTraceString(throwable)}"
        else if (throwable == null)
            return message
        else
            return getStackTraceString(throwable)
    }

    fun getStackTraceString(throwable: Throwable?): String? {
        if (throwable == null) return null

        var stackTraceString: String? = null

        try {
            StringWriter().use { errors ->
                PrintWriter(errors).use { pw ->
                    throwable.printStackTrace(pw)
                }
                stackTraceString = errors.toString()
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }

        return stackTraceString
    }
}
