package com.github.andreyasadchy.xtra.util.chat

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import com.github.andreyasadchy.xtra.model.chat.NamePaint
import com.github.andreyasadchy.xtra.ui.view.NamePaintSpan

internal object ChatMentions {
    private val pattern = Regex("""(?<![\p{L}\p{N}_@/])@([a-zA-Z0-9_]{1,25})(?![\p{L}\p{N}_])""")
    private val word = Regex("""[\p{L}\p{N}_]+""")

    data class Style(val color: Int?, val paint: NamePaint?, val font: android.text.style.MetricAffectingSpan?)
    class ImagePaint(val text: String, val paint: NamePaint)

    fun refersTo(token: String, login: String): Boolean {
        if (!token.contains(login, true)) return false
        if ('@' in token) return pattern.findAll(token).any { it.groupValues[1].equals(login, true) }
        return word.findAll(token).any { it.value.equals(login, true) }
    }

    // Work on the final text, after emotes have replaced variable-length tokens.
    fun apply(
        text: SpannableStringBuilder,
        start: Int,
        viewer: String?,
        click: ((String) -> Unit)?,
        style: (String) -> Style,
    ) {
        for (match in pattern.findAll(text, start)) {
            val from = match.range.first
            val until = match.range.last + 1
            if (text.getSpans(from, until, ClickableSpan::class.java).isNotEmpty()) continue
            val login = match.groupValues[1].lowercase()
            val appearance = style(login)
            fun span(value: Any) = text.setSpan(value, from, until, SPAN_EXCLUSIVE_EXCLUSIVE)
            span(StyleSpan(Typeface.BOLD))
            span(BackgroundColorSpan(if (login.equals(viewer, true)) 0x665D52DB else 0x287F85B5))
            appearance.color?.let { span(ForegroundColorSpan(it)) }
            appearance.font?.let { span(it) }
            if (click != null) span(object : ClickableSpan() {
                override fun onClick(widget: View) = click(login)
                override fun updateDrawState(ds: TextPaint) = Unit
            })
            val paint = appearance.paint ?: continue
            if (!paint.imageUrl.isNullOrBlank()) {
                span(ImagePaint(match.value, paint))
            } else if (paint.type != null && paint.colors != null && paint.colorPositions != null) {
                span(NamePaintSpan(match.value, paint.type, paint.colors, paint.colorPositions, paint.angle, paint.repeat, paint.shadows))
            }
        }
    }
}
