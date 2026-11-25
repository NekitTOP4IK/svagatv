package com.github.andreyasadchy.xtra.model.chat

/**
 * A change to the channel's 7TV emote set, shown in chat as
 * "7TV · <before> [emote] <after>" with an accent bar. Text is localized when created.
 */
class StvEmoteEvent(
    val kind: Kind,
    val before: String,
    val emote: Emote,
    val after: String,
) {
    enum class Kind { ADDED, REMOVED, RENAMED }
}
