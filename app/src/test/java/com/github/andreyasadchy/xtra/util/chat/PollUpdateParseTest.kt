package com.github.andreyasadchy.xtra.util.chat

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** PubSub poll updates: choice ids to vote with, and the channel-points extra votes setting. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PollUpdateParseTest {

    private fun update(settings: String) = JSONObject(
        """{"type":"POLL_UPDATE","data":{"poll":{"poll_id":"p1","title":"fdgdf&","status":"ACTIVE","duration_seconds":120,
           "remaining_duration_milliseconds":60000,"votes":{"total":3},"settings":$settings,
           "choices":[{"choice_id":"c1","title":"a","votes":{"total":2}},{"choice_id":"c2","title":"b","votes":{"total":1}}]}}}"""
    )

    @Test
    fun `extra votes for channel points and multi choice`() {
        val poll = PubSubUtils.onPollUpdate(update("""{"multi_choice":{"is_enabled":true},"channel_points_votes":{"is_enabled":true,"cost":100}}"""))!!
        assertEquals(100, poll.pointsVoteCost)
        assertTrue(poll.multiChoice)
        assertEquals(120, poll.durationSeconds)
        assertEquals(listOf("c1", "c2"), poll.choices?.map { it.id })
    }

    @Test
    fun `a free-only single choice poll`() {
        val poll = PubSubUtils.onPollUpdate(update("""{"multi_choice":{"is_enabled":false},"channel_points_votes":{"is_enabled":false,"cost":0}}"""))!!
        assertNull(poll.pointsVoteCost)
        assertFalse(poll.multiChoice)
    }
}
