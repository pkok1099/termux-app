package com.termux.shared.termux.extrakeys

import com.google.android.material.button.MaterialButton

/** The [Class] that maintains a state of a [SpecialButton] */
class SpecialButtonState(extraKeysView: ExtraKeysView) {

    /** If special button has been created for the [ExtraKeysView]. */
    @JvmField
    internal var isCreated = false

    /** If special button is active. */
    @JvmField
    internal var isActive = false

    /** If special button is locked due to long hold on it and should not be deactivated if its
     * state is read. */
    @JvmField
    internal var isLocked = false

    internal var buttons: MutableList<MaterialButton> = ArrayList()

    internal var mExtraKeysView: ExtraKeysView = extraKeysView

    /** Set [isCreated]. */
    fun setIsCreated(value: Boolean) {
        isCreated = value
    }

    /** Set [isActive]. */
    fun setIsActive(value: Boolean) {
        isActive = value
        for (button in buttons) {
            button.setTextColor(if (value) mExtraKeysView.getButtonActiveTextColor() else mExtraKeysView.getButtonTextColor())
        }
    }

    /** Set [isLocked]. */
    fun setIsLocked(value: Boolean) {
        isLocked = value
    }

}
