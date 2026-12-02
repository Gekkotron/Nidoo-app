package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import com.gekkotron.nidoo.designsystem.currentFormatLocale
import com.gekkotron.nidoo.feature.alerts.resources.Res
import com.gekkotron.nidoo.feature.alerts.resources.alerts_just_now
import com.gekkotron.nidoo.format.FormatLocale
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The platform's localized, abbreviated "5 min ago" for [then] seen at [now]. */
internal expect fun relativeTime(then: Instant, now: Instant, locale: FormatLocale): String

/** A row's time: "Just now" under a minute (or a little in the future, for a clock that is ahead), then [relativeTime]. */
@Composable
internal fun alertTime(then: Instant, now: Instant): String =
    if (now - then < 60.seconds) stringResource(Res.string.alerts_just_now) else relativeTime(then, now, currentFormatLocale())
