package com.github.andreyasadchy.xtra.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.model.chat.Reply

enum class ChatReplyStyle(val prefValue: String) {
    CONNECTOR("connector"),
    QUOTE("quote"),
    BADGE("badge");

    companion object {
        fun fromPref(value: String?): ChatReplyStyle =
            entries.firstOrNull { it.prefValue == value } ?: CONNECTOR
    }
}

object ChatReplyRenderer {
    const val REPLY_TEXT_SCALE = 0.85f
    const val REPLY_EMOTE_SCALE = 0.65f

    private const val DARK_MUTED = 0xFF99999F.toInt()
    private const val LIGHT_MUTED = 0xFF60606B.toInt()
    private const val OVERLAY_MUTED = 0xC7FFFFFF.toInt()

    private const val DARK_NEUTRAL_NAME = 0xFFE4E4E7.toInt()
    private const val LIGHT_NEUTRAL_NAME = 0xFF27272A.toInt()
    private const val OVERLAY_NEUTRAL_NAME = Color.WHITE

    private const val DARK_FALLBACK_AUTHOR = 0xFFA1A1AA.toInt()
    private const val LIGHT_FALLBACK_AUTHOR = 0xFF5C5C66.toInt()
    private const val OVERLAY_FALLBACK_AUTHOR = 0xFFD4D4DC.toInt()

    private const val DARK_QUOTE_FILL = 0x12FFFFFF
    private const val LIGHT_QUOTE_FILL = 0x0E000000
    private const val OVERLAY_QUOTE_FILL = 0x6B000000

    private const val DARK_BADGE_NEUTRAL_FILL = 0x18FFFFFF
    private const val LIGHT_BADGE_NEUTRAL_FILL = 0x12000000
    private const val OVERLAY_BADGE_FILL = 0x73000000

    fun mutedTextColor(isLightTheme: Boolean, useDarkOverlay: Boolean): Int = when {
        useDarkOverlay -> OVERLAY_MUTED
        isLightTheme -> LIGHT_MUTED
        else -> DARK_MUTED
    }

    fun quoteFillColor(isLightTheme: Boolean, useDarkOverlay: Boolean): Int = when {
        useDarkOverlay -> OVERLAY_QUOTE_FILL
        isLightTheme -> LIGHT_QUOTE_FILL
        else -> DARK_QUOTE_FILL
    }

    fun resolveAuthorColor(
        reply: Reply?,
        userColors: Map<String, Int>,
        replyAuthorColors: Map<String, Int>?,
        isLightTheme: Boolean,
        useDarkOverlay: Boolean,
    ): Int? {
        val login = reply?.userLogin?.trim()
        val name = reply?.userName?.trim()
        val found = login?.lowercase()?.let { replyAuthorColors?.get(it) }
            ?: name?.let { userColors[it] }
            ?: login?.let { userColors[it] }
        if (found != null) return found
        return null
    }

    fun fallbackAuthorColor(isLightTheme: Boolean, useDarkOverlay: Boolean): Int = when {
        useDarkOverlay -> OVERLAY_FALLBACK_AUTHOR
        isLightTheme -> LIGHT_FALLBACK_AUTHOR
        else -> DARK_FALLBACK_AUTHOR
    }

    private fun neutralNameColor(isLightTheme: Boolean, useDarkOverlay: Boolean): Int = when {
        useDarkOverlay -> OVERLAY_NEUTRAL_NAME
        isLightTheme -> LIGHT_NEUTRAL_NAME
        else -> DARK_NEUTRAL_NAME
    }

    private fun tintedReplyIcon(context: Context, color: Int, sizePx: Int): Drawable? {
        return ContextCompat.getDrawable(context, R.drawable.ic_chat_reply)?.mutate()?.apply {
            setTint(color)
            setBounds(0, 0, sizePx, sizePx)
        }
    }

