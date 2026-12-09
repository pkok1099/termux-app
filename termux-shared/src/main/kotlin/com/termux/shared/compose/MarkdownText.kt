package com.termux.shared.compose

import android.text.util.Linkify
import android.util.TypedValue
import android.widget.TextView

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

import com.termux.shared.R
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonSpansFactory
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.linkify.LinkifyPlugin
import org.commonmark.node.Code

/**
 * Compose replacement for the `markdown_adapter_node_default.xml` and
 * `markdown_adapter_node_code_block.xml` item layouts.
 *
 * Markdown is rendered by Markwon into a [Spanned], which Compose text cannot display directly.
 * The spans are therefore hosted in an [AndroidView] [TextView]; the scrolling container and
 * paddings are Compose. Styling follows the old item layouts: 12sp text, 16dp horizontal margins,
 * 8dp vertical padding and 2dp extra line spacing, with the markdown code background kept for
 * inline code. Fenced code blocks keep Markwon's core code-block span (monospace plus background).
 */
@Composable
fun MarkdownText(markdown: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val markwon = remember(context) {
        Markwon.builder(context)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(LinkifyPlugin.create(Linkify.EMAIL_ADDRESSES or Linkify.WEB_URLS))
            .usePlugin(object : AbstractMarkwonPlugin() {
                override fun configureSpansFactory(builder: MarkwonSpansFactory.Builder) {
                    builder.setFactory(Code::class.java) { _, _ ->
                        arrayOf<Any>(
                            android.text.style.BackgroundColorSpan(
                                androidx.core.content.ContextCompat.getColor(
                                    context, R.color.background_markdown_code_inline
                                )
                            )
                        )
                    }
                }
            })
            .build()
    }

    Box(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                TextView(ctx).apply {
                    val density = resources.displayMetrics.density
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setLineSpacing(2 * density, 1f)
                    setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                    movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    setTextColor(resolveThemeColor(ctx, android.R.attr.textColorPrimary))
                    setLinkTextColor(resolveThemeColor(ctx, android.R.attr.textColorLink))
                }
            },
            update = { textView -> markwon.setMarkdown(textView, markdown ?: "") }
        )
    }
}
