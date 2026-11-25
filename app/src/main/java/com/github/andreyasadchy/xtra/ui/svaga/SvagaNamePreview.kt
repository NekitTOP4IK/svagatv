package com.github.andreyasadchy.xtra.ui.svaga

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import com.github.andreyasadchy.xtra.svagaplus.SvagaCssStyleParser
import com.github.andreyasadchy.xtra.svagaplus.SvagaFontManager
import com.github.andreyasadchy.xtra.ui.view.NamePaintSpan

/**
 * Renders one nickname exactly the way chat does (`ChatAdapterUtils`): solid colour span,
 * bold, Svaga+ font span, then the gradient/shadow [NamePaintSpan] parsed from `name_css`.
 */
object SvagaNamePreview {

    const val NEUTRAL_COLOR = 0xFFEFEFF1.toInt()

    fun render(
        name: String,
        css: String?,
        fontPresetId: Int?,
        fontManager: SvagaFontManager,
        fallbackColor: Int = NEUTRAL_COLOR,
        bold: Boolean = true,
    ): SpannableStringBuilder {
        val out = SpannableStringBuilder(name)
        if (name.isEmpty()) return out
        val end = name.length
        val style = SvagaCssStyleParser.parseViewerStyle(name.lowercase(), null, null, css?.takeIf { it.isNotBlank() })
        out.setSpan(ForegroundColorSpan(style.solidColor ?: fallbackColor), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (bold) out.setSpan(StyleSpan(Typeface.BOLD), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        fontManager.createSpanIfAvailable(fontPresetId?.toString())?.let {
            out.setSpan(it, 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val paint = style.paint
        if (paint?.type != null && paint.colors != null && paint.colorPositions != null) {
            out.setSpan(
                NamePaintSpan(name, paint.type, paint.colors, paint.colorPositions, paint.angle, paint.repeat, paint.shadows),
                0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return out
    }

    /** "name: message" as one chat line. */
    fun chatLine(
        name: String,
        css: String?,
        fontPresetId: Int?,
        fontManager: SvagaFontManager,
        message: String,
        messageColor: Int,
    ): SpannableStringBuilder {
        val out = render(name, css, fontPresetId, fontManager)
        val start = out.length
        out.append(": ").append(message)
        out.setSpan(ForegroundColorSpan(messageColor), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }
}
