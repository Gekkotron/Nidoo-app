package com.gekkotron.nidoo.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DaysTest {
    private val en = formatLocale("en-US")
    private val fr = formatLocale("fr-FR")

    @Test fun epochDayCountsFrom1970() {
        assertEquals(0L, LocalDay(1970, 1, 1).epochDay)
        assertEquals(20424L, LocalDay(2025, 12, 2).epochDay)
        assertEquals(-1L, LocalDay(1969, 12, 31).epochDay)
    }

    @Test fun localDayUsesTheGivenZone() {
        assertEquals(LocalDay(2025, 12, 2), localDay(1764631800L, "Europe/Paris"))
        assertEquals(LocalDay(2025, 12, 1), localDay(1764631800L, "UTC"))
    }

    @Test fun mediumDateInEnglish() {
        assertEquals("Dec 2, 2025", formatMediumDate(LocalDay(2025, 12, 2), en))
    }

    @Test fun mediumDateInFrench() {
        val text = formatMediumDate(LocalDay(2025, 12, 2), fr)
        assertTrue("2" in text && "déc" in text && "2025" in text, text)
    }

    @Test fun mediumDateTimeHasDateAndTime() {
        val text = formatMediumDateTime(1764631800L, en, "UTC")
        assertTrue("Dec 1, 2025" in text && "11:30" in text, text)
    }
}
