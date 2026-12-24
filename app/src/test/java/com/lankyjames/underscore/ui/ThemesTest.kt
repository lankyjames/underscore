package com.lankyjames.underscore.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ThemesTest {
    private fun on(month: Int, day: Int, year: Int = 2026) = at(LocalDate.of(year, month, day).atTime(12, 0))
    private fun at(time: LocalDateTime) = Themes.seasonal(time)
    private fun at(text: String) = at(LocalDateTime.parse(text))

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

    @Test fun newYearsEveTurnsIntoTheDayAtFive() {
        assertEquals(Themes.Winter, at("2026-12-30T23:59:59"))
        assertEquals(Themes.NewYearsEve, at("2026-12-31T00:00:00"))
        assertEquals(Themes.NewYearsEve, at("2027-01-01T00:00:00"))
        assertEquals(Themes.NewYearsEve, at("2027-01-01T04:59:59"))
        assertEquals(Themes.NewYearsDay, at("2027-01-01T05:00:00"))
        assertEquals(Themes.NewYearsDay, at("2027-01-01T23:59:59"))
        assertEquals(Themes.Winter, at("2027-01-02T00:00:00"))
    }

    @Test fun newYearsEvePickedByHandAlsoTurnsAtFive() {
        fun shown(picked: String, now: String) = Themes.picked("newyearseve", LocalDateTime.parse(picked), LocalDateTime.parse(now))
        assertEquals(Themes.NewYearsEve, shown("2026-12-24T10:00:00", "2027-01-01T04:59:59"))
        assertEquals(Themes.NewYearsDay, shown("2026-12-24T10:00:00", "2027-01-01T05:00:00"))
        assertEquals(Themes.NewYearsDay, shown("2026-12-24T10:00:00", "2027-01-03T09:00:00")) // TV was off
        assertEquals(Themes.NewYearsDay, shown("2027-01-01T01:00:00", "2027-01-01T05:00:00")) // picked after midnight
        assertEquals(Themes.NewYearsEve, shown("2027-01-01T12:00:00", "2027-01-01T12:05:00")) // picked later on: stays
        assertEquals(Themes.Winter, Themes.picked("winter", LocalDateTime.parse("2026-12-24T10:00:00"), LocalDateTime.parse("2027-01-01T05:00:00")))
        assertEquals(Themes.Winter, Themes.picked("winter", null, LocalDateTime.parse("2027-01-01T05:00:00")))
    }

    @Test fun fixedDates() {
        assertNull(on(2, 11)); assertEquals(Themes.Valentines, on(2, 12)); assertEquals(Themes.Valentines, on(2, 14)); assertNull(on(2, 15))
        assertNull(on(3, 14)); assertEquals(Themes.StPatricks, on(3, 15)); assertEquals(Themes.StPatricks, on(3, 17)); assertNull(on(3, 18))
        assertEquals(Themes.Spring, on(4, 21)); assertEquals(Themes.EarthDay, on(4, 22)); assertEquals(Themes.Spring, on(4, 23))
        assertEquals(Themes.Spring, on(6, 18)); assertEquals(Themes.Juneteenth, on(6, 19)); assertEquals(Themes.Spring, on(6, 20))
        assertNull(on(11, 10)); assertEquals(Themes.Veterans, on(11, 11)); assertNull(on(11, 12))
    }

    @Test fun memorialDayWeekend() { // last Monday of May: the 25th in 2026, the 31st in 2027
        assertEquals(Themes.Spring, on(5, 22))
        assertEquals(Themes.Memorial, on(5, 23))
        assertEquals(Themes.Memorial, on(5, 25))
        assertEquals(Themes.Spring, on(5, 26))
        assertEquals(Themes.Memorial, on(5, 31, 2027))
    }

    @Test fun easterMovesEachYear() {
        val sundays = listOf("2024-03-31", "2025-04-20", "2026-04-05", "2027-03-28", "2028-04-16", "2035-03-25", "2038-04-25")
        sundays.map(LocalDate::parse).forEach { assertEquals(it, Themes.easter(it.year)) }
        assertEquals(Themes.Spring, on(4, 2))
        assertEquals(Themes.Easter, on(4, 3))
        assertEquals(Themes.Easter, on(4, 5))
        assertEquals(Themes.Spring, on(4, 6))
        assertEquals(Themes.Easter, on(4, 22, 2057)) // Easter Sunday on Earth Day
    }

    @Test fun everyDayOfTenYearsWorks() {
        var day = LocalDate.of(2026, 1, 1)
        val seen = mutableSetOf<AppTheme?>()
        while (day.year < 2036) { seen += at(day.atTime(3, 0)); seen += at(day.atTime(12, 0)); day = day.plusDays(1) }
        assertEquals(Themes.all.filter { it.holiday || it.season }.toSet(), seen.filterNotNull().toSet())
    }

    @Test fun idsAreUniqueAndDated() {
        assertEquals(Themes.all.size, Themes.all.map { it.id }.toSet().size)
        Themes.all.forEach { assertEquals(it.name, it.holiday || it.season, it.dates != null) }
    }

    /** The promise in AppTheme's comment, for every theme (WCAG ratios). */
    @Test fun everyThemeIsReadable() {
        fun ratio(a: Color, b: Color): Float {
            val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
            return (hi + 0.05f) / (lo + 0.05f)
        }
        val problems = Themes.all.flatMap { theme ->
            val p = theme.palette
            listOf(
                Triple("text on background", ratio(p.linen, p.pine), 14f),
                Triple("secondary on panel", ratio(p.mist, p.surface), 7.5f),
                Triple("accent on background", ratio(p.ember, p.pine), 6f),
                Triple("text on accent", ratio(p.onEmber, p.ember), 6f),
                Triple("error on panel", ratio(AmbiencePalette.Coral, p.surface), 4.5f),
                Triple("connected on panel", ratio(AmbiencePalette.Sage, p.surface), 4.5f),
            ).filter { it.second < it.third }.map { "${theme.name}: ${it.first} ${it.second} < ${it.third}" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
