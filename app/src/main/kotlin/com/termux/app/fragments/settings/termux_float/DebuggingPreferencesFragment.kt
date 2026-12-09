package com.termux.app.fragments.settings.termux_float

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
import com.termux.app.fragments.settings.termux.DebuggingPreferencesFragment
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences

@Keep
class DebuggingPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = DebuggingPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_float_debugging_preferences, rootKey)

        configureLoggingPreferences(context)
    }

    private fun configureLoggingPreferences(context: Context) {
        val loggingCategory = findPreference<PreferenceCategory>("logging") ?: return

        val logLevelListPreference = findPreference<ListPreference>("log_level")
        if (logLevelListPreference != null) {
            val preferences = TermuxFloatAppSharedPreferences.build(context, true) ?: return

            DebuggingPreferencesFragment
                .setLogLevelListPreferenceData(logLevelListPreference, context, preferences.getLogLevel(true))
            loggingCategory.addPreference(logLevelListPreference)
        }
    }
}

class DebuggingPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mContext: Context
    private val mPreferences: TermuxFloatAppSharedPreferences?

    init {
        mContext = context
        mPreferences = TermuxFloatAppSharedPreferences.build(context, true)
    }

    override fun getString(key: String?, @Nullable defValue: String?): String? {
        if (mPreferences == null) return null
        if (key == null) return null

        return when (key) {
            "log_level" -> java.lang.String.valueOf(mPreferences.getLogLevel(true))
            else -> null
        }
    }

    override fun putString(key: String?, value: String?) {
        if (mPreferences == null) return
        if (key == null) return

        when (key) {
            "log_level" -> {
                if (value != null) {
                    mPreferences.setLogLevel(mContext, Integer.parseInt(value), true)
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
                mPreferences.setTerminalViewKeyLoggingEnabled(value, true)
            else -> {}
        }
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (mPreferences == null) return false
        return when (key) {
            "terminal_view_key_logging_enabled" -> mPreferences.isTerminalViewKeyLoggingEnabled(true)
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
