package com.gekkotron.nidoo.feature.alerts.ui

import com.gekkotron.nidoo.format.FormatLocale
import com.gekkotron.nidoo.format.toUserNSLocale
import platform.Foundation.NSDate
import platform.Foundation.NSRelativeDateTimeFormatter
import platform.Foundation.NSRelativeDateTimeFormatterUnitsStyleShort
import platform.Foundation.dateWithTimeIntervalSince1970
import kotlin.time.Instant

// Short, not Abbreviated: Foundation's abbreviated style is the narrow one ("5m ago", "-5 min"), while Android's
// FORMAT_ABBREV_RELATIVE matches the short one ("5 min. ago", "il y a 5 min").
internal actual fun relativeTime(then: Instant, now: Instant, locale: FormatLocale): String {
    val formatter = NSRelativeDateTimeFormatter().apply {
        unitsStyle = NSRelativeDateTimeFormatterUnitsStyleShort
        this.locale = locale.toUserNSLocale()
    }
    return formatter.localizedStringForDate(then.toNSDate(), relativeToDate = now.toNSDate())
}

private fun Instant.toNSDate(): NSDate = NSDate.dateWithTimeIntervalSince1970(toEpochMilliseconds() / 1000.0)
