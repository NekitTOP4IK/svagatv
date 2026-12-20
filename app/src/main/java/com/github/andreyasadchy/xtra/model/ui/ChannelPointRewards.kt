package com.github.andreyasadchy.xtra.model.ui

/** A viewer-facing custom reward. Automatic/emote rewards need separate flows. */
data class ChannelPointRewardOption(
    val id: String,
    val title: String,
    val cost: Int,
    val prompt: String?,
    val requiresInput: Boolean,
    val available: Boolean,
    val imageUrl: String? = null,
    /** `#RRGGBB`. */
    val backgroundColor: String? = null,
    val paused: Boolean = false,
    val outOfStock: Boolean = false,
    /** Epoch ms; null when not cooling down. */
    val cooldownUntil: Long? = null,
    val subOnly: Boolean = false,
    /** Set for Twitch's built-in rewards (e.g. [AUTO_HIGHLIGHT]); null for the channel's own. */
    val automaticType: String? = null,
    /** True when Twitch caps redemptions per stream, so offline redemptions fail with STREAM_NOT_LIVE. */
    val requiresLiveStream: Boolean = false,
) {
    companion object {
        const val AUTO_HIGHLIGHT = "SEND_HIGHLIGHTED_MESSAGE"
    }
}

data class ChannelPointRewardCatalog(
    val balance: Int,
    val rewards: List<ChannelPointRewardOption>,
    /** The broadcaster redeems for free; [balance] is then [Int.MAX_VALUE]. */
    val freeRedemptions: Boolean = false,
    val pointsIconUrl: String? = null,
    /** null when live status could not be checked; false blocks rewards requiring a live stream upfront. */
    val isChannelLive: Boolean? = null,
)
