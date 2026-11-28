package com.lankyjames.underscore.ui

import com.lankyjames.underscore.history.Daypart
import com.lankyjames.underscore.history.SceneRef
import com.lankyjames.underscore.history.SceneUsage
import com.lankyjames.underscore.plex.PlexMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {

    private fun usage(title: String, seconds: Long) =
        SceneUsage(SceneRef("srv", "3", title.hashCode().toString(), title, null), seconds, lastPlayedAt = 0)

    private fun video(title: String) = PlexMetadata(ratingKey = title.hashCode().toString(), title = title)

    private val library = listOf(video("Grand Tetons"), video("Starscapes"), video("Night River Campfire"), video("Crackling Fireplace"), video("Forest Waterfall"))

    @Test fun habitWinsOnceItIsLongEnough() {
        val s = Suggestions.pick(Daypart.EVENING, listOf(usage("Grand Tetons", 600)), library)
        assertEquals("Grand Tetons", s.text)
        assertTrue(s.fromHistory)
    }

    @Test fun shortHabitFallsBackToALibraryMatch() {
        val s = Suggestions.pick(Daypart.EVENING, listOf(usage("Grand Tetons", 120)), library)
        assertEquals("Crackling Fireplace", s.text) // "fireplace" is the best evening keyword
        assertFalse(s.fromHistory)
    }

    @Test fun nightPrefersStars() {
        assertEquals("Starscapes", Suggestions.pick(Daypart.NIGHT, emptyList(), library).text)
    }

    @Test fun morningMatchesForest() {
        assertEquals("Forest Waterfall", Suggestions.pick(Daypart.MORNING, emptyList(), library).text)
    }

    @Test fun noMatchGivesTheIdea() {
        assertEquals("a fireplace", Suggestions.pick(Daypart.EVENING, emptyList(), listOf(video("Grand Tetons"))).text)
    }

    @Test fun times() {
        assertEquals("under a minute", ambienceTime(42))
        assertEquals("20m", ambienceTime(20 * 60 + 27))
        assertEquals("2h 5m", ambienceTime(2 * 3600 + 5 * 60))
    }
}
