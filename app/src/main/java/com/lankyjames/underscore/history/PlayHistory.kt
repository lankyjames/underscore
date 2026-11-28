package com.lankyjames.underscore.history

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** The Plex item a session played, enough to show it again without a server round trip. */
data class SceneRef(
    val serverId: String,
    val libraryKey: String?,
    val ratingKey: String,
    val title: String,
    /** Plex thumb path (e.g. /library/metadata/1/thumb/2), for the photo transcoder. */
    val thumb: String?,
)

/**
 * A saved scene: a video plus the ambience volume it plays at, under a name the user can
 * change, and optionally the Spotify playlist that was playing ("Level 1.5": started through
 * Spotify's own media session, no Web API).
 */
data class SavedScene(
    val id: Long,
    val name: String,
    val video: SceneRef,
    val volumePercent: Int,
    val createdAt: Long,
    /** The Spotify playlist/album/artist playing when it was saved, started with the scene. */
    val spotifyUri: String? = null,
    val spotifyName: String? = null,
    val spotifyImage: String? = null,
)

/** A Spotify playlist, album or artist seen playing on the Shield (via Level 1). */
data class SpotifyContext(val uri: String, val name: String?, val image: String?, val lastPlayedAt: Long) {
    /** "Playlist", "Album", "Artist", … from the URI. */
    val kind: String
        get() = when {
            uri.endsWith(":collection") -> "Liked Songs"
            else -> uri.split(':').getOrNull(1)?.replaceFirstChar { it.uppercase() } ?: "Spotify"
        }
}

/** One scene's total over some period. */
data class SceneUsage(val scene: SceneRef, val seconds: Long, val lastPlayedAt: Long)

enum class Daypart(val label: String) {
    MORNING("Morning"),
    AFTERNOON("Afternoon"),
    EVENING("Evening"),
    NIGHT("Night");

    companion object {
        /** Morning 5–12, afternoon 12–17, evening 17–22, night 22–5 (local time). */
        fun of(hour: Int): Daypart = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }
    }
}

/**
 * On-device play history and saved scenes. History is one row per playback session, with the seconds the video was
 * actually playing. It feeds the dashboard's Recent row, stats and time-of-day suggestions.
 *
 * Plain framework SQLite (no Room/KSP: one table doesn't justify a code generator next to our
 * pinned Kotlin/AGP). The database is excluded from backups and device transfer
 * (data_extraction_rules.xml, allowBackup=false) and never leaves the device.
 */
class PlayHistory(context: Context) {

    private val helper = Helper(context.applicationContext)

    /** Starts a session row; returns its id. */
    suspend fun startSession(scene: SceneRef, startedAt: Long, volumePercent: Int): Long = io {
        helper.writableDatabase.insertOrThrow(
            TABLE,
            null,
            ContentValues().apply {
                put("server_id", scene.serverId)
                put("library_key", scene.libraryKey)
                put("rating_key", scene.ratingKey)
                put("title", scene.title)
                put("thumb", scene.thumb)
                put("started_at", startedAt)
                put("updated_at", startedAt)
                put("played_seconds", 0)
                put("spotify_seconds", 0)
                put("volume_percent", volumePercent)
            },
        )
    }

    /**
     * Saves a session's running totals (called periodically and when it ends). Totals only
     * grow, so MAX() keeps a late-arriving older save from overwriting a newer one.
     */
    suspend fun updateSession(id: Long, playedSeconds: Long, spotifySeconds: Long, volumePercent: Int, now: Long) = io {
        helper.writableDatabase.execSQL(
            "UPDATE $TABLE SET played_seconds = MAX(played_seconds, ?), spotify_seconds = MAX(spotify_seconds, ?), " +
                "volume_percent = ?, updated_at = ? WHERE id = ?",
            arrayOf<Any>(playedSeconds, spotifySeconds, volumePercent, now, id),
        )
    }

    /** One-line overview for the log: sessions, this week, most used (30 days), recent, by daypart. */
    suspend fun summary(): String {
        val monthAgo = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
        val recent = recentScenes(5)
        val most = mostUsedScene(monthAgo)
        val parts = usageByDaypart(monthAgo)
        return "History: ${sessionCount()} session(s); this week ${hours(secondsThisWeek())}; " +
            "most used (30 days): ${most?.let { "'${it.scene.title}' ${hours(it.seconds)}" } ?: "none"}; " +
            "recent: ${recent.joinToString { "'${it.scene.title}'" }.ifEmpty { "none" }}; " +
            "by daypart: ${Daypart.entries.mapNotNull { d -> parts[d]?.firstOrNull()?.let { "${d.label} '${it.scene.title}' ${hours(it.seconds)}" } }.joinToString().ifEmpty { "none" }}"
    }

    private fun hours(seconds: Long): String =
        if (seconds < 3600) "${seconds / 60}m ${seconds % 60}s" else "%.1f h".format(seconds / 3600.0)

    /** Drops a session that never actually played (failed start, immediate Back). */
    suspend fun deleteSession(id: Long) = io {
        helper.writableDatabase.delete(TABLE, "id = ?", arrayOf(id.toString()))
    }

