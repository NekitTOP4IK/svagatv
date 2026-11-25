package com.github.andreyasadchy.xtra.model.chat

/** The channel's custom rewards and points icon, used to label redemptions in chat. */
class ChannelRewardChatInfo(
    val rewards: Map<String, Entry>,
    val pointsIconUrl: String?,
) {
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
}
