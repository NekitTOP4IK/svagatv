package com.github.andreyasadchy.xtra.ui.chat

import com.github.andreyasadchy.xtra.svagaplus.SvagaViewerProfile

/** You in the current channel's chat, for the "you on this channel" panel. */
class ChatSelfInfo(
    val login: String,
    val displayName: String,
    /** Your Twitch chat colour (`#RRGGBB`), when Twitch sent one. */
    val color: String?,
    val twitchBadges: List<Badge>,
    val svagaProfile: SvagaViewerProfile?,
    /** False until the chat's USERSTATE arrived (Twitch badges and colour unknown yet). */
    val knowsChatState: Boolean,
) {
    class Badge(val url: String?, val title: String)
}
