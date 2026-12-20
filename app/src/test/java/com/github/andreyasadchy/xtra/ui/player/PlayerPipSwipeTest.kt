package com.github.andreyasadchy.xtra.ui.player

import org.junit.Assert.*
import org.junit.Test

class PlayerPipSwipeTest {
    private val swipe = PlayerPipSwipe(8, 1f)

    @Test fun verticalSwipeWorksAcrossPortraitAndInLandscapeCenter() {
        for ((portrait, x) in listOf(true to .1f, true to .85f, false to .5f)) {
            swipe.start(50f, 20f, x, portrait, true)
            assertNull(swipe.move(52f, 23f))
            assertEquals(120f, swipe.move(55f, 140f))
            assertTrue(swipe.finish(55f, 140f, 1080))
        }
    }

    @Test fun preservesSidesSystemEdgesAndHorizontalGestures() {
        for (x in listOf(.1f, .9f)) {
            swipe.start(0f, 0f, x, false, true)
            assertNull(swipe.move(0f, 200f))
        }
        swipe.start(0f, 0f, .5f, true, false)
        assertNull(swipe.move(0f, 200f))
        swipe.start(0f, 0f, .5f, true, true)
        assertNull(swipe.move(30f, 20f))
        assertNull(swipe.move(30f, 200f))
    }

    @Test fun shortReversedAndCancelledSwipesStayInPlayer() {
        for (end in listOf(10f, -100f, 200f)) {
            swipe.start(0f, 0f, .5f, false, true)
            swipe.move(0f, 70f)
            if (end == 200f) swipe.cancel()
            assertFalse(swipe.finish(0f, end, 300))
        }
    }
}
