package com.lankyjames.underscore.spotify

import android.util.Log
import com.lankyjames.underscore.history.PlayHistory
import com.lankyjames.underscore.history.SpotifyContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * "Level 1.5": the Spotify playlists, albums and artists seen playing on the Shield, kept in
 * the on-device database for the dashboard's "Recently on Spotify" row and for scenes.
 *
 * Names and covers come from Spotify's public oEmbed endpoint (open.spotify.com/oembed), which
 * needs no account or Client ID; only the playlist's public link is sent. Looked up once per
 * context and cached. Liked Songs has no public link, so it's named locally.
 */
class SpotifyLibrary(
    private val history: PlayHistory,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val _changed = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    /** The recent list changed (something new started playing, or a name was looked up). */
    val changed: SharedFlow<Unit> = _changed.asSharedFlow()

    private val json = Json { ignoreUnknownKeys = true }

    /** Records each context when it starts playing. */
    fun start() {
        scope.launch {
            SpotifyNowPlaying.state
                .map { np -> np?.takeIf { it.isPlaying }?.contextUri }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { uri ->
                    runCatching { history.recordSpotifyContext(uri) }
                    info(uri)
                    _changed.tryEmit(Unit)
                }
        }
    }

    /** The context with its name and cover, looking them up if they aren't cached yet. */
    suspend fun info(uri: String): SpotifyContext {
        val cached = runCatching { history.spotifyContext(uri) }.getOrNull()
        if (cached?.name != null) return cached
        val (name, image) = lookup(uri) ?: return cached ?: SpotifyContext(uri, null, null, System.currentTimeMillis())
        runCatching { history.setSpotifyContextInfo(uri, name, image) }
        _changed.tryEmit(Unit)
        return (cached ?: SpotifyContext(uri, null, null, System.currentTimeMillis())).copy(name = name, image = image)
    }

    private suspend fun lookup(uri: String): Pair<String, String?>? {
        if (uri.endsWith(":collection")) return "Liked Songs" to null
        val parts = uri.split(':') // spotify:<type>:<id>
        if (parts.size != 3 || parts[0] != "spotify") return null
        val link = "https://open.spotify.com/${parts[1]}/${parts[2]}"
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://open.spotify.com/oembed".toHttpUrl().newBuilder().addQueryParameter("url", link).build()
                http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val e = json.decodeFromString<OEmbed>(resp.body.string())
                    e.title to e.thumbnailUrl
                }
            }.onSuccess { Log.i(TAG, "Spotify: '${it.first}' ($uri)") }
                .onFailure { Log.w(TAG, "Spotify name lookup failed for $uri: ${it.message}") }
                .getOrNull()
        }
    }

    @Serializable
    private data class OEmbed(
        val title: String,
        @kotlinx.serialization.SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    )

    private companion object {
        const val TAG = "Underscore"
    }
}
