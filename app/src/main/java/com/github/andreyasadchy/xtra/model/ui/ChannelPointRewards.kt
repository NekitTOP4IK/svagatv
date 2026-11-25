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
)

data class ChannelPointRewardCatalog(val balance: Int, val rewards: List<ChannelPointRewardOption>)