    // ---- Saved scenes ------------------------------------------------------------------------

    /** Saved scenes on [serverId], in the order they were saved. */
    suspend fun savedScenes(serverId: String): List<SavedScene> = io {
        helper.readableDatabase.rawQuery(
            "SELECT server_id, library_key, rating_key, title, thumb, id, name, volume_percent, created_at, spotify_uri, spotify_name, spotify_image " +
                "FROM $SCENES WHERE server_id = ? ORDER BY created_at, id",
            arrayOf(serverId),
        ).use { c ->
            generateSequence { if (c.moveToNext()) c else null }.map {
                SavedScene(
                    id = it.getLong(5),
                    name = it.getString(6),
                    video = scene(it),
                    volumePercent = it.getInt(7),
                    createdAt = it.getLong(8),
                    spotifyUri = it.getString(9),
                    spotifyName = it.getString(10),
                    spotifyImage = it.getString(11),
                )
            }.toList()
        }
    }

    suspend fun addScene(
        name: String,
        video: SceneRef,
        volumePercent: Int,
        spotify: SpotifyContext? = null,
        now: Long = System.currentTimeMillis(),
    ): Long = io {
        helper.writableDatabase.insertOrThrow(
            SCENES,
            null,
            ContentValues().apply {
                put("name", name)
                put("server_id", video.serverId)
                put("library_key", video.libraryKey)
                put("rating_key", video.ratingKey)
                put("title", video.title)
                put("thumb", video.thumb)
                put("volume_percent", volumePercent)
                put("created_at", now)
                put("spotify_uri", spotify?.uri)
                put("spotify_name", spotify?.name)
                put("spotify_image", spotify?.image)
            },
        )
    }

