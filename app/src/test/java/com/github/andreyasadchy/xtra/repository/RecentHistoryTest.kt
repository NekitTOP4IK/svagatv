package com.github.andreyasadchy.xtra.repository

import com.github.andreyasadchy.xtra.util.HttpResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentHistoryTest {
    private val stale = HttpResult(200, """{"messages":["@rm-received-ts=100 :a PRIVMSG #room older"],"error_code":"channel_not_joined"}""")
    private val fresh = HttpResult(200, """{"messages":["@rm-received-ts=200 :b PRIVMSG #room newer"]}""")

    @Test fun ordinaryAndEmptyChannelsDoNotPoll() = runTest {
        for (response in listOf(fresh, HttpResult(200, """{"messages":[],"error_code":"channel_not_joined"}"""))) {
            var requests = 0
            loadRecentHistory(Json, "Room", "100") { url, headers ->
                assertEquals("https://recent-messages.robotty.de/api/v2/recent-messages/room?limit=100", url)
                assertEquals("no-cache, no-store", headers["Cache-Control"])
                requests++
                response
            }
            assertEquals(1, requests)
        }
    }

    @Test fun rejoinUsesOnlyNewerSnapshot() = runTest {
        var requests = 0
        val result = loadRecentHistory(Json, "room", "100") { _, _ ->
            if (++requests == 1) stale else fresh
        }
        assertEquals(2, requests)
        assertEquals("@rm-received-ts=200 :b PRIVMSG #room newer", result.messages.single())
    }

    @Test fun secondRequestCannotDiscardUsableHistory() = runTest {
        for (reply in listOf(stale, HttpResult(503, ""), HttpResult(200, "{}"), HttpResult(200, """{"messages":[]}"""), null)) {
            var requests = 0
            val result = loadRecentHistory(Json, "room", "100") { _, _ ->
                if (++requests == 1) stale else reply ?: run { delay(10_000); fresh }
            }
            assertEquals(2, requests)
            assertEquals("@rm-received-ts=100 :a PRIVMSG #room older", result.messages.single())
        }
    }
}
