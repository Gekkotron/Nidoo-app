package com.gekkotron.nidoo.feature.alerts.ui

import com.gekkotron.nidoo.format.FormatLocale
import com.gekkotron.nidoo.format.toUserNSLocale
import platform.Foundation.NSDate
import platform.Foundation.NSRelativeDateTimeFormatter
import platform.Foundation.NSRelativeDateTimeFormatterUnitsStyleAbbreviated
import platform.Foundation.dateWithTimeIntervalSince1970
import kotlin.time.Instant

internal actual fun relativeTime(then: Instant, now: Instant, locale: FormatLocale): String {
    val formatter = NSRelativeDateTimeFormatter().apply {
        unitsStyle = NSRelativeDateTimeFormatterUnitsStyleAbbreviated
        this.locale = locale.toUserNSLocale()
    }
    return formatter.localizedStringForDate(then.toNSDate(), relativeToDate = now.toNSDate())
}

private fun Instant.toNSDate(): NSDate = NSDate.dateWithTimeIntervalSince1970(toEpochMilliseconds() / 1000.0)
