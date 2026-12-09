package com.termux.app.fragments.settings

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences

@Keep
class TermuxPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TermuxPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_preferences, rootKey)
    }

}

class TermuxPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxAppSharedPreferences?

    init {
        mPreferences = TermuxAppSharedPreferences.build(context, true)
    }

    companion object {
        private var mInstance: TermuxPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TermuxPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TermuxPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
