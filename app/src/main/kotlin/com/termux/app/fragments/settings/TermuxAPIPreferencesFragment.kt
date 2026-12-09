package com.termux.app.fragments.settings

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences

@Keep
class TermuxAPIPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TermuxAPIPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_api_preferences, rootKey)
    }

}

class TermuxAPIPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxAPIAppSharedPreferences?

    init {
        mPreferences = TermuxAPIAppSharedPreferences.build(context, true)
    }

    companion object {
        private var mInstance: TermuxAPIPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TermuxAPIPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TermuxAPIPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
