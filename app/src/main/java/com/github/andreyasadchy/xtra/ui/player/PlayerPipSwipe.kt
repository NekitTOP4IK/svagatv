package com.github.andreyasadchy.xtra.ui.player

import kotlin.math.abs

/** Leave the sides of landscape video to brightness and volume. */
internal class PlayerPipSwipe(private val slop: Int, private val density: Float) {
    private var startX = 0f
    private var startY = 0f
    private var candidate = false
    var dragging = false
        private set
    private var cancelled = false

    fun start(x: Float, y: Float, fraction: Float, portrait: Boolean, eligible: Boolean) {
        startX = x
        startY = y
        candidate = eligible && (portrait || fraction in 0.33f..0.67f)
        dragging = false
        cancelled = false
    }

    fun cancel() {
        candidate = false
        cancelled = true
    }

    fun move(x: Float, y: Float): Float? {
        if (cancelled) return if (dragging) 0f else null
        val dx = abs(x - startX)
        val dy = y - startY
        if (candidate && dx * dx + dy * dy > slop * slop) {
            candidate = false
            dragging = dy > dx * 1.4f
        }
        return if (dragging) dy.coerceAtLeast(0f) else null
    }

    fun finish(x: Float, y: Float, height: Int): Boolean {
        val threshold = (height * 0.2f).coerceIn(48f * density, 96f * density)
        val dy = y - startY
        val enter = dragging && !cancelled && dy >= threshold && dy > abs(x - startX)
        dragging = false
        candidate = false
        return enter
    }
}
