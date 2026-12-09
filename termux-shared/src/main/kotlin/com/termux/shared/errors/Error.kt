package com.termux.shared.errors

import android.content.Context

import com.termux.shared.logger.Logger
import com.termux.shared.markdown.MarkdownUtils

import java.io.Serializable
import java.util.Collections

class Error : Serializable {

    /** The optional error label. */
    private var label: String? = null
    /** The error type. */
    private var type: String = Errno.TYPE
    /** The error code. */
    private var code: Int = Errno.ERRNO_SUCCESS.code
    /** The error message. */
    private var message: String? = null
    /** The error exceptions. */
    private var throwablesList: List<Throwable> = ArrayList()

    constructor() {
        initError(null, null, null, null)
    }

    constructor(type: String?, code: Int?, message: String?, throwablesList: List<Throwable>?) {
        initError(type, code, message, throwablesList)
    }

    constructor(type: String?, code: Int?, message: String?, throwable: Throwable?) {
        initError(type, code, message, throwable?.let { Collections.singletonList(it) })
    }

    constructor(type: String?, code: Int?, message: String?) {
        initError(type, code, message, null)
    }

    constructor(code: Int?, message: String?, throwablesList: List<Throwable>?) {
        initError(null, code, message, throwablesList)
    }

    constructor(code: Int?, message: String?, throwable: Throwable?) {
        initError(null, code, message, throwable?.let { Collections.singletonList(it) })
    }

    constructor(code: Int?, message: String?) {
        initError(null, code, message, null)
    }

    constructor(message: String?, throwable: Throwable?) {
        initError(null, null, message, throwable?.let { Collections.singletonList(it) })
    }

    constructor(message: String?, throwablesList: List<Throwable>?) {
        initError(null, null, message, throwablesList)
    }

    constructor(message: String?) {
        initError(null, null, message, null)
    }

    private fun initError(type: String?, code: Int?, message: String?, throwablesList: List<Throwable>?) {
        this.type = if (!type.isNullOrEmpty()) {
            type
        } else {
            Errno.TYPE
        }

        this.code = if (code != null && code > Errno.ERRNO_SUCCESS.code) {
            code
        } else {
            Errno.ERRNO_SUCCESS.code
        }

        this.message = message

        if (throwablesList != null)
            this.throwablesList = throwablesList
    }

    fun setLabel(label: String?): Error {
        this.label = label
        return this
    }

    fun getLabel(): String? {
        return label
    }

    fun getType(): String {
        return type
    }

    fun getCode(): Int {
        return code
    }

    fun getMessage(): String? {
        return message
    }

    fun prependMessage(message: String?) {
        if (message != null && isStateFailed())
            this.message = message + this.message
    }

    fun appendMessage(message: String?) {
        if (message != null && isStateFailed())
            this.message = this.message + message
    }

    fun getThrowablesList(): List<Throwable> {
        return Collections.unmodifiableList(throwablesList)
    }

    private fun asThrowableList(throwable: Throwable?): List<Throwable> {
        @Suppress("UNCHECKED_CAST")
        return Collections.singletonList(throwable) as List<Throwable>
    }

    @Synchronized
    fun setStateFailed(error: Error): Boolean {
        return setStateFailed(error.type, error.code, error.message, null)
    }

    @Synchronized
    fun setStateFailed(error: Error, throwable: Throwable?): Boolean {
        return setStateFailed(error.type, error.code, error.message, asThrowableList(throwable))
    }

    @Synchronized
    fun setStateFailed(error: Error, throwablesList: List<Throwable>?): Boolean {
        return setStateFailed(error.type, error.code, error.message, throwablesList)
    }

    @Synchronized
    fun setStateFailed(code: Int, message: String?): Boolean {
        return setStateFailed(type, code, message, null)
    }

    @Synchronized
    fun setStateFailed(code: Int, message: String?, throwable: Throwable?): Boolean {
        return setStateFailed(type, code, message, asThrowableList(throwable))
    }

    @Synchronized
    fun setStateFailed(code: Int, message: String?, throwablesList: List<Throwable>?): Boolean {
        return setStateFailed(type, code, message, throwablesList)
    }

