package com.github.andreyasadchy.xtra.repository

import com.github.andreyasadchy.xtra.model.chat.Emote
import com.github.andreyasadchy.xtra.model.misc.StvResponse
import org.junit.Assert.assertEquals
import org.junit.Test

class StvPersonalEmoteParserTest {

    @Test
    fun `parseStvEmotes keeps per-set alias name and PERSONAL_STV source`() {
        val data = StvResponse.Data(
            animated = true,
            host = StvResponse.Host(
                url = "//cdn.7tv.app/emote/abc123",
                files = listOf(
                    StvResponse.File(name = "1x.webp", format = "WEBP"),
                    StvResponse.File(name = "2x.webp", format = "WEBP"),
                ),
            ),
        )
        val firstUserEmotes = parseStvEmotes(
            response = listOf(StvResponse(name = "myKekw", flags = 1, data = data)),
            useWebp = true,
            source = Emote.PERSONAL_STV,
        )
        val secondUserEmotes = parseStvEmotes(
            response = listOf(StvResponse(name = "otherAlias", flags = 0, data = data)),
            useWebp = true,
            source = Emote.PERSONAL_STV,
        )

        assertEquals("myKekw", firstUserEmotes.single().name)
        assertEquals(Emote.PERSONAL_STV, firstUserEmotes.single().source)
        assertEquals(true, firstUserEmotes.single().isOverlayEmote)

        assertEquals("otherAlias", secondUserEmotes.single().name)
        assertEquals(Emote.PERSONAL_STV, secondUserEmotes.single().source)
        assertEquals(false, secondUserEmotes.single().isOverlayEmote)
    }
}
