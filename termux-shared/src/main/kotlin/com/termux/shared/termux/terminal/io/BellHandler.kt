package com.termux.shared.termux.terminal.io

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator

import com.termux.shared.logger.Logger

class BellHandler private constructor(vibrator: Vibrator?) {

    private val handler = Handler(Looper.getMainLooper())
    private var lastBell: Long = 0
    private val bellRunnable: Runnable = Runnable {
        if (vibrator != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(DURATION, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vibrator.vibrate(DURATION)
                }
            } catch (e: Exception) {
                // Issue on samsung devices on android 8
                // java.lang.NullPointerException: Attempt to read from field 'android.os.VibrationEffect com.android.server.VibratorService$Vibration.mEffect' on a null object reference
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to run vibrator", e)
            }
        }
    }

    @Synchronized
    fun doBell() {
        val now = now()
        val timeSinceLastBell = now - lastBell

        if (timeSinceLastBell < 0) {
            // there is a next bell pending; don't schedule another one
        } else if (timeSinceLastBell < MIN_PAUSE) {
            // there was a bell recently, schedule the next one
            handler.postDelayed(bellRunnable, MIN_PAUSE - timeSinceLastBell)
            lastBell += MIN_PAUSE
        } else {
            // the last bell was long ago, do it now
            bellRunnable.run()
            lastBell = now
        }
    }

    private fun now(): Long {
        return SystemClock.uptimeMillis()
    }

    companion object {

        private var instance: BellHandler? = null
        private val lock = Any()

        private const val LOG_TAG = "BellHandler"

        fun getInstance(context: Context): BellHandler {
            instance?.let { return it }
            synchronized(lock) {
                var handler = instance
                if (handler == null) {
                    handler = BellHandler(context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator?)
                    instance = handler
                }
                return handler
            }
        }

        private const val DURATION = 50L
        private const val MIN_PAUSE = 3 * DURATION
    }

}
