package com.termux.shared.android

import android.content.Context
import android.provider.Settings

import com.termux.shared.logger.Logger

object SettingsProviderUtils {

    private const val LOG_TAG = "SettingsProviderUtils"

    /** The namespaces for [Settings] provider. */
    enum class SettingNamespace {
        /** The [Settings.Global] namespace */
        GLOBAL,

        /** The [Settings.Secure] namespace */
        SECURE,

        /** The [Settings.System] namespace */
        SYSTEM
    }

    /** The type of values for [Settings] provider. */
    enum class SettingType {
        FLOAT,
        INT,
        LONG,
        STRING,
        URI
    }

    /**
     * Get settings key value from [SettingNamespace] namespace and of [SettingType] type.
     *
     * @param context The [Context] for operations.
     * @param namespace The [SettingNamespace] in which to get key value from.
     * @param type The [SettingType] for the key.
     * @param key The [String] name for key.
     * @param def The [Object] default value for key.
     * @return Returns the key value. This will be `null` if an exception is raised.
     */
    fun getSettingsValue(context: Context, namespace: SettingNamespace,
                         type: SettingType, key: String, def: Any?): Any? {
        try {
            when (namespace) {
                SettingNamespace.GLOBAL -> when (type) {
                    SettingType.FLOAT -> return Settings.Global.getFloat(context.contentResolver, key)
                    SettingType.INT -> return Settings.Global.getInt(context.contentResolver, key)
                    SettingType.LONG -> return Settings.Global.getLong(context.contentResolver, key)
                    SettingType.STRING -> return Settings.Global.getString(context.contentResolver, key)
                    SettingType.URI -> return Settings.Global.getUriFor(key)
                }
                SettingNamespace.SECURE -> when (type) {
                    SettingType.FLOAT -> return Settings.Secure.getFloat(context.contentResolver, key)
                    SettingType.INT -> return Settings.Secure.getInt(context.contentResolver, key)
                    SettingType.LONG -> return Settings.Secure.getLong(context.contentResolver, key)
                    SettingType.STRING -> return Settings.Secure.getString(context.contentResolver, key)
                    SettingType.URI -> return Settings.Secure.getUriFor(key)
                }
                SettingNamespace.SYSTEM -> when (type) {
                    SettingType.FLOAT -> return Settings.System.getFloat(context.contentResolver, key)
                    SettingType.INT -> return Settings.System.getInt(context.contentResolver, key)
                    SettingType.LONG -> return Settings.System.getLong(context.contentResolver, key)
                    SettingType.STRING -> return Settings.System.getString(context.contentResolver, key)
                    SettingType.URI -> return Settings.System.getUriFor(key)
                }
            }
        } catch (e: Settings.SettingNotFoundException) {
            // Ignore
        } catch (e: Exception) {
            Logger.logError(LOG_TAG, "Failed to get \"$key\" key value from settings \"${namespace.name}\" namespace of type \"${type.name}\"")
        }
        return def
    }

}
