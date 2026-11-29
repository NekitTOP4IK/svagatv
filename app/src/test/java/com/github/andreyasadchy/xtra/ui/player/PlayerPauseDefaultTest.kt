package com.github.andreyasadchy.xtra.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Like Twitch, live streams show the pause button unless the viewer turns it off. */
class PlayerPauseDefaultTest {

    @Test
    fun `pause on livestreams is on by default in settings and in every player`() {
        val prefs = File("src/main/res/xml/player_button_preferences.xml").readText()
        assertTrue(Regex("""android:defaultValue="true"\s+android:key="player_pause"""").containsMatchIn(prefs))
        listOf("ExoPlayerFragment.kt", "Media3Fragment.kt", "MediaPlayerFragment.kt").forEach { name ->
            val source = File("src/main/java/com/github/andreyasadchy/xtra/ui/player/$name").readText()
            assertTrue(name, source.contains("getBoolean(C.PLAYER_PAUSE, true)"))
            assertFalse(name, source.contains("getBoolean(C.PLAYER_PAUSE, false)"))
        }
    }
}
