package com.github.andreyasadchy.xtra.model.chat

/**
 * A channel-points redemption attached to a chat message. IRC and EventSub give only the
 * id; PubSub or the channel's reward list ([ChannelRewardChatInfo]) fill in the rest.
 */
class ChannelPointReward(
    val id: String? = null,
    var title: String? = null,
    var cost: Int? = null,
    var url1x: String? = null,
    var url2x: String? = null,
    var url4x: String? = null,
    /** The reward's tile colour on Twitch (`#RRGGBB`), used for the chat accent bar. */
    var backgroundColor: String? = null,
    /** The channel's own points icon, shown next to the cost. */
    var pointsIconUrl: String? = null,
)
