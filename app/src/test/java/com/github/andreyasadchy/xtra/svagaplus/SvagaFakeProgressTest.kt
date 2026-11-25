package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaFakeProgressTest {

    @Test
    fun startsAtZeroAndNeverFinishesByItself() {
        assertEquals(0f, SvagaFakeProgress.at(0), 0f)
        assertEquals(0f, SvagaFakeProgress.at(-5), 0f)
        assertTrue(SvagaFakeProgress.at(10 * 60_000L) < 1f)
        assertTrue(SvagaFakeProgress.at(10 * 60_000L) <= SvagaFakeProgress.CREEP_TO)
    }

    @Test
    fun startsSlowThenSpeedsUp() {
        val step = SvagaFakeProgress.RAMP_MS / 4
        val first = SvagaFakeProgress.at(step) - SvagaFakeProgress.at(0)
        val last = SvagaFakeProgress.at(4 * step - 1) - SvagaFakeProgress.at(3 * step)
        assertTrue("first quarter $first should move less than the last $last", first < last)
        assertTrue(SvagaFakeProgress.at(SvagaFakeProgress.RAMP_MS / 2) < SvagaFakeProgress.RAMP_TO / 2)
    }

    @Test
    fun neverGoesBackwards() {
        var previous = 0f
        for (ms in 0L..30_000L step 50L) {
            val value = SvagaFakeProgress.at(ms)
            assertTrue("dropped at $ms", value >= previous)
            previous = value
        }
    }

    @Test
    fun reachesRampTargetAtRampEnd() {
        assertEquals(SvagaFakeProgress.RAMP_TO, SvagaFakeProgress.at(SvagaFakeProgress.RAMP_MS), 0.001f)
    }
}
