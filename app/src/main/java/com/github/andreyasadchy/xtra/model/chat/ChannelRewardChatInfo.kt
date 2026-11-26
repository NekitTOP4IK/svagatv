package com.github.andreyasadchy.xtra.model.chat

/** The channel's custom rewards and points icon, used to label redemptions in chat. */
class ChannelRewardChatInfo(
    val rewards: Map<String, Entry>,
    val pointsIconUrl: String?,
    /** Cost of Twitch's built-in "Highlight my message" on this channel. */
    val highlightCost: Int? = null,
) {
    /** Localized name for highlighted messages, set by the chat. */
    @Volatile
    var highlightTitle: String? = null

    class Entry(
        val title: String?,
        val cost: Int?,
        val url1x: String?,
        val url2x: String?,
        val url4x: String?,
        val backgroundColor: String?,
    )

    /** Fills in what [reward] is missing; keeps anything PubSub already provided. */
    fun enrich(reward: ChannelPointReward?) {
        val id = reward?.id ?: return
        if (id == HIGHLIGHT_ID) {
            if (reward.title == null) reward.title = highlightTitle
            if (reward.cost == null) reward.cost = highlightCost
        }
        val entry = rewards[id]
        if (entry != null) {
            if (reward.title == null) reward.title = entry.title
            if (reward.cost == null) reward.cost = entry.cost
            if (reward.url1x == null && reward.url2x == null && reward.url4x == null) {
                reward.url1x = entry.url1x
                reward.url2x = entry.url2x
                reward.url4x = entry.url4x
            }
            if (reward.backgroundColor == null) reward.backgroundColor = entry.backgroundColor
        }
        if (reward.pointsIconUrl == null) reward.pointsIconUrl = pointsIconUrl
    }

    companion object {
        /** Reward id given to IRC messages tagged `highlighted-message`. */
        const val HIGHLIGHT_ID = "SEND_HIGHLIGHTED_MESSAGE"
    }
}
