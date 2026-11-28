package com.lankyjames.underscore

import com.lankyjames.underscore.ui.AmbienceTheme
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.lifecycle.lifecycleScope
import androidx.media3.datasource.HttpDataSource
import com.lankyjames.underscore.playback.FailureKind
import com.lankyjames.underscore.playback.PrepareResult
import com.lankyjames.underscore.playback.VolumeCurve
import com.lankyjames.underscore.ui.InfoOverlay
import com.lankyjames.underscore.ui.PlaybackOverlay
import com.lankyjames.underscore.ui.PlayerErrorPanel
import com.lankyjames.underscore.ui.StatusNote
import com.lankyjames.underscore.ui.VolumeToast
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.log10
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.lankyjames.underscore.playback.AudioLevelMeter
import com.lankyjames.underscore.playback.AmbienceLeveler
import com.lankyjames.underscore.history.PlayTracker
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import com.lankyjames.underscore.playback.PlaybackAttempt
import com.lankyjames.underscore.playback.PlaybackHolder
import com.lankyjames.underscore.playback.PlaybackRequest
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.MaterialTheme

/**
 * Full-screen looping player for one [PlaybackRequest] (a Plex video or the test clip),
 * with the Phase 0 audio setup so it mixes with Spotify.
 *
 * The player never requests audio focus, so starting it does not tell Spotify to pause,
 * and Spotify taking focus later does not pause this player. There is no MediaSession and
 * the media keys are left alone, so the remote's play/pause keeps controlling Spotify.
 *
 * Remote, overlay hidden: Up/Down = quick ambience volume, OK = overlay, Back = library.
 * Overlay ([PlaybackOverlay]): volume slider, "Next video", "Back to library"; Back hides it.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player by mutableStateOf<ExoPlayer?>(null)
    private var volumePercent by mutableIntStateOf(VolumeCurve.DEFAULT_PERCENT)
    private var request by mutableStateOf<PlaybackRequest?>(null)
    private var leveler: AmbienceLeveler? = null
    /** Play-history recorder for the current request (one session per video played). */
    private var tracker: PlayTracker? = null
    private var attempt: PlaybackAttempt? = null
    private var consecutiveFailures = 0
    private var started = false
    private var nextJob: Job? = null
    private val handler = Handler(Looper.getMainLooper())

    private var overlayVisible by mutableStateOf(false)
    /** Paused from the overlay's "Pause video" button (never by the remote's media keys). */
    private var videoPaused by mutableStateOf(false)
    /** "Loading next video…" while the next one is prepared. */
    private var busyText by mutableStateOf<String?>(null)
    /** "Reconnecting…" while retrying after an error. */
    private var statusText by mutableStateOf<String?>(null)
    private var error by mutableStateOf<PlayerError?>(null)

    /** Title card shown for a few seconds when playback starts; also short notices. */
    private var infoText by mutableStateOf<String?>(null)
    private var infoShownCount by mutableIntStateOf(0)

    /** Incremented on every quick volume change so the toast restarts its hide timer. */
    private var volumeChangeCount by mutableIntStateOf(0)

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    private data class PlayerError(val title: String, val detail: String, val kind: FailureKind)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumePercent = VolumeCurve.clamp(prefs.getInt(KEY_VOLUME_PERCENT, VolumeCurve.DEFAULT_PERCENT))
        setContent {
            AmbienceTheme {
                // Back hides the overlay first; with an error showing, it leaves for the library.
                BackHandler(enabled = overlayVisible && error == null) { overlayVisible = false }
                BackHandler(enabled = error != null) { backToLibrary() }

                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ContentFrame(player = player, modifier = Modifier.fillMaxSize())
                    InfoOverlay(
                        text = infoText,
                        shownCount = infoShownCount,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 40.dp),
                    )
                    StatusNote(
                        statusText ?: if (videoPaused && !overlayVisible) "Video paused  ·  OK for controls" else null,
                        Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 40.dp),
                    )
                    if (!overlayVisible) {
                        VolumeToast(
                            percent = volumePercent,
                            changeCount = volumeChangeCount,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                        )
                    }
                    val current = request
                    if (overlayVisible && error == null && current != null) {
                        PlaybackOverlay(
                            title = current.title,
                            description = current.description,
                            player = player,
                            paused = videoPaused,
                            volumePercent = volumePercent,
                            busyText = busyText,
                            hasNext = current.next != null,
                            onVolumeStep = { setVideoVolume(volumePercent + it) },
                            onTogglePause = ::togglePause,
                            onSeekBy = ::seekBy,
                            onNext = ::playNext,
                            onBackToLibrary = ::backToLibrary,
                            onTimeout = { overlayVisible = false },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    error?.let {
                        PlayerErrorPanel(
                            title = it.title,
                            detail = it.detail,
                            onRetry = ::retryNow,
                            onBackToLibrary = ::backToLibrary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }

    /** Only reached for keys the overlay/error panel didn't handle (or when they're hidden). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Debug builds only: jump to 15 s before the end to test looping without waiting hours.
        // (Play/pause keys are left alone so they keep controlling Spotify.)
        if (BuildConfig.DEBUG && keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            player?.takeIf { it.duration > 30_000 }?.let {
                Log.i(TAG, "Debug: seeking to 15 s before the end (${it.duration / 1000}s) to test looping")
                it.seekTo(it.duration - 15_000)
            }
            return true
        }
        val panelOpen = overlayVisible || error != null
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU -> {
                if (!panelOpen) overlayVisible = true
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> return true
        }
        // Up/Down: quick volume while nothing is open (fires again on auto-repeat while held).
        // With a panel open, an Up/Down that found nowhere to move focus is just swallowed.
        val step = volumeStepFor(keyCode) ?: return super.onKeyDown(keyCode, event)
        if (!panelOpen) setVideoVolume(volumePercent + step)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        volumeStepFor(keyCode) != null || super.onKeyUp(keyCode, event)

    private fun volumeStepFor(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> VolumeCurve.STEP_PERCENT
        KeyEvent.KEYCODE_DPAD_DOWN -> -VolumeCurve.STEP_PERCENT
        else -> null
    }

    private fun setVideoVolume(percent: Int) {
        volumePercent = VolumeCurve.clamp(percent)
        leveler?.userGain = VolumeCurve.amplitude(volumePercent)
        prefs.edit { putInt(KEY_VOLUME_PERCENT, volumePercent) }
        volumeChangeCount++
        Log.i(TAG, "Video volume $volumePercent% (${"%+.1f".format(20 * log10(VolumeCurve.amplitude(volumePercent).coerceAtLeast(1e-6f)))} dB vs music level)")
    }

    private fun togglePause() {
        videoPaused = !videoPaused
        player?.playWhenReady = !videoPaused
        Log.i(TAG, if (videoPaused) "Video paused from the overlay" else "Video resumed from the overlay")
    }

    /** Relative seek, kept inside the video (seeking past the end would just loop). */
    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it > 0 } ?: return
        val target = (p.currentPosition + deltaMs).coerceIn(0, (duration - 1_000).coerceAtLeast(0))
        p.seekTo(target)
        Log.i(TAG, "Seek ${if (deltaMs > 0) "+" else ""}${deltaMs / 1000}s to ${target / 1000}s")
    }

    override fun onStart() {
        super.onStart()
        val current = PlaybackHolder.request
        if (current == null) {
            Log.w(TAG, "No playback request (app was restarted?); closing player")
            finish()
            return
        }
        started = true
        play(current)
    }

    override fun onStop() {
        started = false
        tracker?.stop()
        tracker = null
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onStop()
    }

    /** Starts [next] from scratch and shows its title card. */
    private fun play(next: PlaybackRequest) {
        releasePlayer()
        tracker?.stop()
        tracker = next.scene?.let { scene ->
            val app = application as AmbienceApp
            PlayTracker(
                history = app.history,
                scope = app.appScope,
                scene = scene,
                isPlaying = { player?.isPlaying == true },
                spotifyPlaying = { SpotifyNowPlaying.state.value?.isPlaying == true },
                volumePercent = { volumePercent },
            ).also { it.start() }
        }
        request = next
        videoPaused = false
        error = null
        statusText = null
        consecutiveFailures = 0
        startAttempt(next)
        showInfo("${next.title}\n${next.description}")
    }

    private fun showInfo(text: String) {
        infoText = text
        infoShownCount++
    }

    private fun startAttempt(request: PlaybackRequest) {
        val next = request.newAttempt()
        attempt = next
        Log.i(TAG, "Starting '${request.title}' (${request.description}); ${if (next.isHls) "HLS transcode" else "direct file"}")
        player = buildPlayer(next)
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        attempt?.onRelease?.invoke()
        attempt = null
    }

    /**
     * "Next video": the current one keeps playing while the next is prepared (metadata,
     * stream choice, transcode decision), then playback switches over.
     */
    private fun playNext() {
        val prepareNext = request?.next ?: return
        if (nextJob?.isActive == true) return
        busyText = "Loading next video…"
        nextJob = lifecycleScope.launch {
            val result = prepareNext()
            busyText = null
            when (result) {
                is PrepareResult.Ready -> {
                    Log.i(TAG, "Next video: '${result.request.title}'")
                    PlaybackHolder.request = result.request
                    overlayVisible = false
                    // If the app went to the background meanwhile, onStart plays it on return.
                    if (started) play(result.request)
                }
                is PrepareResult.Failed -> when (result.kind) {
                    FailureKind.AUTH -> leaveWithProblem(FailureKind.AUTH)
                    FailureKind.SERVER_UNREACHABLE -> showInfo("Can't load the next video: ${result.message}")
                    FailureKind.OTHER -> showInfo(result.message)
                }
            }
        }
    }

    private fun backToLibrary() {
        // A connection error the user gave up on: the library shows the "can't reach server" screen.
        error?.takeIf { it.kind == FailureKind.SERVER_UNREACHABLE }?.let { PlaybackHolder.exitProblem = it.kind }
        finish()
    }

    private fun leaveWithProblem(kind: FailureKind) {
        PlaybackHolder.exitProblem = kind
        finish()
    }

    private fun retryNow() {
        val current = request ?: return
        Log.i(TAG, "Retrying '${current.title}' after an error")
        play(current)
    }

    /**
     * Ambience runs for hours, so a network blip or an expired transcode session shouldn't end
     * it: retry with a fresh attempt (a new transcode session) a few times before showing an
     * error. A 401 means the sign-in expired: back to the library, which refreshes or re-links.
     */
    private fun onPlaybackFailed(e: PlaybackException) {
        val kind = classify(e)
        if (kind == FailureKind.AUTH) {
            Log.w(TAG, "Plex rejected the media request (401); returning to the library to refresh sign-in")
            leaveWithProblem(FailureKind.AUTH)
            return
        }
        consecutiveFailures++
        if (consecutiveFailures > MAX_RETRIES) {
            Log.e(TAG, "Giving up after $MAX_RETRIES retries: ${e.errorCodeName}")
            statusText = null
            overlayVisible = false
            releasePlayer()
            error = if (kind == FailureKind.SERVER_UNREACHABLE) {
                PlayerError(
                    "Lost connection to the Plex server",
                    "The server stopped answering. Check that it's switched on and the network is working.",
                    kind,
                )
            } else {
                PlayerError("This video stopped playing", "Playback failed (${e.errorCodeName}).", kind)
            }
            return
        }
        val delayMs = 3_000L * consecutiveFailures
        Log.w(TAG, "Playback failed (${e.errorCodeName}); retry $consecutiveFailures/$MAX_RETRIES in ${delayMs / 1000}s")
        statusText = "Reconnecting…  ($consecutiveFailures/$MAX_RETRIES)"
        handler.postDelayed({
            val current = request
            if (started && current != null) {
                releasePlayer()
                startAttempt(current)
            }
        }, delayMs)
    }

    private fun classify(e: PlaybackException): FailureKind {
        val http = generateSequence(e.cause) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
        return when {
            http?.responseCode == 401 -> FailureKind.AUTH
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> FailureKind.SERVER_UNREACHABLE
            else -> FailureKind.OTHER
        }
    }

    private fun buildPlayer(attempt: PlaybackAttempt): ExoPlayer {
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioOutputProvider(PcmOnlyAudioOutputProvider(context))
                .setAudioProcessors(
                    arrayOf(
                        TeeAudioProcessor(AudioLevelMeter("source")),
                        // Levels to music loudness, applies the ambience volume, limits peaks.
                        AmbienceLeveler().also {
                            it.userGain = VolumeCurve.amplitude(volumePercent)
                            leveler = it
                        },
                        TeeAudioProcessor(AudioLevelMeter("output")),
                    ),
                )
                .setEnableFloatOutput(false)
                .setEnableAudioOutputPlaybackParameters(false)
                .build()
        }

        val trackSelector = DefaultTrackSelector(this).apply {
            setParameters(buildUponParameters().setTunnelingEnabled(false))
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        // Media requests carry the Plex token as a header, so it never appears in a URL or log.
        val dataSourceFactory = OkHttpDataSource.Factory((application as AmbienceApp).http)
            .setDefaultRequestProperties(attempt.headers)

        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setTrackSelector(trackSelector)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(false)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(
                        AudioOffloadPreferences.Builder()
                            .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                            .build(),
                    )
                    .build()
                addAnalyticsListener(EventLogger(TAG_EVENTS))
                addAnalyticsListener(DiagnosticsListener)
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = onPlaybackFailed(error)

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            consecutiveFailures = 0
                            statusText = null
                        }
                    }
                })
                // All volume handling is in AmbienceLeveler, before its limiter.
                volume = 1f
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(
                    MediaItem.Builder()
                        .setUri(attempt.url)
                        .apply { if (attempt.isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
                        .build(),
                )
                prepare()
                playWhenReady = !videoPaused
            }
    }

    /** One-line summaries of the facts the Phase 0 test cares about. */
    private object DiagnosticsListener : AnalyticsListener {
        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            Log.i(
                TAG,
                "AudioTrack initialized: encoding=${encodingName(audioTrackConfig.encoding)} " +
                    "sampleRate=${audioTrackConfig.sampleRate} " +
                    "channelConfig=0x${Integer.toHexString(audioTrackConfig.channelConfig)} " +
                    "offload=${audioTrackConfig.offload} tunneling=${audioTrackConfig.tunneling}",
            )
        }

        override fun onAudioPositionAdvancing(
            eventTime: AnalyticsListener.EventTime,
            playoutStartSystemTimeMs: Long,
        ) {
            Log.i(TAG, "Audio position advancing (sound is being output)")
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long,
        ) {
            Log.w(TAG, "Audio underrun: bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs")
        }

        override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
            Log.e(TAG, "Audio sink error", audioSinkError)
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            for (group in tracks.groups) {
                for (i in 0 until group.length) {
                    if (!group.isTrackSelected(i)) continue
                    val f = group.getTrackFormat(i)
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> Log.i(TAG, "Selected video: ${f.sampleMimeType} ${f.codecs} ${f.width}x${f.height} ${f.frameRate}fps")
                        C.TRACK_TYPE_AUDIO -> Log.i(TAG, "Selected audio: ${f.sampleMimeType} ${f.codecs} ${f.channelCount}ch ${f.sampleRate}Hz lang=${f.language}")
                    }
                }
                if (group.type == C.TRACK_TYPE_AUDIO && !group.isSelected) {
                    val f = group.getTrackFormat(0)
                    Log.i(TAG, "Unused audio track: ${f.sampleMimeType} ${f.channelCount}ch (supported here: ${group.isTrackSupported(0)})")
                }
            }
        }

        override fun onPositionDiscontinuity(
            eventTime: AnalyticsListener.EventTime,
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                Log.i(TAG, "Looped back to the start (was at ${oldPosition.positionMs / 1000}s)")
            }
        }

        override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
            val name = when (state) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                else -> state.toString()
            }
            Log.i(TAG, "Playback state: $name")
        }

        override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
            Log.i(TAG, "isPlaying=$isPlaying")
        }

        override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
            Log.e(TAG, "Player error: ${error.errorCodeName}", error)
        }

        private fun encodingName(encoding: Int): String = when (encoding) {
            C.ENCODING_PCM_16BIT -> "PCM_16BIT"
            C.ENCODING_PCM_FLOAT -> "PCM_FLOAT"
            C.ENCODING_PCM_24BIT -> "PCM_24BIT"
            C.ENCODING_PCM_32BIT -> "PCM_32BIT"
            else -> "NON_PCM($encoding)"
        }
    }

    private companion object {
        const val TAG = "Underscore"
        const val TAG_EVENTS = "Underscore-Events"

        const val PREFS_NAME = "poc"
        /** New key for the leveled 0–150% scale; the old 0–200% "video_volume_percent" meant something else. */
        const val KEY_VOLUME_PERCENT = "ambience_level_percent"
        const val MAX_RETRIES = 5
    }
}
