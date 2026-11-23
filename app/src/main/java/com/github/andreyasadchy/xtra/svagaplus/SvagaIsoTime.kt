package com.github.andreyasadchy.xtra.svagaplus

/**
 * ISO-8601 date-time to epoch millis without `java.time`, which needs API 26 while
 * the app supports API 23. A missing zone is read as UTC, like the server sends it.
 */
object SvagaIsoTime {

    private val pattern = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[Tt ](\d{2}):(\d{2})(?::(\d{2})(?:[.,](\d+))?)?(?:([Zz])|([+-])(\d{2}):?(\d{2})?)?$""",
    )

    fun parseMillis(raw: String): Long? {
        val m = pattern.matchEntire(raw.trim()) ?: return null
        val g = m.groupValues
        val year = g[1].toInt()
        val month = g[2].toInt()
        val day = g[3].toInt()
        val hour = g[4].toInt()
        val minute = g[5].toInt()
        val second = g[6].takeIf { it.isNotEmpty() }?.toInt() ?: 0
        val millis = g[7].takeIf { it.isNotEmpty() }?.padEnd(3, '0')?.take(3)?.toInt() ?: 0
        if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val offsetMinutes = if (g[9].isNotEmpty()) {
            val sign = if (g[9] == "-") -1 else 1
            val oh = g[10].toInt()
            val om = g[11].takeIf { it.isNotEmpty() }?.toInt() ?: 0
            if (oh > 23 || om > 59) return null
            sign * (oh * 60 + om)
        } else {
            0
        }
        val days = daysFromCivil(year, month, day)
        val seconds = days * 86_400L + hour * 3_600L + minute * 60L + second - offsetMinutes * 60L
        return seconds * 1_000L + millis
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    /** Days since 1970-01-01 for a proleptic Gregorian date (H. Hinnant's algorithm). */
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }
}