    /** Sets or clears ([spotify] null) a scene's playlist. */
    suspend fun setSceneSpotify(id: Long, spotify: SpotifyContext?) = io {
        helper.writableDatabase.update(
            SCENES,
            ContentValues().apply {
                put("spotify_uri", spotify?.uri)
                put("spotify_name", spotify?.name)
                put("spotify_image", spotify?.image)
            },
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    // ---- Spotify contexts seen playing ----------------------------------------------------------

    /** Notes that [uri] is playing now (keeps any name/cover already looked up). */
    suspend fun recordSpotifyContext(uri: String, now: Long = System.currentTimeMillis()) = io {
        // Update, else insert: UPSERT needs SQLite 3.24, newer than Android 9's.
        val db = helper.writableDatabase
        db.execSQL("UPDATE $CONTEXTS SET last_played_at = ?, plays = plays + 1 WHERE uri = ?", arrayOf<Any>(now, uri))
        db.insertWithOnConflict(
            CONTEXTS,
            null,
            ContentValues().apply {
                put("uri", uri)
                put("last_played_at", now)
                put("plays", 1)
            },
            SQLiteDatabase.CONFLICT_IGNORE,
        )
    }

    suspend fun setSpotifyContextInfo(uri: String, name: String?, image: String?) = io {
        helper.writableDatabase.update(
            CONTEXTS,
            ContentValues().apply {
                put("name", name)
                put("image", image)
            },
            "uri = ?",
            arrayOf(uri),
        )
    }

    suspend fun spotifyContext(uri: String): SpotifyContext? = io {
        helper.readableDatabase.rawQuery("SELECT uri, name, image, last_played_at FROM $CONTEXTS WHERE uri = ?", arrayOf(uri))
            .use { c -> if (c.moveToFirst()) SpotifyContext(c.getString(0), c.getString(1), c.getString(2), c.getLong(3)) else null }
    }

    /** Most recently played Spotify contexts, newest first. */
    suspend fun recentSpotifyContexts(limit: Int = 12): List<SpotifyContext> = io {
        helper.readableDatabase.rawQuery(
            "SELECT uri, name, image, last_played_at FROM $CONTEXTS ORDER BY last_played_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c -> generateSequence { if (c.moveToNext()) c else null }.map { SpotifyContext(it.getString(0), it.getString(1), it.getString(2), it.getLong(3)) }.toList() }
    }

    suspend fun renameScene(id: Long, name: String) = io {
        helper.writableDatabase.update(SCENES, ContentValues().apply { put("name", name) }, "id = ?", arrayOf(id.toString()))
    }

    suspend fun deleteScene(id: Long) = io {
        helper.writableDatabase.delete(SCENES, "id = ?", arrayOf(id.toString()))
    }

    /** Most recently played distinct scenes, newest first. */
    suspend fun recentScenes(limit: Int = 10): List<SceneUsage> = io {
        // SQLite: bare columns in an aggregate query come from the row that produced MAX().
        helper.readableDatabase.rawQuery(
            """
            SELECT server_id, library_key, rating_key, title, thumb, MAX(started_at) AS last, SUM(played_seconds)
            FROM $TABLE WHERE played_seconds > 0
            GROUP BY server_id, rating_key ORDER BY last DESC LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString()),
        ).use { c -> generateSequence { if (c.moveToNext()) c else null }.map { usage(it) }.toList() }
    }

    /** Seconds of ambience played since the start of this calendar week (locale's first day). */
    suspend fun secondsThisWeek(zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): Long {
        val firstDay: DayOfWeek = WeekFields.of(locale).firstDayOfWeek
        val start = LocalDate.now(zone).with(TemporalAdjusters.previousOrSame(firstDay)).atStartOfDay(zone).toInstant().toEpochMilli()
        return secondsSince(start)
    }

    suspend fun secondsSince(sinceMs: Long): Long = io {
        helper.readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(played_seconds), 0) FROM $TABLE WHERE started_at >= ?",
            arrayOf(sinceMs.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    /** The scene with the most played time since [sinceMs], or null without history. */
    suspend fun mostUsedScene(sinceMs: Long, serverId: String? = null): SceneUsage? = io {
        helper.readableDatabase.rawQuery(
            """
            SELECT server_id, library_key, rating_key, title, thumb, MAX(started_at), SUM(played_seconds) AS total
            FROM $TABLE WHERE started_at >= ? AND played_seconds > 0 AND (? = '' OR server_id = ?)
            GROUP BY server_id, rating_key ORDER BY total DESC LIMIT 1
            """.trimIndent(),
            arrayOf(sinceMs.toString(), serverId.orEmpty(), serverId.orEmpty()), // SQLite can't bind null
        ).use { c -> if (c.moveToFirst()) usage(c) else null }
    }

    /**
     * Played time per daypart (by each session's local start hour) and scene, since [sinceMs],
     * most-played first within each daypart. Basis for "Evening: Crackling Fireplace".
     */
    suspend fun usageByDaypart(sinceMs: Long, zone: ZoneId = ZoneId.systemDefault()): Map<Daypart, List<SceneUsage>> = io {
        data class Row(val scene: SceneRef, val startedAt: Long, val seconds: Long)
        val rows = helper.readableDatabase.rawQuery(
            "SELECT server_id, library_key, rating_key, title, thumb, started_at, played_seconds FROM $TABLE WHERE started_at >= ? AND played_seconds > 0",
            arrayOf(sinceMs.toString()),
        ).use { c ->
            generateSequence { if (c.moveToNext()) c else null }
                .map { Row(scene(it), it.getLong(5), it.getLong(6)) }
                .toList()
        }
        rows.groupBy { Daypart.of(Instant.ofEpochMilli(it.startedAt).atZone(zone).hour) }
            .mapValues { (_, inPart) ->
                inPart.groupBy { it.scene.serverId to it.scene.ratingKey }
                    .map { (_, sessions) ->
                        val latest = sessions.maxBy { it.startedAt }
                        SceneUsage(latest.scene, sessions.sumOf { it.seconds }, latest.startedAt)
                    }
                    .sortedByDescending { it.seconds }
            }
    }

    suspend fun sessionCount(): Long = io {
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    private fun scene(c: android.database.Cursor) = SceneRef(
        serverId = c.getString(0),
        libraryKey = c.getString(1),
        ratingKey = c.getString(2),
        title = c.getString(3),
        thumb = c.getString(4),
    )

    private fun usage(c: android.database.Cursor) = SceneUsage(scene(c), seconds = c.getLong(6), lastPlayedAt = c.getLong(5))

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "play_history.db", null, 3) {
        override fun onCreate(db: SQLiteDatabase) {
            createSessions(db)
            createScenes(db)
            addSpotify(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) createScenes(db)
            if (oldVersion < 3) addSpotify(db)
        }

        /** Version 3: a scene's playlist name/cover, and the Spotify contexts seen playing. */
        private fun addSpotify(db: SQLiteDatabase) {
            db.execSQL("ALTER TABLE $SCENES ADD COLUMN spotify_name TEXT")
            db.execSQL("ALTER TABLE $SCENES ADD COLUMN spotify_image TEXT")
            db.execSQL(
                """
                CREATE TABLE $CONTEXTS (
                    uri TEXT PRIMARY KEY,
                    name TEXT,
                    image TEXT,
                    last_played_at INTEGER NOT NULL,
                    plays INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
        }

        /** Version 2: saved scenes, in the same on-device database as the history. */
        private fun createScenes(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $SCENES (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    server_id TEXT NOT NULL,
                    library_key TEXT,
                    rating_key TEXT NOT NULL,
                    title TEXT NOT NULL,
                    thumb TEXT,
                    volume_percent INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    spotify_uri TEXT
                )
                """.trimIndent(),
            )
        }

        private fun createSessions(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    server_id TEXT NOT NULL,
                    library_key TEXT,
                    rating_key TEXT NOT NULL,
                    title TEXT NOT NULL,
                    thumb TEXT,
                    started_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    played_seconds INTEGER NOT NULL DEFAULT 0,
                    spotify_seconds INTEGER NOT NULL DEFAULT 0,
                    volume_percent INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_play_session_started ON $TABLE(started_at)")
            db.execSQL("CREATE INDEX idx_play_session_scene ON $TABLE(server_id, rating_key)")
        }
    }

    private companion object {
        const val TABLE = "play_session"
        const val SCENES = "saved_scene"
        const val CONTEXTS = "spotify_context"
    }
}
