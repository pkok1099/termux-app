package com.termux.shared.settings.preferences

import android.content.Context
import android.content.SharedPreferences

/** A class that holds [SharedPreferences] objects for apps. */
open class AppSharedPreferences protected constructor(
    /** The [Context] for operations. */
    protected val mContext: Context,
    /** The [SharedPreferences] that ideally should be created with [SharedPreferenceUtils.getPrivateSharedPreferences]. */
    protected val mSharedPreferences: SharedPreferences?,
    /** The [SharedPreferences]that ideally should be created with [SharedPreferenceUtils.getPrivateAndMultiProcessSharedPreferences]. */
    protected val mMultiProcessSharedPreferences: SharedPreferences?
) {

    protected constructor(context: Context, sharedPreferences: SharedPreferences?) :
        this(context, sharedPreferences, null)

    /** Get [mContext]. */
    fun getContext(): Context {
        return mContext
    }

    /** Get [mSharedPreferences]. */
    fun getSharedPreferences(): SharedPreferences? {
        return mSharedPreferences
    }

    /** Get [mMultiProcessSharedPreferences]. */
    fun getMultiProcessSharedPreferences(): SharedPreferences? {
        return mMultiProcessSharedPreferences
    }

}
