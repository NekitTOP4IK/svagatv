package com.github.andreyasadchy.xtra.ui.player

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.databinding.LayoutStreamerPanelBinding
import com.github.andreyasadchy.xtra.model.ui.ChannelPanelInfo
import com.github.andreyasadchy.xtra.ui.svaga.SvagaHubUi
import com.google.android.material.color.MaterialColors
import java.text.NumberFormat
import kotlin.math.abs

/**
 * Portrait player panel under the video (Twitch-like): streamer, title, game, tags,
 * Following and Notifications, and the top gifters / cheerers board, which switches by
 * itself every few seconds and by a horizontal swipe. Rectangles with small corners only.
 */
internal class StreamerPanelBinder(
    private val binding: LayoutStreamerPanelBinding,
    onFollow: () -> Unit,
    onBell: () -> Unit,
    onOpenChannel: () -> Unit,
    /** Any touch inside the panel keeps the player controls (and the panel) on screen. */
    private val onInteraction: () -> Unit,
) {
    private val context = binding.root.context
    private var info: ChannelPanelInfo? = null
    private var showingBits = false
    private var renderedLogin: String? = null
    private val rotate = object : Runnable {
        override fun run() {
            switchBoard()
            binding.root.postDelayed(this, ROTATE_MS)
        }
    }

    init {
        binding.panelFollow.setOnClickListener { onInteraction(); onFollow() }
        binding.panelBell.setOnClickListener { onInteraction(); onBell() }
        binding.panelAvatar.setOnClickListener { onOpenChannel() }
        binding.panelName.setOnClickListener { onOpenChannel() }
        setupSwipe()
    }

    fun render(panel: ChannelPanelInfo) {
        info = panel
        if (renderedLogin != panel.login) {
            renderedLogin = panel.login
            showingBits = panel.bitsFirst
            SvagaHubUi.loadImage(binding.panelAvatar, panel.avatarUrl, circle = true)
        }
        binding.panelName.text = panel.displayName
        binding.panelTitle.text = panel.title
        binding.panelTitle.isVisible = !panel.title.isNullOrBlank()
        binding.panelGame.text = panel.game
        binding.panelGame.isVisible = !panel.game.isNullOrBlank()
        renderTags(panel.tags)
        renderBoard()
    }

    fun renderFollow(following: Boolean?) {
        binding.panelFollow.isVisible = following != null
        binding.panelFollowIcon.setImageResource(
            if (following == true) R.drawable.baseline_favorite_black_24 else R.drawable.baseline_favorite_border_black_24,
        )
        binding.panelFollowIcon.imageTintList = android.content.res.ColorStateList.valueOf(
            if (following == true) 0xFFBF94FF.toInt()
            else MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface),
        )
    }

    fun renderBell(enabled: Boolean?) {
        binding.panelBell.isVisible = enabled != null
        binding.panelBellIcon.setImageResource(if (enabled == true) R.drawable.ic_ms_notifications_24 else R.drawable.ic_notifications_off_24)
        binding.panelBell.contentDescription = context.getString(
            if (enabled == true) R.string.streamer_panel_bell_on else R.string.streamer_panel_bell_off,
        )
    }

    /** Starts or stops the board rotation with the panel's visibility. */
    fun setShown(shown: Boolean) {
        binding.root.removeCallbacks(rotate)
        if (shown) binding.root.postDelayed(rotate, ROTATE_MS)
    }

    private fun renderTags(tags: List<String>) {
        val row = binding.panelTags
        row.removeAllViews()
        binding.panelTagsScroll.isVisible = tags.isNotEmpty()
        val fill = MaterialColors.getColor(row, com.google.android.material.R.attr.colorSurfaceContainerHighest)
        tags.forEach { tag ->
            row.addView(TextView(context).apply {
                text = tag
                maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(fill)
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            })
        }
    }

    private fun switchBoard() {
        val panel = info ?: return
        if (panel.giftLeaders.isEmpty() || panel.bitsLeaders.isEmpty()) return
        showingBits = !showingBits
        renderBoard()
    }

    private fun renderBoard() {
        val panel = info ?: return
        if (showingBits && panel.bitsLeaders.isEmpty()) showingBits = false
        if (!showingBits && panel.giftLeaders.isEmpty()) showingBits = panel.bitsLeaders.isNotEmpty()
        val leaders = if (showingBits) panel.bitsLeaders else panel.giftLeaders
        binding.panelBoard.isVisible = leaders.isNotEmpty()
        if (leaders.isEmpty()) return
        binding.panelBoardTitle.setText(if (showingBits) R.string.streamer_panel_top_bits else R.string.streamer_panel_top_gifts)
        val row = binding.panelBoardRow
        row.removeAllViews()
        val number = NumberFormat.getIntegerInstance()
        leaders.forEach { leader ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            cell.addView(TextView(context).apply {
                text = leader.rank.toString()
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFF0E0E10.toInt())
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(MEDALS.getOrElse(leader.rank - 1) { 0xFFADADB8.toInt() })
                }
            }, LinearLayout.LayoutParams(dp(18), dp(18)))
            val avatar = ImageView(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            SvagaHubUi.loadImage(avatar, leader.avatarUrl, circle = true)
            cell.addView(avatar, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginStart = dp(6) })
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), 0, 0, 0)
            }
            texts.addView(TextView(context).apply {
                text = leader.name
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            })
            texts.addView(TextView(context).apply {
                text = context.getString(
                    if (showingBits) R.string.streamer_panel_bits else R.string.streamer_panel_gifts,
                    number.format(leader.score),
                )
                maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            cell.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipe() {
        val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || abs(e2.x - e1.x) < dp(40) || abs(velocityX) < abs(velocityY)) return false
                onInteraction()
                switchBoard()
                setShown(true)
                return true
            }
        })
        binding.panelBoard.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onInteraction()
            detector.onTouchEvent(event)
        }
        binding.root.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onInteraction()
            false
        }
    }

    private fun dp(value: Int) = SvagaHubUi.dp(context, value)

    private companion object {
        const val ROTATE_MS = 6_000L
        val MEDALS = intArrayOf(0xFFFFC94D.toInt(), 0xFFC9CDD6.toInt(), 0xFFE0A46B.toInt())
    }
}
