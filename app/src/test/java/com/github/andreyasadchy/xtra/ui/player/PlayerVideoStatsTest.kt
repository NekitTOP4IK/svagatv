package com.github.andreyasadchy.xtra.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerVideoStatsTest {

    @Test
    fun `a portrait 16 by 9 player fits the latency and a few more rows`() {
        // 360dp wide phone: a 202dp tall player.
        val rows = PlayerVideoStats.rowsThatFit(heightPx = 202 * 3, density = 3f)
        assertTrue("got $rows", rows in 3..6)
    }

    @Test
    fun `a full screen player fits every row`() {
        assertTrue(PlayerVideoStats.rowsThatFit(heightPx = 390 * 3, density = 3f) >= 6)
    }

    @Test
    fun `a player too small for even one row shows nothing`() {
        assertEquals(0, PlayerVideoStats.rowsThatFit(heightPx = 120 * 3, density = 3f))
        assertEquals(0, PlayerVideoStats.rowsThatFit(heightPx = 0, density = 3f))
    }
}
