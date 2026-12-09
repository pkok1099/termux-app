package com.termux.shared.termux.extrakeys

import java.util.HashMap

/** The [Class] that implements special buttons for [ExtraKeysView]. */
class SpecialButton(
    /** The special button key. */
    private val key: String
) {

    init {
        map[key] = this
    }

    /** Get [key] for this [SpecialButton]. */
    fun getKey(): String {
        return key
    }

    override fun toString(): String {
        return key
    }

    companion object {

        private val map = HashMap<String, SpecialButton>()

        val CTRL = SpecialButton("CTRL")
        val ALT = SpecialButton("ALT")
        val SHIFT = SpecialButton("SHIFT")
        val FN = SpecialButton("FN")

        /**
         * Get the [SpecialButton] for `key`.
         *
         * @param key The unique key name for the special button.
         */
        fun valueOf(key: String?): SpecialButton? {
            return map[key]
        }
    }

}
