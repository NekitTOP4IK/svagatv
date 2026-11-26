package com.github.andreyasadchy.xtra.model.ui

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelPanelParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun body(settings: String = """{"leaderboard":{"isCheerEnabled":true,"isSubGiftEnabled":true,"defaultLeaderboard":"SUBGIFT"}}""") = """
        {"data":{"user":{"id":"1","login":"bratishkinoff","displayName":"bratishkinOFF","profileImageURL":"https://a/p.png",
         "broadcastSettings":{"title":"ПЕРЕЗЖАЮ В VICE CITY","game":{"displayName":"Grand Theft Auto VI"}},
         "stream":{"id":"s","freeformTags":[{"name":"Русский"},{"name":"братишкин"}],
           "contentClassificationLabels":[{"id":"MatureGame","localizedName":"Игра c рейтингом «Для взрослых»"}]},
         "channel":{"leaderboardSet":{
           "bits":{"items":{"edges":[{"node":{"rank":2,"score":71100,"user":{"login":"jimmy2j","displayName":"Jimmy2J"}}},{"node":{"rank":1,"score":72875,"user":{"login":"cyber","displayName":"Cyber_Chayka","profileImageURL":"https://a/c.png"}}}]}},
           "subGift":{"items":{"edges":[{"node":{"rank":1,"score":5010,"user":{"login":"zertoga","displayName":"zertoga"}}},{"node":{"rank":3,"score":2581,"user":null}}]}}}},
         "settings":$settings}}}
    """.trimIndent()

    @Test
    fun `parses streamer, labels, tags and both boards`() {
        val info = ChannelPanelParser.parse(body(), json)!!
        assertEquals("bratishkinOFF", info.displayName)
        assertEquals("ПЕРЕЗЖАЮ В VICE CITY", info.title)
        assertEquals("Grand Theft Auto VI", info.game)
        assertEquals(listOf("Русский", "братишкин"), info.tags)
        assertEquals(listOf("Игра c рейтингом «Для взрослых»"), info.contentLabels)
        assertEquals(listOf("Cyber_Chayka", "Jimmy2J"), info.bitsLeaders.map { it.name })
        assertEquals(72875, info.bitsLeaders.first().score)
        // A leader without a user (deleted account) is skipped.
        assertEquals(listOf("zertoga"), info.giftLeaders.map { it.name })
        assertFalse(info.bitsFirst)
    }

    @Test
    fun `respects the channel's leaderboard settings`() {
        val info = ChannelPanelParser.parse(body("""{"leaderboard":{"isCheerEnabled":false,"isSubGiftEnabled":true,"defaultLeaderboard":"BITS"}}"""), json)!!
        assertTrue(info.bitsLeaders.isEmpty())
        assertTrue(info.bitsFirst)
    }

    @Test
    fun `offline stream has no labels and broken answers give null`() {
        val offline = """{"data":{"user":{"login":"x","displayName":"X","stream":null,"channel":null,"settings":null}}}"""
        val info = ChannelPanelParser.parse(offline, json)!!
        assertTrue(info.contentLabels.isEmpty())
        assertTrue(info.giftLeaders.isEmpty())
        assertNull(ChannelPanelParser.parse("""{"data":{"user":null}}""", json))
        assertNull(ChannelPanelParser.parse("not json", json))
    }
}
