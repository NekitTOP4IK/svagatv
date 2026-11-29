package com.github.andreyasadchy.xtra.ui.player

object PlayerChatModeHelper {
    fun shouldShowSidebarChat(isChatOpen: Boolean, isFloatingChatEnabled: Boolean): Boolean {
        return isChatOpen && !isFloatingChatEnabled
    }

    /**
     * One axis of the floating chat's position kept inside the safe area [start, end] (the
     * player minus the status/navigation bars and the display cutout). A chat larger than
     * the area keeps its start edge visible.
     */
    fun clampToSafeArea(position: Float, size: Int, start: Int, end: Int): Float =
        position.coerceIn(start.toFloat(), (end - size).coerceAtLeast(start).toFloat())
}
