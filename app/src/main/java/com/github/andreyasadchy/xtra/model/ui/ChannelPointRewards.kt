package com.github.andreyasadchy.xtra.model.ui

/** A viewer-facing custom reward. Automatic/emote rewards need separate flows. */
data class ChannelPointRewardOption(
    val id: String,
    val title: String,
    val cost: Int,
    val prompt: String?,
    val requiresInput: Boolean,
    val available: Boolean,
    /** Reward icon (custom image, else Twitch's default for the reward); display only. */
    val imageUrl: String? = null,
    /** Reward tile colour as Twitch sends it (`#RRGGBB`); display only. */
    val backgroundColor: String? = null,
    val paused: Boolean = false,
    val outOfStock: Boolean = false,
    /** Epoch ms until the reward's cooldown ends, when it is cooling down. */
    val cooldownUntil: Long? = null,
    val subOnly: Boolean = false,
    /** Set for Twitch's built-in rewards (e.g. [AUTO_HIGHLIGHT]); null for the channel's own. */
    val automaticType: String? = null,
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
    /** The channel's own points icon, for chat redemption lines. */
    val pointsIconUrl: String? = null,
)
