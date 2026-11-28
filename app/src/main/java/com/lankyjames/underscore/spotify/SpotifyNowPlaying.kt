package com.lankyjames.underscore.spotify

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
import androidx.core.app.NotificationManagerCompat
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
)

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

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var started = false

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Starts watching sessions if access is granted; safe to call again (e.g. once granted). */
    fun start(context: Context) {
        if (started) return
        val app = context.applicationContext
        if (!hasAccess(app)) {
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
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun pause() = controller?.transportControls?.pause()

    fun skipNext() = controller?.transportControls?.skipToNext()

    fun skipPrevious() = controller?.transportControls?.skipToPrevious()

    private fun onSessionsChanged(sessions: List<MediaController>?) {
        val spotify = sessions?.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        if (spotify?.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = spotify
        if (spotify == null) {
            Log.i(TAG, "Spotify now-playing: no Spotify session (${sessions?.joinToString { it.packageName } ?: "none"})")
            _state.value = null
            return
        }
        Log.i(TAG, "Spotify now-playing: found Spotify's session")
        spotify.registerCallback(callback, handler)
        publish(spotify.metadata, spotify.playbackState)
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish(metadata, controller?.playbackState)

        override fun onPlaybackStateChanged(state: PlaybackState?) = publish(controller?.metadata, state)

        override fun onSessionDestroyed() {
            Log.i(TAG, "Spotify now-playing: session ended")
            controller = null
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
            isPlaying = playback?.state == PlaybackState.STATE_PLAYING,
            canSkip = ((playback?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L,
        )
        val previous = _state.value
        _state.value = next
        if (previous?.title != next.title || previous?.isPlaying != next.isPlaying || (previous?.art == null) != (next.art == null)) {
            Log.i(
                TAG,
                "Spotify now-playing: '${next.title}' by ${next.artist} (${next.album}); " +
                    "${if (next.isPlaying) "playing" else "not playing"}; " +
                    "art ${next.art?.let { "${it.width}x${it.height}" } ?: "none"}" +
                    (metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.let { "; art URI present" } ?: "") +
                    "; skip ${if (next.canSkip) "supported" else "not offered"}",
            )
        }
    }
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
