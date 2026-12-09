package com.termux.shared.models

import android.graphics.Color
import android.graphics.Typeface

import androidx.annotation.Keep

import com.termux.shared.data.DataUtils

import java.io.Serializable

/**
 * An object that stored info for [com.termux.shared.activities.TextIOActivity].
 * Max text limit is 95KB to prevent TransactionTooLargeException as per
 * [DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES]. Larger size can be supported for in-app
 * transactions by storing [TextIOInfo] as a serialized object in a file like
 * [com.termux.shared.activities.ReportActivity] does.
 */
class TextIOInfo(action: String, sender: String) : Serializable {

    companion object {
        /**
         * Explicitly define `serialVersionUID` to prevent exceptions on deserialization.
         *
         * Like when calling `Bundle.getSerializable()` on Android.
         * `android.os.BadParcelableException: Parcelable encountered IOException reading a Serializable object` (name = <class_name>)
         * `java.io.InvalidClassException: <class_name>; local class incompatible`
         *
         * The `@Keep` annotation is necessary to prevent the field from being removed by proguard when
         * app is compiled, even if its kept during library compilation.
         *
         * **See Also:**
         * - https://docs.oracle.com/javase/8/docs/platform/serialization/spec/version.html#a6678
         * - https://docs.oracle.com/javase/8/docs/platform/serialization/spec/class.html#a4100
         */
        @Keep
        private const val serialVersionUID = 1L

        const val GENERAL_DATA_SIZE_LIMIT_IN_BYTES = 1000
        const val LABEL_SIZE_LIMIT_IN_BYTES = 4000
        const val TEXT_SIZE_LIMIT_IN_BYTES = 100000 - GENERAL_DATA_SIZE_LIMIT_IN_BYTES - LABEL_SIZE_LIMIT_IN_BYTES // < 100KB
    }

    /** The action for which [com.termux.shared.activities.TextIOActivity] will be started. */
    private val mAction: String = action
    /** The internal app component that is will start the [com.termux.shared.activities.TextIOActivity]. */
    private val mSender: String = sender

    /** The activity title. */
    private var mTitle: String? = null

    /** If back button should be shown in [android.app.ActionBar]. */
    private var mShowBackButtonInActionBar: Boolean = false

    /** If label is enabled. */
    private var mLabelEnabled: Boolean = false
    /**
     * The label of text input set in [android.widget.TextView] that can be updated by user.
     * Max allowed length is [LABEL_SIZE_LIMIT_IN_BYTES].
     */
    private var mLabel: String? = null
    /** The text size of label. Defaults to 14sp. */
    private var mLabelSize: Int = 14
    /** The text color of label. Defaults to [Color.BLACK]. */
    private var mLabelColor: Int = Color.BLACK
    /** The [Typeface] family  of label. Defaults to "sans-serif". */
    private var mLabelTypeFaceFamily: String? = "sans-serif"
    /** The [Typeface] style  of label. Defaults to [Typeface.BOLD]. */
    private var mLabelTypeFaceStyle: Int = Typeface.BOLD

    /**
     * The text of text input set in [android.widget.EditText] that can be updated by user.
     * Max allowed length is [TEXT_SIZE_LIMIT_IN_BYTES].
     */
    private var mText: String? = null
    /** The text size for text. Defaults to 12sp. */
    private var mTextSize: Int = 12
    /** The text size for text. Defaults to [TEXT_SIZE_LIMIT_IN_BYTES]. */
    private var mTextLengthLimit: Int = TEXT_SIZE_LIMIT_IN_BYTES
    /** The text color of text. Defaults to [Color.BLACK]. */
    private var mTextColor: Int = Color.BLACK
    /** The [Typeface] family for text. Defaults to "sans-serif". */
    private var mTextTypeFaceFamily: String? = "sans-serif"
    /** The [Typeface] style for text. Defaults to [Typeface.NORMAL]. */
    private var mTextTypeFaceStyle: Int = Typeface.NORMAL
    /** If horizontal scrolling should be enabled for text. */
    private var mTextHorizontallyScrolling: Boolean = false
    /** If character usage should be enabled for text. */
    private var mShowTextCharacterUsage: Boolean = false
    /** If editing text should be disabled so that text acts like its in a [android.widget.TextView]. */
    private var mEditingTextDisabled: Boolean = false

