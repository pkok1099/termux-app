package com.termux.app.fragments.settings.termux

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.annotation.Nullable
import androidx.preference.ListPreference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.logger.Logger
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences

@Keep
class DebuggingPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = DebuggingPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_debugging_preferences, rootKey)

        configureLoggingPreferences(context)
    }

    private fun configureLoggingPreferences(context: Context) {
        val loggingCategory = findPreference<PreferenceCategory>("logging") ?: return

        var logLevelListPreference = findPreference<ListPreference>("log_level")
        if (logLevelListPreference != null) {
            val preferences = TermuxAppSharedPreferences.build(context, true) ?: return

            setLogLevelListPreferenceData(logLevelListPreference, context, preferences.getLogLevel())
            loggingCategory.addPreference(logLevelListPreference)
        }
    }

    companion object {
        fun setLogLevelListPreferenceData(logLevelListPreferenceIn: ListPreference?, context: Context, logLevel: Int): ListPreference {
            var logLevelListPreference = logLevelListPreferenceIn
            if (logLevelListPreference == null)
                logLevelListPreference = ListPreference(context)

            val logLevels = Logger.getLogLevelsArray()
            val logLevelLabels = Logger.getLogLevelLabelsArray(context, logLevels, true)

            logLevelListPreference.entryValues = logLevels
            logLevelListPreference.entries = logLevelLabels

            logLevelListPreference.setValue(java.lang.String.valueOf(logLevel))
            logLevelListPreference.setDefaultValue(Logger.DEFAULT_LOG_LEVEL)

            return logLevelListPreference
        }
    }

}

class DebuggingPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mContext: Context
    private val mPreferences: TermuxAppSharedPreferences?

    init {
        mContext = context
        mPreferences = TermuxAppSharedPreferences.build(context, true)
    }

    override fun getString(key: String?, @Nullable defValue: String?): String? {
        if (mPreferences == null) return null
        if (key == null) return null

        return when (key) {
            "log_level" -> java.lang.String.valueOf(mPreferences.getLogLevel())
            else -> null
        }
    }

    override fun putString(key: String?, value: String?) {
        if (mPreferences == null) return
        if (key == null) return

        when (key) {
            "log_level" -> {
                if (value != null) {
                    mPreferences.setLogLevel(mContext, Integer.parseInt(value))
                }
            }
            else -> {}
        }
    }

    override fun putBoolean(key: String?, value: Boolean) {
        if (mPreferences == null) return
        if (key == null) return

        when (key) {
            "terminal_view_key_logging_enabled" ->
                mPreferences.setTerminalViewKeyLoggingEnabled(value)
            "plugin_error_notifications_enabled" ->
                mPreferences.setPluginErrorNotificationsEnabled(value)
            "crash_report_notifications_enabled" ->
                mPreferences.setCrashReportNotificationsEnabled(value)
            else -> {}
        }
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (mPreferences == null) return false
        return when (key) {
            "terminal_view_key_logging_enabled" -> mPreferences.isTerminalViewKeyLoggingEnabled()
            "plugin_error_notifications_enabled" -> mPreferences.arePluginErrorNotificationsEnabled(false)
            "crash_report_notifications_enabled" -> mPreferences.areCrashReportNotificationsEnabled(false)
            else -> false
        }
    }

    companion object {
        private var mInstance: DebuggingPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): DebuggingPreferencesDataStore {
            if (mInstance == null) {
                mInstance = DebuggingPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
