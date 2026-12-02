package com.gekkotron.nidoo.format

/** A calendar day (proleptic Gregorian), [month] 1..12 and [day] 1..31. */
data class LocalDay(val year: Int, val month: Int, val day: Int) {
    /** Days since 1970-01-01, by the days-from-civil algorithm. */
    val epochDay: Long
        get() {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val mp = (month + 9) % 12
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097 + doe - 719468
        }
}

/** The calendar day of an instant in [timeZoneId], or the system zone when null. */
expect fun localDay(epochSeconds: Long, timeZoneId: String? = null): LocalDay

/** [day] as a medium date (`Dec 2, 2025`) in [locale]. */
expect fun formatMediumDate(day: LocalDay, locale: FormatLocale): String

/** An instant as a medium date and a short time in [locale]; a null [timeZoneId] means the system zone. */
expect fun formatMediumDateTime(epochSeconds: Long, locale: FormatLocale, timeZoneId: String? = null): String
