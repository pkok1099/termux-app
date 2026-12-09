package com.termux.app.fragments.settings.termux

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences

@Keep
class TerminalIOPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TerminalIOPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_terminal_io_preferences, rootKey)
    }

}

class TerminalIOPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxAppSharedPreferences?

    init {
        mPreferences = TermuxAppSharedPreferences.build(context, true)
    }

    override fun putBoolean(key: String?, value: Boolean) {
        if (mPreferences == null) return
        if (key == null) return

        when (key) {
            "soft_keyboard_enabled" ->
                mPreferences.setSoftKeyboardEnabled(value)
            "soft_keyboard_enabled_only_if_no_hardware" ->
                mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(value)
            else -> {}
        }
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (mPreferences == null) return false

        return when (key) {
            "soft_keyboard_enabled" -> mPreferences.isSoftKeyboardEnabled()
            "soft_keyboard_enabled_only_if_no_hardware" -> mPreferences.isSoftKeyboardEnabledOnlyIfNoHardware()
            else -> false
        }
    }

    companion object {
        private var mInstance: TerminalIOPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TerminalIOPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TerminalIOPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
