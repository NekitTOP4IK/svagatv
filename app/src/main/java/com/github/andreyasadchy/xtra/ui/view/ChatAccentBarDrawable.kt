package com.github.andreyasadchy.xtra.ui.view

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/**
 * Background for event lines in chat (reward redemptions, 7TV emote changes): a solid
 * accent bar on the left and a faint tint of the same colour, like Twitch's web chat.
 */
class ChatAccentBarDrawable(color: Int) : Drawable() {

    private val bar = Paint().apply { this.color = color }
    private val tint = Paint().apply { this.color = ColorUtils.setAlphaComponent(color, 0x1F) }
    private val barWidth = 3f * Resources.getSystem().displayMetrics.density

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), tint)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.left + barWidth, b.bottom.toFloat(), bar)
    }

    override fun setAlpha(alpha: Int) {
        bar.alpha = alpha
        tint.alpha = (alpha * 0x1F) / 0xFF
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bar.colorFilter = colorFilter
        tint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        const val TWITCH_PURPLE = 0xFF9147FF.toInt()
        const val STV_BLUE = 0xFF29B6F6.toInt()
        const val ADDED = 0xFF22C55E.toInt()
        const val REMOVED = 0xFFEF4444.toInt()
        const val RENAMED = 0xFFF59E0B.toInt()
    }
}
