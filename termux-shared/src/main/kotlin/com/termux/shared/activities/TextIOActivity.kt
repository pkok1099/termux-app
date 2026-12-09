package com.termux.shared.activities

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.EditText

import androidx.activity.compose.setContent
import androidx.appcompat.app.ActionBar
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

import com.termux.shared.R
import com.termux.shared.compose.PrimaryToolbar
import com.termux.shared.compose.createPrimaryToolbar
import com.termux.shared.interact.ShareUtils
import com.termux.shared.logger.Logger
import com.termux.shared.models.TextIOInfo
import com.termux.shared.view.KeyboardUtils

import java.util.Locale

/**
 * An activity to edit or view text based on config passed as [TextIOInfo].
 *
 * Add Following to `AndroidManifest.xml` to use in an app:
 *
 * ` <activity android:name="com.termux.shared.activities.TextIOActivity" android:theme="@style/Theme.AppCompat.TermuxTextIOActivity" />`
 */
open class TextIOActivity : AppCompatActivity() {

    private var mTextIOText: EditText? = null

    private lateinit var mTextIOInfo: TextIOInfo
    private var mBundle: Bundle? = null

    private val mTextIOInfoState = mutableStateOf<TextIOInfo?>(null)
    private val mTextIOCharacterUsageState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logger.logVerbose(LOG_TAG, "onCreate")

        val toolbar = createPrimaryToolbar(this)
        setSupportActionBar(toolbar)

        setContent {
            Column(Modifier.fillMaxSize()) {
                PrimaryToolbar(toolbar = toolbar)
                TextIOContent(
                    modifier = Modifier.weight(1f),
                    info = mTextIOInfoState.value,
                    characterUsage = mTextIOCharacterUsageState.value,
                    onEditTextCreated = { mTextIOText = it }
                )
            }
        }

        mBundle = null
        val intent = intent
        if (intent != null)
            mBundle = intent.extras
        else if (savedInstanceState != null)
            mBundle = savedInstanceState

        updateUI()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        Logger.logVerbose(LOG_TAG, "onNewIntent")