    fun getAction(): String {
        return mAction
    }

    fun getSender(): String {
        return mSender
    }

    fun getTitle(): String? {
        return mTitle
    }

    fun setTitle(title: String?) {
        mTitle = title
    }

    fun shouldShowBackButtonInActionBar(): Boolean {
        return mShowBackButtonInActionBar
    }

    fun setShowBackButtonInActionBar(showBackButtonInActionBar: Boolean) {
        mShowBackButtonInActionBar = showBackButtonInActionBar
    }

    fun isLabelEnabled(): Boolean {
        return mLabelEnabled
    }

    fun setLabelEnabled(labelEnabled: Boolean) {
        mLabelEnabled = labelEnabled
    }

    fun getLabel(): String? {
        return mLabel
    }

    fun setLabel(label: String?) {
        mLabel = DataUtils.getTruncatedCommandOutput(label, LABEL_SIZE_LIMIT_IN_BYTES, true, false, false)
    }

    fun getLabelSize(): Int {
        return mLabelSize
    }

    fun setLabelSize(labelSize: Int) {
        if (labelSize > 0)
            mLabelSize = labelSize
    }

    fun getLabelColor(): Int {
        return mLabelColor
    }

    fun setLabelColor(labelColor: Int) {
        mLabelColor = labelColor
    }

    fun getLabelTypeFaceFamily(): String? {
        return mLabelTypeFaceFamily
    }

    fun setLabelTypeFaceFamily(labelTypeFaceFamily: String?) {
        mLabelTypeFaceFamily = labelTypeFaceFamily
    }

    fun getLabelTypeFaceStyle(): Int {
        return mLabelTypeFaceStyle
    }

    fun setLabelTypeFaceStyle(labelTypeFaceStyle: Int) {
        mLabelTypeFaceStyle = labelTypeFaceStyle
    }

    fun getText(): String? {
        return mText
    }

    fun setText(text: String?) {
        mText = DataUtils.getTruncatedCommandOutput(text, TEXT_SIZE_LIMIT_IN_BYTES, true, false, false)
    }

    fun getTextSize(): Int {
        return mTextSize
    }

    fun setTextSize(textSize: Int) {
        if (textSize > 0)
            mTextSize = textSize
    }

    fun getTextLengthLimit(): Int {
        return mTextLengthLimit
    }

    fun setTextLengthLimit(textLengthLimit: Int) {
        if (textLengthLimit < TEXT_SIZE_LIMIT_IN_BYTES)
            mTextLengthLimit = textLengthLimit
    }

    fun getTextColor(): Int {
        return mTextColor
    }

    fun setTextColor(textColor: Int) {
        mTextColor = textColor
    }

    fun getTextTypeFaceFamily(): String? {
        return mTextTypeFaceFamily
    }

    fun setTextTypeFaceFamily(textTypeFaceFamily: String?) {
        mTextTypeFaceFamily = textTypeFaceFamily
    }

    fun getTextTypeFaceStyle(): Int {
        return mTextTypeFaceStyle
    }

    fun setTextTypeFaceStyle(textTypeFaceStyle: Int) {
        mTextTypeFaceStyle = textTypeFaceStyle
    }

    fun isHorizontallyScrollable(): Boolean {
        return mTextHorizontallyScrolling
    }

    fun setTextHorizontallyScrolling(textHorizontallyScrolling: Boolean) {
        mTextHorizontallyScrolling = textHorizontallyScrolling
    }

    fun shouldShowTextCharacterUsage(): Boolean {
        return mShowTextCharacterUsage
    }

    fun setShowTextCharacterUsage(showTextCharacterUsage: Boolean) {
        mShowTextCharacterUsage = showTextCharacterUsage
    }

    fun isEditingTextDisabled(): Boolean {
        return mEditingTextDisabled
    }

    fun setEditingTextDisabled(editingTextDisabled: Boolean) {
        mEditingTextDisabled = editingTextDisabled
    }

}
