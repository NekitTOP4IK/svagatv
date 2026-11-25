package com.github.andreyasadchy.xtra.svagaplus

import kotlin.math.exp

/**
 * Perceived progress for work of unknown length (the Svaga+ sign-in round trips).
 *
 * Starts slowly and speeds up (ease-in) to [RAMP_TO] over [RAMP_MS], which covers a
 * normal sign-in; a slower one then creeps towards [CREEP_TO] and never reaches the end
 * by itself. The real finish is animated separately, quickly, from wherever this is.
 */
object SvagaFakeProgress {
    const val RAMP_MS = 2_600L
    const val RAMP_TO = 0.82f
    const val CREEP_TO = 0.96f
    private const val CREEP_TAU_MS = 5_000.0

    fun at(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        if (elapsedMs < RAMP_MS) {
            val t = elapsedMs.toFloat() / RAMP_MS
            return RAMP_TO * t * t
        }
        val creep = 1.0 - exp(-(elapsedMs - RAMP_MS) / CREEP_TAU_MS)
        return (RAMP_TO + (CREEP_TO - RAMP_TO) * creep).toFloat()
    }
}