        // Views must be re-created since different configs for isEditingTextDisabled() and
        // isHorizontallyScrollable() will not work or at least reliably
        finish()
        intent?.let { startActivity(it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun updateUI() {
        val bundle = mBundle
        if (bundle == null) {
            finish()
            return
        }

        mTextIOInfo = bundle.getSerializable(EXTRA_TEXT_IO_INFO_OBJECT) as TextIOInfo?
            ?: run {
                finish()
                return
            }

        val actionBar: ActionBar? = supportActionBar
        if (actionBar != null) {
            if (mTextIOInfo.getTitle() != null)
                actionBar.title = mTextIOInfo.getTitle()
            else
                actionBar.title = "Text Input"

            if (mTextIOInfo.shouldShowBackButtonInActionBar()) {
                actionBar.setDisplayHomeAsUpEnabled(true)
                actionBar.setDisplayShowHomeEnabled(true)
            }
        }

        mTextIOCharacterUsageState.value = if (mTextIOInfo.shouldShowTextCharacterUsage()) {
            String.format(Locale.getDefault(), "%1\$d/%2\$d", mTextIOInfo.getText()?.length ?: 0, mTextIOInfo.getTextLengthLimit())
        } else {
            ""
        }
        mTextIOInfoState.value = mTextIOInfo
    }

    private fun updateTextIOInfoText() {
        mTextIOText?.let { mTextIOInfo.setText(it.text.toString()) }
    }

    private fun updateTextIOTextCharacterUsage(textParam: String?) {
        val text = textParam ?: ""
        mTextIOCharacterUsageState.value =
            String.format(Locale.getDefault(), "%1\$d/%2\$d", text.length, mTextIOInfo.getTextLengthLimit())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        updateTextIOInfoText()
        outState.putSerializable(EXTRA_TEXT_IO_INFO_OBJECT, mTextIOInfo)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val inflater: MenuInflater = menuInflater
        inflater.inflate(R.menu.menu_text_io, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        var text = ""
        mTextIOText?.let { text = it.text.toString() }

        val id = item.itemId
        if (id == android.R.id.home) {
            confirm()
        }
        if (id == R.id.menu_item_cancel) {
            cancel()
        } else if (id == R.id.menu_item_share_text) {
            ShareUtils.shareText(this, mTextIOInfo.getTitle(), text)
        } else if (id == R.id.menu_item_copy_text) {
            ShareUtils.copyTextToClipboard(this, text, null)
        }

        return false
    }

    override fun onBackPressed() {
        confirm()
    }

    /** Confirm current text and send it back to calling [Activity]. */
    private fun confirm() {
        updateTextIOInfoText()
        mTextIOText?.let { KeyboardUtils.hideSoftKeyboard(this, it) }
        setResult(Activity.RESULT_OK, getResultIntent())
        finish()
    }

    /** Cancel current text and notify calling [Activity]. */
    private fun cancel() {
        mTextIOText?.let { KeyboardUtils.hideSoftKeyboard(this, it) }
        setResult(Activity.RESULT_CANCELED, getResultIntent())
        finish()
    }

    private fun getResultIntent(): Intent {
        val intent = Intent()
        val bundle = Bundle()
        bundle.putSerializable(EXTRA_TEXT_IO_INFO_OBJECT, mTextIOInfo)
        intent.putExtras(bundle)
        return intent
    }

    /**
     * Compose replacement for `res/layout/activity_text_io.xml`.
     *
     * The label, separator and character-usage rows are Compose widgets. The editable text stays
     * an [EditText] hosted in an [AndroidView]: the activity relies on View-level behavior that
     * Compose's `BasicTextField` does not offer (setting a `KeyListener`, `setTextIsSelectable`
     * for read-only mode and horizontal scrolling of multiline text).
     */
    @Composable
    private fun TextIOContent(
        modifier: Modifier,
        info: TextIOInfo?,
        characterUsage: String,
        onEditTextCreated: (EditText) -> Unit
    ) {
        if (info == null) return

        Column(modifier.fillMaxWidth()) {
            if (info.isLabelEnabled()) {
                Text(
                    text = info.getLabel() ?: "",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    color = Color(info.getLabelColor()),
                    fontSize = info.getLabelSize().sp,
                    fontFamily = FontFamily(
                        Typeface.create(info.getLabelTypeFaceFamily(), info.getLabelTypeFaceStyle())
                    ),
                    textAlign = TextAlign.Start
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .height(1.dp)
                        .background(Color.DarkGray)
                )
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(4.dp)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> createTextInputView(ctx, info, onEditTextCreated) }
                )
            }

            if (info.shouldShowTextCharacterUsage()) {
                Text(
                    text = characterUsage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                    color = Color.Black,
                    fontSize = 12.sp,
                    textAlign = TextAlign.End
                )
            }
        }
    }

    private fun createTextInputView(
        context: Context,
        info: TextIOInfo,
        onEditTextCreated: (EditText) -> Unit
    ): EditText {
        val editText = EditText(context).apply {
            gravity = Gravity.START or Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO

            // The horizontal scroll view only existed so that long lines could scroll; the edit
            // text scrolls horizontally by itself when the config asks for it.
            setHorizontallyScrolling(info.isHorizontallyScrollable())

            setText(info.getText())
            filters = arrayOf<InputFilter>(InputFilter.LengthFilter(info.getTextLengthLimit()))
            setTextSize(info.getTextSize().toFloat())
            setTextColor(info.getTextColor())
            typeface = Typeface.create(info.getTextTypeFaceFamily(), info.getTextTypeFaceStyle())

            // setTextIsSelectable must be called after changing KeyListener to regain focusability and selectivity
            if (info.isEditingTextDisabled()) {
                isCursorVisible = false
                keyListener = null
                setTextIsSelectable(true)
            }
        }

        if (info.shouldShowTextCharacterUsage()) {
            editText.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(editable: Editable?) {
                    updateTextIOTextCharacterUsage(editable?.toString())
                }
            })
        }

        onEditTextCreated(editText)
        return editText
    }

    companion object {

        private val CLASS_NAME: String? = ReportActivity::class.java.canonicalName
        val EXTRA_TEXT_IO_INFO_OBJECT: String = "$CLASS_NAME.EXTRA_TEXT_IO_INFO_OBJECT"

        private const val LOG_TAG = "TextIOActivity"

        /**
         * Get the [Intent] that can be used to start the [TextIOActivity].
         *
         * @param context The [Context] for operations.
         * @param textIOInfo The [TextIOInfo] containing info for the edit text.
         */
        fun newInstance(context: Context, textIOInfo: TextIOInfo): Intent {
            val intent = Intent(context, TextIOActivity::class.java)
            val bundle = Bundle()
            bundle.putSerializable(EXTRA_TEXT_IO_INFO_OBJECT, textIOInfo)
            intent.putExtras(bundle)
            return intent
        }
    }

}