    @Synchronized
    fun setStateFailed(type: String?, code: Int, message: String?, throwablesList: List<Throwable>?): Boolean {
        this.message = message
        if (throwablesList != null)
            this.throwablesList = throwablesList

        if (!type.isNullOrEmpty())
            this.type = type

        return if (code > Errno.ERRNO_SUCCESS.code) {
            this.code = code
            true
        } else {
            Logger.logWarn(LOG_TAG, "Ignoring invalid error code value \"$code\". Force setting it to RESULT_CODE_FAILED \"${Errno.ERRNO_FAILED.code}\"")
            this.code = Errno.ERRNO_FAILED.code
            false
        }
    }

    fun isStateFailed(): Boolean {
        return code > Errno.ERRNO_SUCCESS.code
    }

    override fun toString(): String {
        return getErrorLogString(this)
    }

    fun logErrorAndShowToast(context: Context?, logTag: String?) {
        Logger.logErrorExtended(logTag, getErrorLogString())
        Logger.showToast(context, getMinimalErrorLogString(), true)
    }

    fun getErrorLogString(): String {
        val logString = StringBuilder()

        logString.append(getCodeString())
        logString.append("\n").append(getTypeAndMessageLogString())
        if (throwablesList.isNotEmpty())
            logString.append("\n").append(geStackTracesLogString())

        return logString.toString()
    }

    fun getMinimalErrorLogString(): String {
        val logString = StringBuilder()

        logString.append(getCodeString())
        logString.append(getTypeAndMessageLogString())

        return logString.toString()
    }

    fun getMinimalErrorString(): String {
        val logString = StringBuilder()

        logString.append("(").append(code).append(") ")
        logString.append(type).append(": ").append(message)

        return logString.toString()
    }

    fun getErrorMarkdownString(): String {
        val markdownString = StringBuilder()

        markdownString.append(MarkdownUtils.getSingleLineMarkdownStringEntry("Error Code", code, "-"))
        markdownString.append("\n").append(
            MarkdownUtils.getMultiLineMarkdownStringEntry(
                if (Errno.TYPE == type) "Error Message" else "Error Message ($type)", message, "-"
            )
        )
        if (throwablesList.isNotEmpty())
            markdownString.append("\n\n").append(geStackTracesMarkdownString())

        return markdownString.toString()
    }

    fun getCodeString(): String {
        return Logger.getSingleLineLogStringEntry("Error Code", code, "-")
    }

    fun getTypeAndMessageLogString(): String {
        return Logger.getMultiLineLogStringEntry(if (Errno.TYPE == type) "Error Message" else "Error Message ($type)", message, "-")
    }

    fun geStackTracesLogString(): String {
        return Logger.getStackTracesString("StackTraces:", Logger.getStackTracesStringArray(throwablesList))
    }

    fun geStackTracesMarkdownString(): String {
        return Logger.getStackTracesMarkdownString("StackTraces", Logger.getStackTracesStringArray(throwablesList))
    }

    companion object {

        private const val LOG_TAG = "Error"

        /**
         * Log the [Error] and show a toast for the minimal [String] for the [Error].
         *
         * @param context The [Context] for operations.
         * @param logTag The log tag to use for logging.
         * @param error The [Error] to convert.
         */
        fun logErrorAndShowToast(context: Context?, logTag: String?, error: Error?) {
            if (error == null) return
            error.logErrorAndShowToast(context, logTag)
        }

        /**
         * Get a log friendly [String] for [Error] error parameters.
         *
         * @param error The [Error] to convert.
         * @return Returns the log friendly [String].
         */
        fun getErrorLogString(error: Error?): String {
            if (error == null) return "null"
            return error.getErrorLogString()
        }

        /**
         * Get a minimal log friendly [String] for [Error] error parameters.
         *
         * @param error The [Error] to convert.
         * @return Returns the log friendly [String].
         */
        fun getMinimalErrorLogString(error: Error?): String {
            if (error == null) return "null"
            return error.getMinimalErrorLogString()
        }

        /**
         * Get a minimal [String] for [Error] error parameters.
         *
         * @param error The [Error] to convert.
         * @return Returns the [String].
         */
        fun getMinimalErrorString(error: Error?): String {
            if (error == null) return "null"
            return error.getMinimalErrorString()
        }

        /**
         * Get a markdown [String] for [Error].
         *
         * @param error The [Error] to convert.
         * @return Returns the markdown [String].
         */
        fun getErrorMarkdownString(error: Error?): String {
            if (error == null) return "null"
            return error.getErrorMarkdownString()
        }
    }

}
