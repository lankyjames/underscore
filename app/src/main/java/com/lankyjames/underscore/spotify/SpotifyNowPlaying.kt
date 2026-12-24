package com.lankyjames.underscore.spotify

import com.lankyjames.underscore.diag.DiagLog
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What Spotify is playing, read from its media session. */
data class NowPlaying(
    val title: String?,
    val artist: String?,
    val album: String?,
    val art: Bitmap?,
    val isPlaying: Boolean,
    val canSkip: Boolean,
    val canSkipBack: Boolean = false,
    /** Track length, when Spotify gives it. */
    val durationMs: Long? = null,
    /** Position at [positionAt] (elapsedRealtime), and the speed it moves at while playing. */
    val positionMs: Long = 0,
    val positionAt: Long = 0,
    val speed: Float = 1f,
    /** The playlist/album/artist this track is playing from, e.g. "spotify:playlist:…". */
    val contextUri: String? = null,
) {
    /** Same track (play/pause and position changes don't count). */
    val trackKey: Pair<String?, String?> get() = title to artist

    /** Estimated time left in the track now, or null without a duration. */
    fun remainingMs(nowElapsed: Long = android.os.SystemClock.elapsedRealtime()): Long? {
        val duration = durationMs?.takeIf { it > 0 } ?: return null
        val moved = if (isPlaying) ((nowElapsed - positionAt) * speed).toLong() else 0L
        return (duration - (positionMs + moved)).coerceAtLeast(0)
    }

    /** The album art for Compose (a wrapper, no copy). */
    val artImage: ImageBitmap? by lazy { art?.asImageBitmap() }

    /** Spotify has a track loaded (a session with no track, e.g. just opened, has no title). */
    val hasTrack: Boolean get() = !title.isNullOrBlank()
}

/**
 * Spotify "Level 1": reads the Spotify TV app's media session and sends play/pause/skip to it.
 *
 * Android only hands other apps' sessions to an app whose [NowPlayingListener] has been
 * granted notification-listener access. The Shield's Settings has no screen for that, so it's
 * granted once with `adb shell cmd notification allow_listener …` (see README).
 *
 * This only reads and controls Spotify's own session: the app still creates no MediaSession
 * of its own and never touches audio focus.
 */
object SpotifyNowPlaying {

    private const val TAG = "Underscore"
    const val SPOTIFY_PACKAGE = "com.spotify.tv.android"

    /** Spotify's metadata extra naming what's playing (playlist/album/artist URI). */
    private const val EXTRA_CONTEXT_URI = "com.spotify.music.extra.CONTEXT_URI"

    private val _state = MutableStateFlow<NowPlaying?>(null)

    /** Spotify's session, or null when Spotify isn't running (or access isn't granted). */
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private val _access = MutableStateFlow(false)

    /** Notification-listener access, which is what lets us see Spotify's session. */
    val access: StateFlow<Boolean> = _access.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var metadata: MediaMetadata? = null
    private var started = false

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Starts watching sessions if access is granted; safe to call again (e.g. once granted). */
    fun start(context: Context) {
        val app = context.applicationContext
        _access.value = hasAccess(app)
        if (started) return
        if (!_access.value) {
            Log.i(TAG, "Spotify now-playing: no notification-listener access yet")
            return
        }
        val manager = app.getSystemService(MediaSessionManager::class.java)
        val component = ComponentName(app, NowPlayingListener::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(::onSessionsChanged, component, handler)
            onSessionsChanged(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.w(TAG, "Spotify now-playing: session access refused (${e.message})")
            return
        }
        sessionManager = manager
        started = true
        Log.i(TAG, "Spotify now-playing: watching media sessions")
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state.isPlayingLike()) c.transportControls.pause() else c.transportControls.play()
    }

    fun pause() = controller?.transportControls?.pause()

    fun skipNext() = controller?.transportControls?.skipToNext()

    fun skipPrevious() = controller?.transportControls?.skipToPrevious()

    /** Resumes Spotify if it's paused. */
    fun resume() = controller?.transportControls?.play()

