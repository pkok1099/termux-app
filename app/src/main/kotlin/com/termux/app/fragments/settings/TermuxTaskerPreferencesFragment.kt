package com.termux.app.fragments.settings

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences

@Keep
class TermuxTaskerPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        val preferenceManager = preferenceManager
        preferenceManager.preferenceDataStore = TermuxTaskerPreferencesDataStore.getInstance(context)

        setPreferencesFromResource(R.xml.termux_tasker_preferences, rootKey)
    }

}

class TermuxTaskerPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mPreferences: TermuxTaskerAppSharedPreferences?

    init {
        mPreferences = TermuxTaskerAppSharedPreferences.build(context, true)
    }

    companion object {
        private var mInstance: TermuxTaskerPreferencesDataStore? = null

        @Synchronized
        fun getInstance(context: Context): TermuxTaskerPreferencesDataStore {
            if (mInstance == null) {
                mInstance = TermuxTaskerPreferencesDataStore(context)
            }
            return mInstance!!
        }
    }

}
