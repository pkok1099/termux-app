package com.termux.shared.interact

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.text.util.Linkify
import android.util.TypedValue
import android.widget.TextView

import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

import com.termux.shared.R
import com.termux.shared.logger.Logger

object MessageDialogUtils {

    /**
     * Show a message in a dialog
     *
     * @param context The [Context] to use to start the dialog. An [Activity] [Context]
     *                must be passed, otherwise exceptions will be thrown.
     * @param titleText The title text of the dialog.
     * @param messageText The message text of the dialog.
     * @param onDismiss The [DialogInterface.OnDismissListener] to run when dialog is dismissed.
     */
    fun showMessage(context: Context, titleText: String?, messageText: String?, onDismiss: DialogInterface.OnDismissListener?) {
        showMessage(context, titleText, messageText, null, null, null, null, onDismiss)
    }

    /**
     * Show a message in a dialog
     *
     * @param context The [Context] to use to start the dialog. An [Activity] [Context]
     *                must be passed, otherwise exceptions will be thrown.
     * @param titleText The title text of the dialog.
     * @param messageText The message text of the dialog.
     * @param positiveText The positive button text of the dialog.
     * @param onPositiveButton The [DialogInterface.OnClickListener] to run when positive button
     *                         is pressed.
     * @param negativeText The negative button text of the dialog. If this is `null`, then
     *                         negative button will not be shown.
     * @param onNegativeButton The [DialogInterface.OnClickListener] to run when negative button
     *                         is pressed.
     * @param onDismiss The [DialogInterface.OnDismissListener] to run when dialog is dismissed.
     */
    fun showMessage(context: Context, titleText: String?, messageText: String?,
                    positiveTextParam: String?,
                    onPositiveButton: DialogInterface.OnClickListener?,
                    negativeText: String?,
                    onNegativeButton: DialogInterface.OnClickListener?,
                    onDismiss: DialogInterface.OnDismissListener?) {

        val builder = AlertDialog.Builder(context, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog)

        builder.setView(createMessageView(context, titleText, messageText))

        val positiveText = positiveTextParam ?: context.getString(android.R.string.ok)
        builder.setPositiveButton(positiveText, onPositiveButton)

        if (negativeText != null)
            builder.setNegativeButton(negativeText, onNegativeButton)

        if (onDismiss != null)
            builder.setOnDismissListener(onDismiss)

        val dialog = builder.create()

        dialog.setOnShowListener {
            Logger.logError("dialog")
            var button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            if (button != null)
                button.setTextColor(android.graphics.Color.BLACK)
            button = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            if (button != null)
                button.setTextColor(android.graphics.Color.BLACK)
        }

        dialog.show()
    }

    /**
     * Compose replacement for `res/layout/dialog_show_message.xml`.
     *
     * The title bar and paddings are Compose. The message keeps a [TextView] so that the
     * `autoLink="web|email"` behavior and the AppCompat text colors stay identical.
     */
    private fun createMessageView(context: Context, titleText: String?, messageText: String?): ComposeView {
        return ComposeView(context).apply {
            setContent {
                DialogMessageContent(titleText = titleText, messageText = messageText)
            }
        }
    }

    @Composable
    private fun DialogMessageContent(titleText: String?, messageText: String?) {
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFF0000.toInt()))
                    .padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 16.dp)
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextView(ctx).apply {
                            setTextAppearance(ctx, androidx.appcompat.R.style.TextAppearance_AppCompat_Title)
                            setTextColor(android.graphics.Color.WHITE)
                            text = titleText
                        }
                    }
                )
            }

            AndroidView(
                factory = { ctx ->
                    TextView(ctx).apply {
                        val density = resources.displayMetrics.density
                        setPadding(
                            (24 * density).toInt(), (16 * density).toInt(),
                            (24 * density).toInt(), (16 * density).toInt()
                        )
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTextColor(ctx.resources.getColor(android.R.color.tab_indicator_text))
                        setLinkTextColor(android.graphics.Color.BLACK)
                        autoLinkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES
                        linksClickable = true
                        movementMethod = android.text.method.LinkMovementMethod.getInstance()
                        text = messageText
                    }
                }
            )
        }
    }

    fun exitAppWithErrorMessage(context: Context, titleText: String?, messageText: String?) {
        showMessage(context, titleText, messageText) { _ -> System.exit(0) }
    }

}