    /**
     * Asks Spotify to play [uri] through its media session's "play from URI". Spotify advertises
     * the action but, tested on the Shield (2026-11-28), ignores it from other apps, playing
     * or paused, in every URI form; callers check the context afterwards. Sent anyway in case
     * a Spotify update starts honouring it. False if there's no Spotify session here.
     */
    fun requestUri(uri: String): Boolean {
        val c = controller ?: return false
        if (((c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_PLAY_FROM_URI) == 0L) return false
        Log.i(TAG, "Spotify: asked to play $uri")
        c.transportControls.playFromUri(uri.toUri(), null)
        return true
    }

    /** Debug: logs what Spotify's session exposes beyond the basics (read-only). */
    fun inspect() {
        val c = controller ?: run { Log.i(TAG, "Spotify inspect: no session"); return }
        val m = c.metadata
        Log.i(TAG, "Spotify inspect: actions=${c.playbackState?.actions}, queueTitle='${c.queueTitle}', queue=${c.queue?.size}")
        Log.i(TAG, "Spotify inspect: metadata keys=${m?.keySet()?.sorted()}")
        Log.i(TAG, "Spotify inspect: mediaId=${m?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)}, mediaUri=${m?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)}")
        Log.i(TAG, "Spotify inspect: context=${m?.getString(EXTRA_CONTEXT_URI)}, album=${m?.getString("com.spotify.music.extra.ALBUM_URI")}, subtitle=${m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)}")
        Log.i(TAG, "Spotify inspect: state extras=${c.playbackState?.extras?.keySet()?.associateWith { c.playbackState?.extras?.get(it) }}")
        Log.i(TAG, "Spotify inspect: session extras=${c.extras?.keySet()?.associateWith { c.extras?.get(it) }}")
        c.queue?.take(3)?.forEach { Log.i(TAG, "Spotify inspect: queue item id=${it.queueId} mediaId=${it.description.mediaId} title=${it.description.title}") }
    }

    private fun onSessionsChanged(sessions: List<MediaController>?) {
        val spotify = sessions?.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        if (spotify?.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = spotify
        metadata = spotify?.metadata
        if (spotify == null) {
            Log.i(TAG, "Spotify now-playing: no Spotify session (${sessions?.joinToString { it.packageName } ?: "none"})")
            DiagLog.log("spotify", "session lost (no Spotify session among ${sessions?.size ?: 0} active)")
            _state.value = null
            return
        }
        Log.i(TAG, "Spotify now-playing: found Spotify's session")
        DiagLog.log("spotify", "session found")
        spotify.registerCallback(callback, handler)
        publish(metadata, spotify.playbackState)
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            this@SpotifyNowPlaying.metadata = metadata
            publish(metadata, controller?.playbackState)
        }

        // Reuses the last metadata: asking the controller again would copy the art bitmap
        // across processes on every play/pause.
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish(metadata, state)

        override fun onSessionDestroyed() {
            Log.i(TAG, "Spotify now-playing: session ended")
            DiagLog.log("spotify", "session ended")
            controller?.unregisterCallback(this)
            controller = null
            metadata = null
            _state.value = null
        }
    }

    private fun publish(metadata: MediaMetadata?, playback: PlaybackState?) {
        val next = NowPlaying(
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            isPlaying = playback?.state.isPlayingLike(),
            canSkip = ((playback?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L,
            canSkipBack = ((playback?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L,
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
            positionMs = playback?.position?.coerceAtLeast(0) ?: 0,
            positionAt = playback?.lastPositionUpdateTime ?: android.os.SystemClock.elapsedRealtime(),
            speed = playback?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            contextUri = metadata?.getString(EXTRA_CONTEXT_URI)?.takeIf { it.startsWith("spotify:") },
        )
        val previous = _state.value
        _state.value = next
        if (previous?.title != next.title) DiagLog.log("spotify", "track changed (playing=${next.isPlaying})")
        else if (previous != null && previous.isPlaying != next.isPlaying) DiagLog.log("spotify", "playing=${next.isPlaying}")
        if (previous?.title != next.title || previous?.isPlaying != next.isPlaying || (previous?.art == null) != (next.art == null)) {
            Log.i(
                TAG,
                "Spotify now-playing: '${next.title}' by ${next.artist} (${next.album}); " +
                    "${if (next.isPlaying) "playing" else "not playing"}; " +
                    "art ${next.art?.let { "${it.width}x${it.height}" } ?: "none"}" +
                    (metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.let { "; art URI present" } ?: "") +
                    "; skip ${if (next.canSkip) "supported" else "not offered"}" +
                    "; length ${next.durationMs?.let { "${it / 1000}s" } ?: "unknown"}",
            )
        }
    }
}

/**
 * Playing, or briefly buffering/skipping between tracks: counted as playing so the card's
 * play/pause button doesn't flicker on every track change.
 */
private fun Int?.isPlayingLike(): Boolean = when (this) {
    PlaybackState.STATE_PLAYING,
    PlaybackState.STATE_BUFFERING,
    PlaybackState.STATE_CONNECTING,
    PlaybackState.STATE_SKIPPING_TO_NEXT,
    PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
    -> true
    else -> false
}

/**
 * Exists only so Android lets the app read other apps' media sessions (the listener grant is
 * the permission). Notifications themselves are ignored.
 */
class NowPlayingListener : NotificationListenerService() {
    override fun onListenerConnected() {
        SpotifyNowPlaying.start(this)
    }
}