    /**
     * Заполняет заголовок ответа в [builder] согласно выбранному [style]
     * и возвращает индекс, с которого начинается текст цитаты (для разбора эмоутов).
     */
    fun appendReplyHeader(
        context: Context,
        builder: SpannableStringBuilder,
        style: ChatReplyStyle,
        displayName: String,
        authorColor: Int?,
        isLightTheme: Boolean,
        useDarkOverlay: Boolean,
    ): Int {
        val density = context.resources.displayMetrics.density
        val iconSizePx = (12f * density).toInt().coerceAtLeast(1)
        return when (style) {
            ChatReplyStyle.CONNECTOR -> {
                val label = "@$displayName"
                val color = authorColor ?: fallbackAuthorColor(isLightTheme, useDarkOverlay)
                builder.append(label)
                builder.setSpan(StyleSpan(Typeface.BOLD), 0, label.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(color), 0, label.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append(' ')
                builder.length
            }
            ChatReplyStyle.QUOTE -> {
                // Вариант «Плашка-цитата» намеренно без цветных акцентов.
                val nameColor = neutralNameColor(isLightTheme, useDarkOverlay)
                val icon = tintedReplyIcon(context, mutedTextColor(isLightTheme, useDarkOverlay), iconSizePx)
                if (icon != null) {
                    builder.append('.')
                    builder.setSpan(CenteredImageSpan(icon), 0, 1, SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.append(' ')
                }
                val start = builder.length
                val label = "$displayName:"
                builder.append(label)
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(nameColor), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append(' ')
                builder.length
            }
            ChatReplyStyle.BADGE -> {
                val textColor = authorColor ?: fallbackAuthorColor(isLightTheme, useDarkOverlay)
                val fillColor = when {
                    useDarkOverlay -> OVERLAY_BADGE_FILL
                    authorColor != null -> ColorUtils.setAlphaComponent(authorColor, 0x29)
                    isLightTheme -> LIGHT_BADGE_NEUTRAL_FILL
                    else -> DARK_BADGE_NEUTRAL_FILL
                }
                val strokeColor = if (useDarkOverlay) {
                    ColorUtils.setAlphaComponent(textColor, 0xA6)
                } else {
                    Color.TRANSPARENT
                }
                val icon = tintedReplyIcon(context, textColor, (11f * density).toInt().coerceAtLeast(1))
                val placeholder = displayName
                builder.append(placeholder)
                builder.setSpan(
                    ReplyBadgeSpan(
                        label = displayName,
                        icon = icon,
                        textColor = textColor,
                        fillColor = fillColor,
                        strokeColor = strokeColor,
                        density = density,
                    ),
                    0,
                    placeholder.length,
                    SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                builder.append(' ')
                builder.length
            }
        }
    }

    fun applyReplyComposerStyle(
        replyView: View,
        replyText: TextView,
        style: ChatReplyStyle,
        displayName: String,
        message: String,
        isLightTheme: Boolean,
    ) {
        val (builder, _) = buildReplyComposerContent(replyView, replyText, style, displayName, message, isLightTheme)
        replyText.text = builder
    }

    /** Применяет фон/отступы превью ответа и возвращает (builder, индекс начала текста цитаты). */
    fun buildReplyComposerContent(
        replyView: View,
        replyText: TextView,
        style: ChatReplyStyle,
        displayName: String,
        message: String,
        isLightTheme: Boolean,
    ): Pair<SpannableStringBuilder, Int> {
        val context = replyView.context
        val density = context.resources.displayMetrics.density
        val padH = (7f * density).toInt()
        val padV = (4f * density).toInt()
        val muted = mutedTextColor(isLightTheme, useDarkOverlay = false)
        val neutralName = neutralNameColor(isLightTheme, useDarkOverlay = false)

        val builder = SpannableStringBuilder()
        when (style) {
            ChatReplyStyle.CONNECTOR -> {
                val barColor = if (isLightTheme) 0xFF9A9AA6.toInt() else 0xFF5B5B66.toInt()
                replyView.background = ReplyComposerBarDrawable(barColor, density)
                replyView.setPadding((9f * density).toInt(), padV, padH, padV)
                tintedReplyIcon(context, muted, (12f * density).toInt().coerceAtLeast(1))?.let { icon ->
                    builder.append('.')
                    builder.setSpan(CenteredImageSpan(icon), 0, 1, SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.append(' ')
                }
                val start = builder.length
                builder.append(displayName)
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(neutralName), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append(' ')
            }
            ChatReplyStyle.QUOTE -> {
                replyView.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 4f * density
                    setColor(quoteFillColor(isLightTheme, useDarkOverlay = false))
                }
                replyView.setPadding(padH, padV, padH, padV)
                tintedReplyIcon(context, muted, (12f * density).toInt().coerceAtLeast(1))?.let { icon ->
                    builder.append('.')
                    builder.setSpan(CenteredImageSpan(icon), 0, 1, SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.append(' ')
                }
                val start = builder.length
                val label = "$displayName:"
                builder.append(label)
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(neutralName), start, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append(' ')
            }
            ChatReplyStyle.BADGE -> {
                replyView.background = null
                replyView.setPadding((2f * density).toInt(), padV, padH, padV)
                val fillColor = if (isLightTheme) LIGHT_BADGE_NEUTRAL_FILL else DARK_BADGE_NEUTRAL_FILL
                val icon = tintedReplyIcon(context, neutralName, (11f * density).toInt().coerceAtLeast(1))
                builder.append(displayName)
                builder.setSpan(
                    ReplyBadgeSpan(
                        label = displayName,
                        icon = icon,
                        textColor = neutralName,
                        fillColor = fillColor,
                        strokeColor = Color.TRANSPARENT,
                        density = density,
                    ),
                    0,
                    displayName.length,
                    SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                builder.append(' ')
            }
        }
        val msgStart = builder.length
        builder.append(message)
        builder.setSpan(ForegroundColorSpan(muted), msgStart, builder.length, SPAN_EXCLUSIVE_EXCLUSIVE)
        replyText.maxLines = 1
        replyText.ellipsize = TextUtils.TruncateAt.END
        return builder to msgStart
    }
}

class ReplyRowDecorator(private val textView: TextView) {
    private val density = textView.resources.displayMetrics.density
    private val defaultPadLeft = textView.paddingLeft
    private val defaultPadTop = textView.paddingTop
    private val defaultPadRight = textView.paddingRight
    private val defaultPadBottom = textView.paddingBottom

    private var connectorDrawable: ReplyConnectorDrawable? = null
    private var quoteDrawable: ReplyQuoteDrawable? = null

    fun applyReply(
        style: ChatReplyStyle,
        authorColor: Int?,
        isLightTheme: Boolean,
        useDarkOverlay: Boolean,
        baseTextSize: Float,
    ) {
        textView.movementMethod = null
        textView.maxLines = 1
        textView.ellipsize = TextUtils.TruncateAt.END
        textView.textSize = baseTextSize * ChatReplyRenderer.REPLY_TEXT_SCALE

        when (style) {
            ChatReplyStyle.CONNECTOR -> {
                val rawColor = authorColor ?: ChatReplyRenderer.fallbackAuthorColor(isLightTheme, useDarkOverlay)
                val lineColor = ColorUtils.setAlphaComponent(rawColor, if (useDarkOverlay) 0xB8 else 0xA6)
                val drawable = connectorDrawable ?: ReplyConnectorDrawable(density).also { connectorDrawable = it }
                drawable.setStrokeColor(lineColor)
                textView.background = drawable
                textView.setPadding(
                    (25f * density).toInt(),
                    (3f * density).toInt(),
                    (8f * density).toInt(),
                    (1f * density).toInt(),
                )
            }
            ChatReplyStyle.QUOTE -> {
                val drawable = quoteDrawable ?: ReplyQuoteDrawable(density).also { quoteDrawable = it }
                drawable.setFillColor(ChatReplyRenderer.quoteFillColor(isLightTheme, useDarkOverlay))
                textView.background = drawable
                textView.setPadding(
                    (13f * density).toInt(),
                    (4f * density).toInt(),
                    (13f * density).toInt(),
                    (4f * density).toInt(),
                )
            }
            ChatReplyStyle.BADGE -> {
                textView.background = null
                textView.setPadding(
                    defaultPadLeft,
                    (3f * density).toInt(),
                    defaultPadRight,
                    (1f * density).toInt(),
                )
            }
        }
    }

    fun resetForMessage(baseTextSize: Float) {
        textView.movementMethod = LinkMovementMethod.getInstance()
        textView.maxLines = Int.MAX_VALUE
        textView.ellipsize = null
        textView.textSize = baseTextSize
        textView.setPadding(defaultPadLeft, defaultPadTop, defaultPadRight, defaultPadBottom)
    }
}

internal class ReplyConnectorDrawable(private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val startX = 11f * density
    private val endX = 21f * density
    private val cornerRadius = 5f * density

    fun setStrokeColor(color: Int) {
        if (paint.color != color) {
            paint.color = color
            invalidateSelf()
        }
    }

    val strokeColor: Int get() = paint.color

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        val centerY = bounds.exactCenterY()
        val maxR = ((bounds.bottom - centerY).coerceAtLeast(0f)).coerceAtMost(cornerRadius)
        path.reset()
        path.moveTo(startX, bounds.bottom.toFloat())
        path.lineTo(startX, centerY + maxR)
        path.quadTo(startX, centerY, startX + maxR, centerY)
        path.lineTo(endX, centerY)
    }

    override fun draw(canvas: Canvas) {
        if (!path.isEmpty) {
            canvas.drawPath(path, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal class ReplyQuoteDrawable(private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val insetX = 6f * density
    private val insetY = 1.5f * density
    private val radius = 4f * density

    fun setFillColor(color: Int) {
        if (paint.color != color) {
            paint.color = color
            invalidateSelf()
        }
    }

    val fillColor: Int get() = paint.color

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(
            bounds.left + insetX,
            bounds.top + insetY,
            bounds.right - insetX,
            bounds.bottom - insetY,
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() > 0f && rect.height() > 0f) {
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class ReplyComposerBarDrawable(color: Int, private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
    private val barWidth = 2f * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRect(b.left.toFloat(), b.top + density, b.left + barWidth, b.bottom - density, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal class ReplyBadgeSpan(
    private val label: String,
    private val icon: Drawable?,
    private val textColor: Int,
    private val fillColor: Int,
    private val strokeColor: Int,
    density: Float,
) : ReplacementSpan() {
    private val padStart = 4f * density
    private val padEnd = 5f * density
    private val iconGap = 2.5f * density
    private val trailingGap = 4f * density
    private val verticalPad = 1.5f * density
    private val cornerRadius = 4f * density
    private val strokeWidth = 0.9f * density
    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = strokeColor
        strokeWidth = this@ReplyBadgeSpan.strokeWidth
    }

    private fun iconWidth(): Int = icon?.bounds?.width() ?: 0

    private fun contentWidth(paint: Paint): Float {
        val saved = paint.typeface
        paint.typeface = Typeface.DEFAULT_BOLD
        val textW = paint.measureText(label)
        paint.typeface = saved
        val iW = iconWidth()
        val gap = if (iW > 0) iconGap else 0f
        return padStart + iW + gap + textW + padEnd
    }

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int {
        if (fm != null) {
            val base = paint.fontMetricsInt
            val extra = verticalPad.toInt()
            fm.ascent = base.ascent - extra
            fm.top = base.top - extra
            fm.descent = base.descent + extra
            fm.bottom = base.bottom + extra
        }
        return (contentWidth(paint) + trailingGap).toInt()
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val fm = paint.fontMetrics
        val badgeTop = (y + fm.ascent - verticalPad).coerceAtLeast(top.toFloat())
        val badgeBottom = (y + fm.descent + verticalPad).coerceAtMost(bottom.toFloat())
        val width = contentWidth(paint)
        rect.set(x, badgeTop, x + width, badgeBottom)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)
        if (Color.alpha(strokeColor) > 0) {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
        }

        var cursorX = x + padStart
        if (icon != null) {
            val iconH = icon.bounds.height()
            val iconTop = ((badgeTop + badgeBottom - iconH) / 2f).toInt()
            canvas.save()
            canvas.translate(cursorX, iconTop.toFloat())
            icon.draw(canvas)
            canvas.restore()
            cursorX += iconWidth() + iconGap
        }

        val savedColor = paint.color
        val savedTypeface = paint.typeface
        val hasShadowApi = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
        val savedShadowColor = if (hasShadowApi) paint.shadowLayerColor else 0
        val savedShadowRadius = if (hasShadowApi) paint.shadowLayerRadius else 0f
        val savedShadowDx = if (hasShadowApi) paint.shadowLayerDx else 0f
        val savedShadowDy = if (hasShadowApi) paint.shadowLayerDy else 0f
        paint.color = textColor
        paint.typeface = Typeface.DEFAULT_BOLD
        if (savedShadowColor != 0) paint.clearShadowLayer()
        canvas.drawText(label, cursorX, y.toFloat(), paint)
        paint.color = savedColor
        paint.typeface = savedTypeface
        if (savedShadowColor != 0 && hasShadowApi) {
            paint.setShadowLayer(savedShadowRadius, savedShadowDx, savedShadowDy, savedShadowColor)
        }
    }
}
