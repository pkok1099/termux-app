package com.termux.shared.compose

import android.content.Context
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

import com.termux.shared.R

/**
 * Compose replacement for `res/layout/partial_primary_toolbar.xml`.
 *
 * The toolbar itself stays an [androidx.appcompat.widget.Toolbar] because the activities attach
 * it through [androidx.appcompat.app.AppCompatActivity.setSupportActionBar], which drives the
 * action bar and its options menu. The surrounding container is a Compose [Column], so no layout
 * XML is required.
 *
 * @param toolbar A toolbar created up front with [createPrimaryToolbar] so that the activity can
 *     pass it to `setSupportActionBar` before the content is composed. When null a new toolbar is
 *     created.
 */
@Composable
fun PrimaryToolbar(modifier: Modifier = Modifier, toolbar: Toolbar? = null) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth()) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx -> toolbar ?: createPrimaryToolbar(ctx) }
        )
    }
}

/** Creates the toolbar configured the same way as `partial_primary_toolbar.xml`. */
fun createPrimaryToolbar(context: Context): Toolbar {
    val themedContext = ContextThemeWrapper(
        context, androidx.appcompat.R.style.ThemeOverlay_AppCompat_DayNight_ActionBar
    )
    return Toolbar(themedContext).apply {
        popupTheme = androidx.appcompat.R.style.ThemeOverlay_AppCompat_DayNight
        setTitleTextAppearance(context, R.style.TextAppearance_Widget_BaseToolbar_Title)
        setSubtitleTextAppearance(context, R.style.TextAppearance_Widget_BaseToolbar_Subtitle)
        val actionBarSize = resolveActionBarSize(context)
        minimumHeight = actionBarSize
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, actionBarSize)
        setBackgroundColor(resolveThemeColor(context, androidx.appcompat.R.attr.colorPrimaryDark))
    }
}

internal fun resolveActionBarSize(context: Context): Int {
    val value = TypedValue()
    return if (context.theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, value, true))
        TypedValue.complexToDimensionPixelSize(value.data, context.resources.displayMetrics)
    else
        (56 * context.resources.displayMetrics.density).toInt()
}

internal fun resolveThemeColor(context: Context, attr: Int): Int {
    val value = TypedValue()
    if (!context.theme.resolveAttribute(attr, value, true))
        return android.graphics.Color.TRANSPARENT
    return when {
        value.resourceId != 0 -> context.resources.getColor(value.resourceId)
        value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT -> value.data
        else -> android.graphics.Color.TRANSPARENT
    }
}
