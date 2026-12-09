package com.termux.app.fragments.settings

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences

@Keep
class TermuxFloatPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TermuxFloatPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_float_preferences, rootKey)
    }

}

class TermuxFloatPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxFloatAppSharedPreferences?

    init {
        mPreferences = TermuxFloatAppSharedPreferences.build(context, true)
    }

    companion object {
        private var mInstance: TermuxFloatPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TermuxFloatPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TermuxFloatPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
