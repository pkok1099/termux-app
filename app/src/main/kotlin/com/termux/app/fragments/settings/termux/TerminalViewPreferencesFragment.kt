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
class TerminalViewPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TerminalViewPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_terminal_view_preferences, rootKey)
    }

}

class TerminalViewPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxAppSharedPreferences?

    init {
        mPreferences = TermuxAppSharedPreferences.build(context, true)
    }

    override fun putBoolean(key: String?, value: Boolean) {
        if (mPreferences == null) return
        if (key == null) return

        when (key) {
            "terminal_margin_adjustment" ->
                mPreferences.setTerminalMarginAdjustment(value)
            else -> {}
        }
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (mPreferences == null) return false

        return when (key) {
            "terminal_margin_adjustment" -> mPreferences.isTerminalMarginAdjustmentEnabled()
            else -> false
        }
    }

    companion object {
        private var mInstance: TerminalViewPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TerminalViewPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TerminalViewPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
