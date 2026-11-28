package com.lankyjames.underscore.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ThemesTest {
    private fun on(month: Int, day: Int, year: Int = 2026) = Themes.seasonal(LocalDate.of(year, month, day))

    @Test fun mlkLongWeekend() { // third Monday of January 2026 is the 19th
        assertNull(on(1, 16))
        assertEquals(Themes.Mlk, on(1, 17))
        assertEquals(Themes.Mlk, on(1, 19))
        assertNull(on(1, 20))
    }

    @Test fun independenceDay() {
        assertEquals(Themes.Summer, on(7, 1))
        assertEquals(Themes.July4, on(7, 4))
        assertEquals(Themes.July4, on(7, 5))
        assertEquals(Themes.Summer, on(7, 6))
    }

    @Test fun laborDayWeekend() { // first Monday of September 2026 is the 7th
        assertEquals(Themes.Summer, on(9, 4))
        assertEquals(Themes.Labor, on(9, 5))
        assertEquals(Themes.Labor, on(9, 7))
        assertEquals(Themes.Summer, on(9, 8))
    }

    @Test fun indigenousPeoplesDayBeatsHalloween() { // second Monday of October 2026 is the 12th
        assertEquals(Themes.Halloween, on(10, 9))
        assertEquals(Themes.Indigenous, on(10, 10))
        assertEquals(Themes.Indigenous, on(10, 12))
        assertEquals(Themes.Halloween, on(10, 13))
        assertEquals(Themes.Halloween, on(10, 31))
    }

    @Test fun thanksgivingWeek() { // fourth Thursday of November 2026 is the 26th
        assertNull(on(11, 22))
        assertEquals(Themes.Thanksgiving, on(11, 23))
        assertEquals(Themes.Thanksgiving, on(11, 29))
        assertNull(on(11, 30))
        assertEquals(Themes.Thanksgiving, on(11, 28, 2027)) // 2027: the 25th
    }

    @Test fun winterFromDecemberToTwelfthNight() {
        assertEquals(Themes.Winter, on(12, 1))
        assertEquals(Themes.Winter, on(1, 6))
        assertNull(on(1, 7))
    }

    @Test fun springAndSummerSeasons() {
        assertNull(on(3, 19))
        assertEquals(Themes.Spring, on(3, 20))
        assertEquals(Themes.Spring, on(6, 20))
        assertEquals(Themes.Summer, on(6, 21))
        assertEquals(Themes.Summer, on(9, 22))
        assertNull(on(9, 23))
    }

    @Test fun holidaysWinInsideSeasons() {
        assertEquals(Themes.Summer, on(7, 1))
        assertEquals(Themes.July4, on(7, 4)) // Independence Day beats Summer
        assertEquals(Themes.Labor, on(9, 7)) // Labor Day weekend beats Summer
        assertEquals(Themes.Summer, on(9, 8))
    }

    @Test fun unknownIdFallsBackToMidnight() {
        assertEquals(Themes.Midnight, Themes.byId("nope"))
        assertEquals(Themes.Harbor, Themes.byId("harbor"))
    }
}
