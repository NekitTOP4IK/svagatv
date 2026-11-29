package com.github.andreyasadchy.xtra.util

import android.content.Context
import com.github.andreyasadchy.xtra.R
import kotlin.math.abs

/** Watch-time durations in the app's language ("1 ч 5 мин", "30 мин"), for the stats screen. */
object DurationText {

    /** Hours and minutes, minutes alone under an hour. */
    fun short(context: Context, totalSeconds: Long): String {
        val seconds = abs(totalSeconds)
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        return when {
            hours > 0 && minutes > 0 -> context.getString(R.string.duration_hours_minutes, hours, minutes)
            hours > 0 -> context.getString(R.string.duration_hours, hours.toString())
            else -> context.getString(R.string.duration_minutes, minutes.toString())
        }
    }

    /** A chart axis step: seconds, minutes or hours, with one decimal when needed. */
    fun axis(context: Context, seconds: Long): String = when {
        seconds < 60 -> context.getString(R.string.duration_seconds, seconds.toString())
        seconds < 3600 && seconds % 60 == 0L -> context.getString(R.string.duration_minutes, (seconds / 60).toString())
        seconds < 3600 -> context.getString(R.string.duration_minutes, String.format(java.util.Locale.getDefault(), "%.1f", seconds / 60f))
        seconds % 3600 == 0L -> context.getString(R.string.duration_hours, (seconds / 3600).toString())
        else -> context.getString(R.string.duration_hours, String.format(java.util.Locale.getDefault(), "%.1f", seconds / 3600f))
    }
}
