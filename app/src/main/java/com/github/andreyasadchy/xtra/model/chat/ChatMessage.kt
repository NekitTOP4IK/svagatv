package com.github.andreyasadchy.xtra.model.chat

class ChatMessage(
    val id: String? = null,
    val userId: String? = null,
    val userLogin: String? = null,
    val userName: String? = null,
    val message: String? = null,
    val color: String? = null,
    val emotes: List<TwitchEmote>? = null,
    val badges: List<Badge>? = null,
    val isAction: Boolean = false,
    val isFirst: Boolean = false,
    val bits: Int? = null,
    val systemMsg: String? = null,
    val msgId: String? = null,
    val reward: ChannelPointReward? = null,
    val reply: Reply? = null,
    val isReply: Boolean = false,
    val replyParent: ChatMessage? = null,
    val timestamp: Long? = null,
    val fullMsg: String? = null,
    /** Announcement colour from IRC (`msg-param-color`: PRIMARY, BLUE, GREEN, ORANGE, PURPLE). */
    val noticeColor: String? = null,
    /** USERNOTICE `msg-param-*` tags (and `source-msg-id`), to show the notice in the app's language. */
    val noticeParams: Map<String, String>? = null,
    /** Shared chat: the channel this line was sent in, when it is not this channel. */
    val sourceChannelId: String? = null,
    /** That channel's avatar and name, filled in by the chat once looked up. */
    var sourceChannelImage: String? = null,
    var sourceChannelName: String? = null,
    /** The channel's Twitch accent colour (`RRGGBB`), set by the chat when known. */
    var accentColor: String? = null,
    /** A 7TV emote-set change shown as its own chat line. */
    val stvEvent: StvEmoteEvent? = null,
    var translatedMessage: String? = null,
    var translationFailed: Boolean = false,
    var messageLanguage: String? = null,
    var isDeleted: Boolean = false,
)