package com.lankyjames.underscore.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ThemesTest {
    private fun on(month: Int, day: Int) = Themes.seasonal(LocalDate.of(2026, month, day))

    @Test fun halloweenAllOctober() {
        assertEquals(Themes.Halloween, on(10, 1))
        assertEquals(Themes.Halloween, on(10, 31))
        assertNull(on(11, 1))
    }

    @Test fun winterFromDecemberToTwelfthNight() {
        assertNull(on(11, 30))
        assertEquals(Themes.Winter, on(12, 1))
        assertEquals(Themes.Winter, on(1, 6))
        assertNull(on(1, 7))
    }

    @Test fun unknownIdFallsBackToMidnight() {
        assertEquals(Themes.Midnight, Themes.byId("nope"))
        assertEquals(Themes.Harbor, Themes.byId("harbor"))
    }
}
