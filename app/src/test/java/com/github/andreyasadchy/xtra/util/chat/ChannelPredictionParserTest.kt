package com.github.andreyasadchy.xtra.util.chat

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** A chat joined while a prediction is open or waiting for its result still shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChannelPredictionParserTest {

    private fun event(id: String, status: String) = """{"id":"$id","title":"test","status":"$status","createdAt":"2026-11-27T20:00:00Z",
        "predictionWindowSeconds":120,"winningOutcome":null,
        "outcomes":[{"id":"a","title":"yes","totalPoints":500,"totalUsers":3},{"id":"b","title":"no","totalPoints":0,"totalUsers":0}]}"""

    @Test
    fun `a locked prediction waiting for its result is found`() {
        val prediction = ChannelPredictionParser.parse("""{"data":{"channel":{"activePredictionEvents":[],"lockedPredictionEvents":[${event("p1", "LOCKED")}]}}}""")!!
        assertEquals("p1", prediction.id)
        assertEquals("LOCKED", prediction.status)
        assertEquals(listOf("yes", "no"), prediction.outcomes?.map { it.title })
        assertEquals(500, prediction.outcomes?.first()?.totalPoints)
        assertEquals(120, prediction.predictionWindowSeconds)
    }

    @Test
    fun `an open prediction wins over a locked one`() {
        val prediction = ChannelPredictionParser.parse(
            """{"data":{"channel":{"activePredictionEvents":[${event("open", "ACTIVE")}],"lockedPredictionEvents":[${event("old", "LOCKED")}]}}}"""
        )
        assertEquals("open", prediction?.id)
    }

    @Test
    fun `no prediction, no channel or an error gives nothing`() {
        assertNull(ChannelPredictionParser.parse("""{"data":{"channel":{"activePredictionEvents":[],"lockedPredictionEvents":[]}}}"""))
        assertNull(ChannelPredictionParser.parse("""{"data":{"channel":null}}"""))
        assertNull(ChannelPredictionParser.parse("""{"errors":[{"message":"failed integrity check"}]}"""))
        assertNull(ChannelPredictionParser.parse("not json"))
    }
}
