package com.termux.shared.theme

import androidx.appcompat.app.AppCompatDelegate

import com.termux.shared.logger.Logger

/** The modes used by to decide night mode for themes. */
enum class NightMode(private val nightModeName: String, private val mode: Int) {

    /** Night theme should be enabled. */
    TRUE("true", AppCompatDelegate.MODE_NIGHT_YES),

    /** Dark theme should be enabled. */
    FALSE("false", AppCompatDelegate.MODE_NIGHT_NO),

    /**
     * Use night or dark theme depending on system night mode.
     * https://developer.android.com/guide/topics/resources/providing-resources#NightQualifier
     */
    SYSTEM("system", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

    fun getName(): String {
        return nightModeName
    }

    fun getMode(): Int {
        return mode
    }

    companion object {

        /** The current app wide night mode used by various libraries. Defaults to [SYSTEM]. */
        private var APP_NIGHT_MODE: NightMode? = null

        private const val LOG_TAG = "NightMode"

        /** Get [NightMode] for `name` if found, otherwise `null`. */
        fun modeOf(name: String?): NightMode? {
            for (v in NightMode.entries) {
                if (v.nightModeName == name) {
                    return v
                }
            }

            return null
        }

        /** Get [NightMode] for `name` if found, otherwise `def`. */
        fun modeOf(name: String?, def: NightMode): NightMode {
            val nightMode = modeOf(name)
            return nightMode ?: def
        }

        /** Set [APP_NIGHT_MODE]. */
        fun setAppNightMode(name: String?) {
            if (name.isNullOrEmpty()) {
                APP_NIGHT_MODE = SYSTEM
            } else {
                val nightMode = modeOf(name)
                if (nightMode == null) {
                    Logger.logError(LOG_TAG, "Invalid APP_NIGHT_MODE \"$name\"")
                    return
                }
                APP_NIGHT_MODE = nightMode
            }

            Logger.logVerbose(LOG_TAG, "Set APP_NIGHT_MODE to \"${APP_NIGHT_MODE?.getName()}\"")
        }

        /** Get [APP_NIGHT_MODE]. */
        fun getAppNightMode(): NightMode {
            var nightMode = APP_NIGHT_MODE
            if (nightMode == null) {
                nightMode = SYSTEM
                APP_NIGHT_MODE = nightMode
            }

            return nightMode
        }
    }

}
