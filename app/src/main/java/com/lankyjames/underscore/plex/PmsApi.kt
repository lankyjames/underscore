package com.lankyjames.underscore.plex

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Calls to one Plex Media Server over the connection chosen in [ServerConnector]. */
class PmsApi(
    private val http: OkHttpClient,
    private val info: PlexClientInfo,
    val connection: ServerConnection,
) {
    data class Page(val items: List<PlexMetadata>, val totalSize: Int?)

    /**
     * A light reachability check for the dashboard: `GET /identity` (tiny, no library work)
     * with a short timeout. True on HTTP 200; false on any error or timeout.
     */
    suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url("${connection.uri}/identity")
        info.applyTo(builder, connection.accessToken)
        runCatching {
            pingClient.newCall(builder.build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private val pingClient by lazy { http.newBuilder().callTimeout(6, TimeUnit.SECONDS).build() }

    /** `GET /library/sections/all`, filtered to movie and show libraries. */
    suspend fun videoLibraries(): List<LibrarySection> =
        get<SectionsResponse>("/library/sections/all").container.directories.filter { it.isVideo }

    /**
     * One page of `GET /library/sections/{key}/all?type=N`, paged with the
     * X-Plex-Container-Start/Size headers. The server may page differently than asked, so the
     * caller advances by the number of items actually returned.
     */
    suspend fun itemsPage(section: LibrarySection, start: Int, size: Int): Page {
        val sort = if (section.type == "show") "" else "&sort=titleSort"
        val body = get<MetadataResponse>(
            "/library/sections/${section.key}/all?type=${section.itemType}$sort",
            "X-Plex-Container-Start" to start.toString(),
            "X-Plex-Container-Size" to size.toString(),
        ).container
        return Page(body.metadata, body.totalSize)
    }

    /** `GET /library/metadata/{ratingKey}`: full item including Media → Part → Stream. */
    suspend fun metadata(ratingKey: String): PlexMetadata? =
        get<MetadataResponse>("/library/metadata/$ratingKey").container.metadata.firstOrNull()

    // ---- Playback -------------------------------------------------------------------------

    /** Direct play: the part's own URL. The token goes in a header, not the URL. */
    fun directPlayUrl(part: PlexPart): String = "${connection.uri}${part.key}"

    /**
     * Headers for every media request ExoPlayer makes (client X-Plex-* headers and token).
     * For a transcode, also the session id and the Generic client profile.
     */
    fun playbackHeaders(transcodeSession: String? = null): Map<String, String> {
        val builder = info.applyTo(Request.Builder().url(connection.uri), connection.accessToken)
        if (transcodeSession != null) {
            builder.header("X-Plex-Session-Identifier", transcodeSession)
            builder.header("X-Plex-Client-Profile-Name", "Generic")
        }
        return builder.build().headers.associate { it.first to it.second }
    }

    /**
     * Asks the server what it would do for an audio-only transcode, before starting one.
     * Logged so we can see "video: copy, audio: transcode".
     */
    internal suspend fun transcodeDecision(ratingKey: String, session: String): DecisionResponse.Container =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(transcodeUrl("decision", ratingKey, session))
                .apply { playbackHeaders(session).forEach { (k, v) -> header(k, v) } }
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body.string()
                if (!resp.isSuccessful) throw PlexHttpException(resp.code, "GET ${request.url.encodedPath} -> ${resp.code}")
                PlexJson.decodeFromString<DecisionResponse>(text).container
            }
        }

    /** HLS playlist URL that starts the audio-only transcode. */
    fun transcodeStartUrl(ratingKey: String, session: String): String =
        transcodeUrl("start.m3u8", ratingKey, session).toString()

    /**
     * Best effort: Plex's spec documents no stop endpoint; this is the one clients commonly
     * use. Afterwards it lists /transcode/sessions and logs whether the session is gone, so
     * the behaviour is verified on the real server rather than assumed.
     */
    fun stopTranscode(session: String) {
        val stop = "${connection.uri}/video/:/transcode/universal/stop".toHttpUrl().newBuilder()
            .addQueryParameter("session", session)
            .build()
        enqueueStatus(stop, session) { stopCode ->
            checkSessionGone(session, "Transcode stop -> HTTP $stopCode", recheck = true)
        }
    }

    /** Logs whether [session] is still in /transcode/sessions; optionally checks again 10 s later. */
    private fun checkSessionGone(session: String, label: String, recheck: Boolean) {
        enqueue("${connection.uri}/transcode/sessions".toHttpUrl(), null) { _, body ->
            val remaining = body?.let { runCatching { PlexJson.decodeFromString<TranscodeSessionsResponse>(it).container.sessions }.getOrNull() }
            val stillThere = remaining?.any { it.key?.contains(session) == true }
            Log.i(TAG, "$label; session still listed: ${stillThere ?: "unknown"} (${remaining?.size ?: "?"} active)")
            if (recheck && stillThere == true) {
                Handler(Looper.getMainLooper()).postDelayed(
                    { checkSessionGone(session, "Transcode stop, 10 s later", recheck = false) },
                    10_000,
                )
            }
        }
    }

    /**
     * Parameters from the PMS spec ("Start A Transcoding Session" / "Make a decision") and the
     * python-plexapi reference client. directStream=1 + directStreamAudio=0 = copy the video,
     * transcode the audio; the profile extra makes the HLS target accept the source video
     * codecs (so it's copied, not re-encoded) and caps AAC at 2 channels.
     */
    private fun transcodeUrl(endpoint: String, ratingKey: String, session: String): HttpUrl =
        "${connection.uri}/video/:/transcode/universal/$endpoint".toHttpUrl().newBuilder()
            .addQueryParameter("path", "/library/metadata/$ratingKey")
            .addQueryParameter("mediaIndex", "0")
            .addQueryParameter("partIndex", "0")
            .addQueryParameter("protocol", "hls")
            .addQueryParameter("directPlay", "0")
            .addQueryParameter("directStream", "1")
            .addQueryParameter("directStreamAudio", "0")
            .addQueryParameter("audioChannelCount", "2")
            // Surround → stereo downmixes come out ~20 dB below music; Spotify drowned them out.
            .addQueryParameter("audioBoost", AUDIO_BOOST_PERCENT.toString())
            .addQueryParameter("videoQuality", "100")
            .addQueryParameter("videoResolution", "3840x2160")
            .addQueryParameter("maxVideoBitrate", "200000")
            .addQueryParameter("videoBitrate", "200000")
            .addQueryParameter("location", if (connection.kind == ConnectionKind.LOCAL) "lan" else "wan")
            .addQueryParameter("subtitles", "none")
            .addQueryParameter("fastSeek", "1")
            .addQueryParameter("copyts", "1")
            .addQueryParameter("offset", "0")
            .addQueryParameter("transcodeSessionId", session)
            .addQueryParameter("session", session)
            .addQueryParameter("X-Plex-Client-Profile-Name", "Generic")
            .addQueryParameter("X-Plex-Client-Profile-Extra", PROFILE_EXTRA)
            .build()

    private fun enqueue(url: HttpUrl, session: String?, onDone: (Int, String?) -> Unit) {
        val request = info.applyTo(Request.Builder().url(url), connection.accessToken)
            .apply { if (session != null) header("X-Plex-Session-Identifier", session) }
            .build()
        http.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.w(TAG, "GET ${url.encodedPath} failed: ${e.message}")
                onDone(-1, null)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { onDone(it.code, runCatching { it.body.string() }.getOrNull()) }
            }
        })
    }

    private fun enqueueStatus(url: HttpUrl, session: String?, onDone: (Int) -> Unit) =
        enqueue(url, session) { code, _ -> onDone(code) }

    private suspend inline fun <reified T> get(path: String, vararg headers: Pair<String, String>): T =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url("${connection.uri}$path")
            info.applyTo(builder, connection.accessToken)
            headers.forEach { (name, value) -> builder.header(name, value) }
            val request = builder.build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body.string()
                if (!resp.isSuccessful) {
                    throw PlexHttpException(resp.code, "GET ${request.url.encodedPath} -> ${resp.code}")
                }
                PlexJson.decodeFromString<T>(text)
            }
        }

    private companion object {
        const val TAG = "Underscore"

        /** PMS spec: "percentage of original audio loudness to use when transcoding". */
        const val AUDIO_BOOST_PERCENT = 500

        /** Profile Augmentations grammar from the PMS spec (directives joined with "+"). */
        const val PROFILE_EXTRA =
            "add-transcode-target(type=videoProfile&context=streaming&protocol=hls&container=mpegts" +
                "&videoCodec=h264,hevc,mpeg2video&audioCodec=aac&replace=true)" +
                "+add-limitation(scope=videoAudioCodec&scopeName=aac&type=upperBound&name=audio.channels&value=2)"
    }
}
