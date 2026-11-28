package com.lankyjames.underscore.ui

import com.lankyjames.underscore.history.Daypart
import com.lankyjames.underscore.history.SceneUsage
import com.lankyjames.underscore.plex.PlexMetadata

/** The dashboard's quiet stats line. */
data class DashboardStats(
    /** Ambience actually played since the start of this calendar week. */
    val weekSeconds: Long,
    /** Most played scene over the last 30 days, on this server. */
    val mostUsed: SceneUsage?,
    val suggestion: Suggestion,
)

/**
 * "Evening: Crackling Fireplace". From what's actually played at this time of day once there's
 * enough history, otherwise a sensible default: a library video whose title fits the time of
 * day, or just the idea ("a fireplace").
 */
data class Suggestion(val daypart: Daypart, val text: String, val fromHistory: Boolean)

enum class ServerStatus { CHECKING, REACHABLE, UNREACHABLE }

object Suggestions {
    /** Played time at this daypart (60 days) that counts as a habit rather than a one-off. */
    const val MIN_HABIT_SECONDS = 5 * 60L

    private val keywords = mapOf(
        Daypart.MORNING to listOf("bird", "forest", "waterfall", "stream", "river", "meadow"),
        Daypart.AFTERNOON to listOf("rain", "waterfall", "ocean", "beach", "wave", "forest"),
        Daypart.EVENING to listOf("fireplace", "fire", "campfire"),
        Daypart.NIGHT to listOf("star", "night", "rain", "fire"),
    )

    private val ideas = mapOf(
        Daypart.MORNING to "birdsong or a forest",
        Daypart.AFTERNOON to "rain or running water",
        Daypart.EVENING to "a fireplace",
        Daypart.NIGHT to "rain or a starry sky",
    )

    fun pick(daypart: Daypart, habit: List<SceneUsage>, library: List<PlexMetadata>): Suggestion {
        habit.firstOrNull()?.takeIf { it.seconds >= MIN_HABIT_SECONDS }?.let {
            return Suggestion(daypart, it.scene.title, fromHistory = true)
        }
        val words = keywords.getValue(daypart)
        // Earlier keywords are better fits, so search keyword by keyword.
        val match = words.firstNotNullOfOrNull { word -> library.firstOrNull { it.title.contains(word, ignoreCase = true) } }
        return Suggestion(daypart, match?.title ?: ideas.getValue(daypart), fromHistory = false)
    }
}

/** "2h 15m", "45m", "under a minute". */
fun ambienceTime(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600}h ${seconds % 3600 / 60}m"
    seconds >= 60 -> "${seconds / 60}m"
    else -> "under a minute"
}
