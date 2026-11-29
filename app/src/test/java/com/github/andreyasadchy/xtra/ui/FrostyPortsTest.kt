package com.github.andreyasadchy.xtra.ui

import android.app.Application
import com.github.andreyasadchy.xtra.ui.following.streams.PinnedChannels
import com.github.andreyasadchy.xtra.ui.view.UptimeTicker
import com.github.andreyasadchy.xtra.util.chat.ChatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Pieces ported from Frosty (tommyxchow/frosty, AGPL-3.0): timer format, pins, shared chat. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class FrostyPortsTest {

    @Test
    fun `stream timer is H MM SS without padding or a day cap`() {
        assertEquals("0:05:12", UptimeTicker.format((5 * 60 + 12) * 1000L))
        assertEquals("3:41:09", UptimeTicker.format(((3 * 60 + 41) * 60 + 9) * 1000L))
        assertEquals("27:03:00", UptimeTicker.format((27 * 3600 + 3 * 60) * 1000L))
        assertEquals("0:00:00", UptimeTicker.format(-5_000L))
    }

    @Test
    fun `pinning toggles and is remembered`() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(PinnedChannels.isPinned(context, "42"))
        PinnedChannels.toggle(context, "42")
        assertTrue(PinnedChannels.isPinned(context, "42"))
        assertTrue("42" in PinnedChannels.ids(context).value)
        PinnedChannels.toggle(context, "42")
        assertFalse(PinnedChannels.isPinned(context, "42"))
    }

    @Test
    fun `shared chat lines carry the channel they came from`() {
        val shared = ChatUtils.parseChatMessage(
            "@badges=;display-name=Guest;id=m1;room-id=111;source-room-id=222;user-id=9 :guest!guest@guest.tmi.twitch.tv PRIVMSG #host :hello",
            userNotice = false,
        )
        assertEquals("222", shared.sourceChannelId)
        val own = ChatUtils.parseChatMessage(
            "@badges=;display-name=Local;id=m2;room-id=111;source-room-id=111;user-id=8 :local!local@local.tmi.twitch.tv PRIVMSG #host :hi",
            userNotice = false,
        )
        assertNull(own.sourceChannelId)
    }
}
