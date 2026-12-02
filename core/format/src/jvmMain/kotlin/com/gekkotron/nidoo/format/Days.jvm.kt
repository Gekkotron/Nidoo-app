package com.gekkotron.nidoo.format

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun zone(timeZoneId: String?): ZoneId = timeZoneId?.let(ZoneId::of) ?: ZoneId.systemDefault()

actual fun localDay(epochSeconds: Long, timeZoneId: String?): LocalDay {
    val date = Instant.ofEpochSecond(epochSeconds).atZone(zone(timeZoneId)).toLocalDate()
    return LocalDay(date.year, date.monthValue, date.dayOfMonth)
}

actual fun formatMediumDate(day: LocalDay, locale: FormatLocale): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale)
        .format(LocalDate.of(day.year, day.month, day.day))

actual fun formatMediumDateTime(epochSeconds: Long, locale: FormatLocale, timeZoneId: String?): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
        .format(Instant.ofEpochSecond(epochSeconds).atZone(zone(timeZoneId)))
