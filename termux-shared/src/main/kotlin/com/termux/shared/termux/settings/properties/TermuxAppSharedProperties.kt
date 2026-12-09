package com.termux.shared.termux.settings.properties

import android.content.Context

import com.termux.shared.termux.TermuxConstants

class TermuxAppSharedProperties private constructor(context: Context) : TermuxSharedProperties(
    context, TermuxConstants.TERMUX_APP_NAME,
    TermuxConstants.TERMUX_PROPERTIES_FILE_PATHS_LIST, TermuxPropertyConstants.TERMUX_APP_PROPERTIES_LIST,
    TermuxSharedProperties.SharedPropertiesParserClient()
) {

    companion object {

        private var properties: TermuxAppSharedProperties? = null

        /**
         * Initialize the [properties] and load properties from disk.
         *
         * @param context The [Context] for operations.
         * @return Returns the [TermuxAppSharedProperties].
         */
        fun init(context: Context): TermuxAppSharedProperties {
            var properties = properties
            if (properties == null) {
                properties = TermuxAppSharedProperties(context)
                TermuxAppSharedProperties.properties = properties
            }

            return properties
        }

        /**
         * Get the [properties].
         *
         * @return Returns the [TermuxAppSharedProperties].
         */
        fun getProperties(): TermuxAppSharedProperties? {
            return properties
        }
    }

}
