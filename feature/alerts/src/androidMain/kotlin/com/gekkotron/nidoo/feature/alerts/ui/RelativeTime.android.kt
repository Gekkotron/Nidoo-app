package com.gekkotron.nidoo.feature.alerts.ui

import android.text.format.DateUtils
import com.gekkotron.nidoo.format.FormatLocale
import kotlin.time.Instant

// DateUtils follows the app's configured language by itself; the locale is not needed.
internal actual fun relativeTime(then: Instant, now: Instant, locale: FormatLocale): String =
    DateUtils.getRelativeTimeSpanString(
        then.toEpochMilliseconds(), now.toEpochMilliseconds(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
