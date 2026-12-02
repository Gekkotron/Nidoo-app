package com.gekkotron.nidoo.format

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneWithName

private fun zone(timeZoneId: String?): NSTimeZone =
    timeZoneId?.let { NSTimeZone.timeZoneWithName(it) } ?: NSTimeZone.localTimeZone

private fun gregorian(zone: NSTimeZone): NSCalendar {
    val calendar = checkNotNull(NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian))
    calendar.timeZone = zone
    return calendar
}

private data class StyleKey(val locale: String, val zoneName: String, val withTime: Boolean)

private val styleFormatters = FormatterCache<StyleKey, NSDateFormatter>()

private fun styleFormatter(locale: FormatLocale, zone: NSTimeZone, withTime: Boolean): NSDateFormatter =
    styleFormatters.getOrPut(StyleKey(locale.identifier, zone.name, withTime)) {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = if (withTime) NSDateFormatterShortStyle else NSDateFormatterNoStyle
            this.locale = locale.toUserNSLocale()
            timeZone = zone
        }
    }

actual fun localDay(epochSeconds: Long, timeZoneId: String?): LocalDay {
    val calendar = gregorian(zone(timeZoneId))
    val parts = calendar.components(
        NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay,
        fromDate = NSDate.dateWithTimeIntervalSince1970(epochSeconds.toDouble()),
    )
    return LocalDay(parts.year.toInt(), parts.month.toInt(), parts.day.toInt())
}

actual fun formatMediumDate(day: LocalDay, locale: FormatLocale): String {
    // Noon in the system zone, so a DST change never shifts the day.
    val zone = NSTimeZone.localTimeZone
    val parts = NSDateComponents().apply {
        year = day.year.toLong()
        month = day.month.toLong()
        this.day = day.day.toLong()
        hour = 12
    }
    val noon = checkNotNull(gregorian(zone).dateFromComponents(parts))
    return styleFormatter(locale, zone, withTime = false).stringFromDate(noon)
}

actual fun formatMediumDateTime(epochSeconds: Long, locale: FormatLocale, timeZoneId: String?): String =
    styleFormatter(locale, zone(timeZoneId), withTime = true)
        .stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochSeconds.toDouble()))
