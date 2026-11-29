package com.github.andreyasadchy.xtra.util.chat

import android.app.Application
import com.github.andreyasadchy.xtra.model.chat.RoomState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Chat mode changes written into chat, from Twitch's partial ROOMSTATE updates. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ru")
@ConscryptMode(ConscryptMode.Mode.OFF)
class RoomStateNoticesTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val joined = RoomState(emote = "0", followers = "-1", unique = "0", slow = "0", subs = "0")
    private fun update(emote: String? = null, followers: String? = null, unique: String? = null, slow: String? = null, subs: String? = null) =
        RoomState(emote, followers, unique, slow, subs)

    @Test
    fun `the state on joining is not announced`() {
        assertTrue(RoomStateNotices.changes(context, null, joined).isEmpty())
    }

    @Test
    fun `subscribers and emote only on and off`() {
        assertEquals(listOf("Теперь чат работает в режиме «Только для подписчиков»"), RoomStateNotices.changes(context, joined, update(subs = "1")))
        assertEquals(listOf("Теперь чат работает в режиме «Только смайлики»"), RoomStateNotices.changes(context, joined, update(emote = "1")))
        val emoteOnly = RoomStateNotices.merge(joined, update(emote = "1"))
        assertEquals(listOf("Режим «Только смайлики» отключён"), RoomStateNotices.changes(context, emoteOnly, update(emote = "0")))
    }

    @Test
    fun `followers only with and without a minimum follow time`() {
        assertEquals(listOf("Теперь чат работает в режиме «Только для фолловеров»"), RoomStateNotices.changes(context, joined, update(followers = "0")))
        val withTime = RoomStateNotices.changes(context, joined, update(followers = "10")).single()
        assertTrue(withTime, withTime.startsWith("Теперь чат работает в режиме «Только для фолловеров (от "))
        val followersOnly = RoomStateNotices.merge(joined, update(followers = "10"))
        assertEquals(listOf("Режим «Только для фолловеров» отключён"), RoomStateNotices.changes(context, followersOnly, update(followers = "-1")))
    }

    @Test
    fun `an unchanged value says nothing`() {
        val subs = RoomStateNotices.merge(joined, update(subs = "1"))
        assertTrue(RoomStateNotices.changes(context, subs, update(subs = "1")).isEmpty())
    }
}
