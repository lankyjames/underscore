package com.lankyjames.underscore.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import com.lankyjames.underscore.AmbienceApp
import com.lankyjames.underscore.BuildConfig
import com.lankyjames.underscore.PcmOnlyAudioOutputProvider
import com.lankyjames.underscore.diag.ActivityDiagnostics
import com.lankyjames.underscore.diag.DiagLog
import com.lankyjames.underscore.history.PlayTracker
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.log10

/** Shown when playback can't recover by itself. */
data class PlayerError(val title: String, val detail: String, val kind: FailureKind)

/**
 * The video is waiting for data. [starting]: nothing has played yet (the screen is black, so
 * this is shown big and centred); otherwise a stall mid-video (a small note over the frozen frame).
 */
data class LoadingNote(val text: String, val detail: String?, val starting: Boolean)

/**
 * The app's one ambience player. It lives as long as the process (owned by [AmbienceApp]),
 * so a scene keeps playing full-screen *and* behind the dashboard; screens only read its
 * state and call its methods.
 *
 * Audio setup unchanged from Phases 0–4: no audio focus (`handleAudioFocus = false`, never
 * reacting to focus changes), PCM-only output (no passthrough, offload or tunneling),
 * [AmbienceLeveler] for loudness and volume, REPEAT_MODE_ONE, and no MediaSession, so the
 * remote's play/pause keeps controlling Spotify.
 *
 * Playback stops when the app leaves the screen ([onAppHidden]) and picks up where it was when
 * the app returns ([onAppVisible]); there's no background service.
 *
 * State is Compose snapshot state so screens can read it directly. Main thread only.
 */
@OptIn(UnstableApi::class)
class AmbiencePlayback(private val app: AmbienceApp) {

    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    /** The loaded scene, kept while paused, retrying, showing an error, or the app is hidden. */
    var request by mutableStateOf<PlaybackRequest?>(null)
        private set

    var volumePercent by mutableIntStateOf(VolumeCurve.DEFAULT_PERCENT)
        private set

    /** Paused from the overlay's button (never by the remote's media keys). */
    var videoPaused by mutableStateOf(false)
        private set

    /** "Loading next video…" while the next one is prepared. */
    var busyText by mutableStateOf<String?>(null)
        private set

    /** "Reconnecting…" while retrying after an error. */
    var statusText by mutableStateOf<String?>(null)
        private set

    var error by mutableStateOf<PlayerError?>(null)
        private set

    /** Set while the video waits for data for more than a moment (see [onPlayerState]). */
    var loading by mutableStateOf<LoadingNote?>(null)
        private set

    /** The OK/center overlay over full-screen video. */
    var overlayVisible by mutableStateOf(false)

    /** Title card shown for a few seconds when playback starts; also short notices. */
    var infoText by mutableStateOf<String?>(null)
        private set
    var infoShownCount by mutableIntStateOf(0)
        private set

    /** Show the Spotify now-playing caption in the bottom-left during full-screen playback. */
    var spotifyCaption by mutableStateOf(true)
        private set

    /** Coming back to the app starts the loaded scene again by itself (Settings; off by default). */
    var autoResume by mutableStateOf(false)
        private set

    /**
     * The app came back with [autoResume] off: the scene is still loaded (title, position, next
     * video) but waits for Resume. While parked it doesn't count as [isActive].
     */
    var parked by mutableStateOf(false)
        private set

    /** Incremented on every volume change so the quick-volume toast restarts its timer. */
    var volumeChangeCount by mutableIntStateOf(0)
        private set

    /** A scene is loaded (it may be paused, retrying or showing an error). */
    val isActive: Boolean get() = request != null && !parked

    private val _problems = MutableSharedFlow<FailureKind>(extraBufferCapacity = 4)

    /** Problems the app screens must handle: sign-in expired, or a server the user gave up on. */
    val problems: SharedFlow<FailureKind> = _problems.asSharedFlow()

    private val _historyChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    /** A play-history session was saved (so the dashboard's Recent row can refresh). */
    val historyChanged: SharedFlow<Unit> = _historyChanged.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var leveler: AmbienceLeveler? = null
    private var tracker: PlayTracker? = null
    private var attempt: PlaybackAttempt? = null
    private var consecutiveFailures = 0
    private var nextJob: Job? = null
    private var visible = true
    /** Screens (activity instances) currently started; the app is hidden only when none are. */
    private val shownBy = mutableSetOf<Int>()
    private var resumePositionMs: Long? = null
    /** The current attempt reached READY at least once (so a later wait is a stall, not a start). */
    private var everReady = false

    init {
        volumePercent = VolumeCurve.clamp(prefs.getInt(KEY_VOLUME_PERCENT, VolumeCurve.DEFAULT_PERCENT))
        spotifyCaption = prefs.getBoolean(KEY_SPOTIFY_CAPTION, true)
        autoResume = prefs.getBoolean(KEY_AUTO_RESUME, false)
    }

    // ---- Commands ---------------------------------------------------------------------------

    /** Starts [next] from the beginning, replacing whatever was loaded. */
    fun play(next: PlaybackRequest) {
        DiagLog.log("player", "play requested: '${next.title}'")
        nextJob?.cancel()
        busyText = null
        releasePlayer()
        endSession()
        request = next
        videoPaused = false
        error = null
        statusText = null
        consecutiveFailures = 0
        resumePositionMs = null
        parked = false
        if (visible) begin(next)
        showInfo("${next.title}\n${next.description}")
    }

    /** A screen closed for good (Back out of the dashboard): unload, unless another screen is up. */
    fun onScreenFinished(screen: Any) {
        if (shownBy.isNotEmpty()) {
            Log.i(TAG, "Screen ${System.identityHashCode(screen).toString(16)} closed; another screen is up, the scene stays")
            return
        }
        stop()
    }

    /** Unloads the scene entirely (dashboard "Stop", leaving the app for good). */
    fun stop() {
        DiagLog.log("player", "stop (scene unloaded)")
        nextJob?.cancel()
        busyText = null
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        endSession()
        request = null
        error = null
        statusText = null
        overlayVisible = false
        videoPaused = false
        resumePositionMs = null
        parked = false
    }

    /**
     * A screen stopped. Only when no screen is left started has the app left the screen: then
     * free the player and keep the scene and position for [onAppVisible]. Counting screens
     * means a late stop from a copy that already closed can't hide the app while another copy
     * is up (that left `visible` false, so every later video stayed black: issue #1).
     */
    fun onAppHidden(screen: Any) {
        val id = System.identityHashCode(screen)
        shownBy.remove(id)
        if (shownBy.isNotEmpty()) {
            Log.i(TAG, "Screen ${id.toString(16)} stopped; another screen is still up (${shownBy.size}), playback carries on")
            return
        }
        Log.i(TAG, "Screen ${id.toString(16)} stopped: app hidden")
        DiagLog.log("player", "app hidden; player released at ${(player?.currentPosition ?: 0) / 1000}s (${snapshot()})")
        visible = false
        handler.removeCallbacksAndMessages(null)
        player?.let { p -> if (p.duration > 0) resumePositionMs = p.currentPosition }
        releasePlayer()
        endSession()
        overlayVisible = false
    }

    /**
     * The app is back: carry on with the loaded scene where it was, or (with [autoResume] off)
     * keep it parked until [resumeParked].
     */
    fun onAppVisible(screen: Any) {
        val id = System.identityHashCode(screen)
        shownBy += id
        Log.i(TAG, "Screen ${id.toString(16)} started (${shownBy.size} up)")
        visible = true
        DiagLog.log(
            "player",
            "app visible (${shownBy.size} up); scene ${if (request != null) "loaded" else "none"}, player ${if (player != null) "present" else "absent"}, " +
                "resume on return ${if (autoResume) "on" else "off"}",
        )
        val current = request ?: return
        if (player == null && error == null && !parked) {
            if (autoResume) {
                startAgain(current)
            } else {
                parked = true
                Log.i(TAG, "Back in the app: '${current.title}' waits for Resume at ${(resumePositionMs ?: 0) / 1000}s")
            }
        }
    }

    /** Dashboard Resume: start the parked scene where it was left, playing even if it was paused then. */
    fun resumeParked() {
        if (!parked) return
        parked = false
        videoPaused = false
        val current = request ?: return
        if (visible) startAgain(current)
    }

    private fun startAgain(current: PlaybackRequest) {
        Log.i(TAG, "Resuming '${current.title}' at ${(resumePositionMs ?: 0) / 1000}s")
        consecutiveFailures = 0
        begin(current)
    }

    fun toggleAutoResume() {
        autoResume = !autoResume
        prefs.edit { putBoolean(KEY_AUTO_RESUME, autoResume) }
        Log.i(TAG, "Resume on return ${if (autoResume) "on" else "off"}")
    }

    /** "Report a problem": a marker line in the diagnostic log, plus a snapshot of the player. */
    fun reportProblem(where: String) {
        DiagLog.mark(where)
        DiagLog.log("player", "snapshot at report: ${snapshot()}")
    }

    /** Debug: turn Media3's verbose EventLogger (per-chunk loading lines) on for the next video. */
    fun setVerboseEvents(on: Boolean) {
        prefs.edit { putBoolean(KEY_VERBOSE_EVENTS, on) }
        Log.i(TAG, "Verbose player events ${if (on) "on" else "off"} (from the next video)")
    }

    private fun snapshot(): String {
        val p = player
        val surface = p?.surfaceSize
        return "request=${if (request != null) "loaded" else "none"} visible=$visible player=${if (p != null) "yes" else "no"} " +
            "state=${p?.playbackState} playing=${p?.isPlaying} frameRendered=$frameRendered " +
            "surface=${surface?.width}x${surface?.height} owner=${ActivityDiagnostics.currentOwner()} " +
            "retries=$consecutiveFailures paused=$videoPaused error=${error?.kind}"
    }

    fun toggleSpotifyCaption() {
        spotifyCaption = !spotifyCaption
        prefs.edit { putBoolean(KEY_SPOTIFY_CAPTION, spotifyCaption) }
        Log.i(TAG, "Spotify caption ${if (spotifyCaption) "on" else "off"}")
    }

    /**
     * Sleep-timer fade, 1 = normal, 0 = silent. A multiplier on top of the volume, so the
     * saved volume never changes and cancelling a fade restores it exactly.
     */
    var fade by mutableFloatStateOf(1f)
        private set

    fun applyFade(value: Float) {
        fade = value.coerceIn(0f, 1f)
        leveler?.userGain = VolumeCurve.amplitude(volumePercent) * fade
    }

    fun setVolume(percent: Int) {
        volumePercent = VolumeCurve.clamp(percent)
        leveler?.userGain = VolumeCurve.amplitude(volumePercent) * fade
        prefs.edit { putInt(KEY_VOLUME_PERCENT, volumePercent) }
        volumeChangeCount++
        Log.i(TAG, "Video volume $volumePercent% (${"%+.1f".format(20 * log10(VolumeCurve.amplitude(volumePercent).coerceAtLeast(1e-6f)))} dB vs music level)")
    }

    fun togglePause() {
        videoPaused = !videoPaused
        player?.playWhenReady = !videoPaused
        Log.i(TAG, if (videoPaused) "Video paused" else "Video resumed")
    }

    /** Relative seek, kept inside the video (seeking past the end would just loop). */
    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it > 0 } ?: return
        val target = (p.currentPosition + deltaMs).coerceIn(0, (duration - 1_000).coerceAtLeast(0))
        p.seekTo(target)
        Log.i(TAG, "Seek ${if (deltaMs > 0) "+" else ""}${deltaMs / 1000}s to ${target / 1000}s")
    }

    /**
     * "Next video": the current one keeps playing while the next is prepared (metadata,
     * stream choice, transcode decision), then playback switches over. The overlay is left
     * as it is, so pressing Next from it keeps it open for skipping again.
     */
    fun playNext() {
        val prepareNext = request?.next ?: return
        if (nextJob?.isActive == true) return
        busyText = "Loading next video…"
        nextJob = scope.launch {
            val result = prepareNext()
            busyText = null
            when (result) {
                is PrepareResult.Ready -> {
                    Log.i(TAG, "Next video: '${result.request.title}'")
                    play(result.request)
                }
                is PrepareResult.Failed -> when (result.kind) {
                    FailureKind.AUTH -> giveUp(FailureKind.AUTH)
                    FailureKind.SERVER_UNREACHABLE -> showInfo("Can't load the next video: ${result.message}")
                    FailureKind.OTHER -> showInfo(result.message)
                }
            }
        }
    }

    fun retryNow() {
        val current = request ?: return
        Log.i(TAG, "Retrying '${current.title}' after an error")
        DiagLog.log("player", "manual retry after an error")
        play(current)
    }

    /** The error panel was dismissed: unload, and hand a connection problem to the app screens. */
    fun dismissError() {
        val kind = error?.kind
        stop()
        if (kind == FailureKind.SERVER_UNREACHABLE) _problems.tryEmit(kind)
    }

    // ---- Internals --------------------------------------------------------------------------

    private fun begin(current: PlaybackRequest) {
        startSession(current)
        startAttempt(current)
    }

    private fun startSession(current: PlaybackRequest) {
        tracker = current.scene?.let { scene ->
            PlayTracker(
                history = app.history,
                scope = app.appScope,
                scene = scene,
                isPlaying = { player?.isPlaying == true },
                spotifyPlaying = { SpotifyNowPlaying.state.value?.isPlaying == true },
                volumePercent = { volumePercent },
                onEnded = { _historyChanged.tryEmit(Unit) },
            ).also { it.start() }
        }
    }

    private fun endSession() {
        tracker?.stop()
        tracker = null
    }

    /** A short notice in the top-left over full-screen video (e.g. "Saved as a scene"). */
    fun notify(text: String) = showInfo(text)

    private fun showInfo(text: String) {
        infoText = text
        infoShownCount++
    }

    private fun startAttempt(current: PlaybackRequest) {
        val next = current.newAttempt()
        attempt = next
        everReady = false
        Log.i(TAG, "Starting '${current.title}' (${current.description}); ${if (next.isHls) "HLS transcode" else "direct file"}")
        DiagLog.log("player", "stream plan: '${current.title}' (${current.description}); ${if (next.isHls) "HLS transcode" else "direct file"}")
        frameRendered = false
        player = buildPlayer(next).also { watchForNoPicture(it) }
    }

    /** True once the current player has drawn a frame (reset on every attempt and every rebuilt video view). */
    private var frameRendered = false

    /**
     * "No picture" check: if no frame was drawn a few seconds after a start or resume, log it
     * with the surface owner and size (a black screen with sound). Repeats every 30 s until a
     * frame arrives or the player goes away.
     */
    private fun watchForNoPicture(owner: ExoPlayer, delayMs: Long = NO_PICTURE_MS) {
        handler.removeCallbacksAndMessages(PICTURE_TOKEN) // one check at a time
        handler.postDelayed({
            if (owner !== player || frameRendered) return@postDelayed
            val size = owner.surfaceSize
            if (visible && owner.playbackState == Player.STATE_READY && owner.playWhenReady) {
                DiagLog.log(
                    "player",
                    "NO PICTURE: no frame rendered after ${delayMs / 1000}s of playing; surface=${size.width}x${size.height}, " +
                        "owner=${ActivityDiagnostics.currentOwner()}, state=READY",
                )
            } else {
                DiagLog.log("player", "no frame yet after ${delayMs / 1000}s; state=${owner.playbackState} visible=$visible surface=${size.width}x${size.height}")
            }
            watchForNoPicture(owner, 30_000L)
        }, PICTURE_TOKEN, delayMs)
    }

    /**
     * Bumped to rebuild the video view. Sometimes the view's surface goes away a moment after
     * the player attaches (seen once on the Shield: 1920x1080, then 0x0 two ms later, never
     * back), leaving the scene's sound playing over black. If the surface stays gone while a
     * scene should be on screen, MainActivity re-keys the video view, which attaches a fresh one.
     */
    var surfaceGeneration by mutableIntStateOf(0)
        private set

    private val surfaceRebuilds = ArrayDeque<Long>()

    private fun onVideoSurface(owner: ExoPlayer, width: Int, height: Int) {
        DiagLog.log("surface", "size ${width}x$height; owner=${ActivityDiagnostics.currentOwner()}, frameRendered=$frameRendered")
        if (width != 0 || height != 0) {
            if (width > 0) Log.i(TAG, "Video surface ${width}x$height")
            return
        }
        handler.postDelayed({
            // Still the same player, still on screen, still no surface: rebuild (at most 3 a minute).
            if (owner !== player || !visible || request == null || owner.surfaceSize.width > 0) return@postDelayed
            val now = SystemClock.elapsedRealtime()
            while (surfaceRebuilds.isNotEmpty() && now - surfaceRebuilds.first() > 60_000) surfaceRebuilds.removeFirst()
            if (surfaceRebuilds.size >= 3) {
                Log.w(TAG, "Video surface lost again; not rebuilding (3 tries this minute)")
                DiagLog.log("surface", "lost again; not rebuilding (3 tries this minute); owner=${ActivityDiagnostics.currentOwner()}")
                return@postDelayed
            }
            surfaceRebuilds.addLast(now)
            Log.w(TAG, "Video surface lost while a scene is on screen; rebuilding the video view")
            DiagLog.log("surface", "lost while a scene is on screen; rebuilding the video view; owner=${ActivityDiagnostics.currentOwner()}")
            surfaceGeneration++
            // The new view has to draw again; without this, a scene that stays black isn't noticed.
            frameRendered = false
            watchForNoPicture(owner)
        }, 700)
    }

    /** Called when MainActivity (re)creates the video view, so the log shows what owns the surface. */
    fun onVideoViewAttached(generation: Int) {
        DiagLog.log("surface", "video view attached (generation $generation); owner=${ActivityDiagnostics.currentOwner()}")
    }

    /** Debug: drops the video surface, to test the rebuild above. */
    fun debugLoseSurface() {
        player?.clearVideoSurface()
    }

    private fun releasePlayer() {
        handler.removeCallbacksAndMessages(LOAD_TOKEN)
        loading = null
        player?.release()
        player = null
        attempt?.onRelease?.invoke()
        attempt = null
    }

    /** Sign-in expired mid-playback: unload and let the app screens refresh or re-link. */
    private fun giveUp(kind: FailureKind) {
        stop()
        _problems.tryEmit(kind)
    }

    /**
     * Ambience runs for hours, so a network blip or an expired transcode session shouldn't end
     * it: retry with a fresh attempt (a new transcode session) a few times before showing an
     * error. A 401 means the sign-in expired.
     */
    private fun onPlaybackFailed(e: PlaybackException) {
        val kind = classify(e)
        if (kind == FailureKind.AUTH) {
            Log.w(TAG, "Plex rejected the media request (401); refreshing sign-in")
            DiagLog.log("player", "Plex rejected the media request (401); refreshing sign-in")
            giveUp(FailureKind.AUTH)
            return
        }
        consecutiveFailures++
        if (consecutiveFailures > MAX_RETRIES) {
            Log.e(TAG, "Giving up after $MAX_RETRIES retries: ${e.errorCodeName}")
            DiagLog.log("player", "GIVING UP after $MAX_RETRIES retries: ${e.errorCodeName} (${kind.name})")
            statusText = null
            overlayVisible = false
            player?.let { p -> if (p.duration > 0) resumePositionMs = p.currentPosition }
            releasePlayer()
            endSession()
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
        DiagLog.log("player", "retry $consecutiveFailures/$MAX_RETRIES in ${delayMs / 1000}s after ${e.errorCodeName}")
        statusText = "Reconnecting…  ($consecutiveFailures/$MAX_RETRIES)"
        handler.postDelayed({
            val current = request
            if (visible && current != null) {
                player?.let { p -> if (p.duration > 0) resumePositionMs = p.currentPosition }
                releasePlayer()
                startAttempt(current)
            }
        }, delayMs)
    }

    /**
     * Loading feedback and the stall timeout. A Plex server whose drive is asleep can take
     * 10–30 s to send the first bytes; without this the screen just stayed black (seen with an
     * 80 GB file on 2026-12-01). Short waits show nothing; longer ones say what's happening; a
     * minute without data ends the wait: an error panel when starting, the usual quiet retries
     * mid-video.
     */
    private fun onPlayerState(owner: ExoPlayer, state: Int) {
        // The first BUFFERING arrives inside buildPlayer's prepare(), before `player` is set
        // (it's null then: the old one is always released first).
        if (player != null && owner !== player) return
        handler.removeCallbacksAndMessages(LOAD_TOKEN)
        if (state == Player.STATE_READY) everReady = true
        if (state != Player.STATE_BUFFERING) {
            loading = null
            return
        }
        val title = request?.title ?: return
        val starting = !everReady
        fun later(ms: Long, block: () -> Unit) =
            handler.postAtTime({ if (owner === player) block() }, LOAD_TOKEN, SystemClock.uptimeMillis() + ms)
        if (starting) {
            later(1_500) { loading = LoadingNote("Loading $title…", null, true) }
            later(8_000) {
                Log.i(TAG, "Still waiting for the server to send '$title'")
                loading = LoadingNote(
                    "Waiting for your Plex server…",
                    "Its drive may be waking up. This can take up to a minute.",
                    true,
                )
            }
        } else {
            later(2_000) { loading = LoadingNote("Buffering…", null, false) }
            later(10_000) {
                Log.i(TAG, "Still waiting for data mid-video")
                loading = LoadingNote("Waiting for your Plex server…", null, false)
            }
        }
        later(LOAD_TIMEOUT_MS) { onLoadStalled(starting) }
    }

    private fun onLoadStalled(starting: Boolean) {
        val current = request ?: return
        Log.w(TAG, "No video data for ${LOAD_TIMEOUT_MS / 1000}s ${if (starting) "starting" else "mid-video"}: '${current.title}'")
        if (!starting) {
            onPlaybackFailed(
                PlaybackException("No data for ${LOAD_TIMEOUT_MS / 1000}s", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT),
            )
            return
        }
        statusText = null
        overlayVisible = false
        releasePlayer()
        endSession()
        error = PlayerError(
            "Couldn't load ${current.title}",
            "Your Plex server didn't send any of the video for a minute. It may be busy, or its drive may be asleep. Try again, or skip to the next video.",
            FailureKind.OTHER,
        )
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
        val renderersFactory = object : DefaultRenderersFactory(app) {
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
                            it.userGain = VolumeCurve.amplitude(volumePercent) * fade
                            leveler = it
                        },
                        TeeAudioProcessor(AudioLevelMeter("output")),
                    ),
                )
                .setEnableFloatOutput(false)
                .setEnableAudioOutputPlaybackParameters(false)
                .build()
        }

        val trackSelector = DefaultTrackSelector(app).apply {
            setParameters(buildUponParameters().setTunnelingEnabled(false))
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        // Media requests carry the Plex token as a header, so it never appears in a URL or log.
        val dataSourceFactory = OkHttpDataSource.Factory(app.mediaHttp)
            .setDefaultRequestProperties(attempt.headers)

        return ExoPlayer.Builder(app, renderersFactory)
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
                // QuietEventLogger leaves out the two lines per media chunk that flooded logcat's small
                // buffer; a debug build can ask for all of them (`--es cmd events --ez on true`).
                val verbose = BuildConfig.DEBUG && prefs.getBoolean(KEY_VERBOSE_EVENTS, false)
                addAnalyticsListener(if (verbose) EventLogger(TAG_EVENTS) else QuietEventLogger)
                addAnalyticsListener(DiagnosticsListener)
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = onPlaybackFailed(error)

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            consecutiveFailures = 0
                            statusText = null
                        }
                    }

                    override fun onSurfaceSizeChanged(width: Int, height: Int) = onVideoSurface(this@apply, width, height)

                    override fun onPlaybackStateChanged(playbackState: Int) = onPlayerState(this@apply, playbackState)

                    override fun onRenderedFirstFrame() {
                        if (!frameRendered) DiagLog.log("player", "first frame rendered; surface=${surfaceSize.width}x${surfaceSize.height}")
                        frameRendered = true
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
                resumePositionMs?.let { seekTo(it) }
                resumePositionMs = null
                playWhenReady = !videoPaused
            }
    }

    /**
     * Media3's event log without its "loading" lines. Those come twice per chunk (35,000 of
     * 35,500 lines in one day's log) and made Android drop the app's own log lines.
     */
    private object QuietEventLogger : EventLogger(TAG_EVENTS) {
        override fun onIsLoadingChanged(eventTime: AnalyticsListener.EventTime, isLoading: Boolean) = Unit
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
            DiagLog.log("player", "audio position advancing")
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long,
        ) {
            Log.w(TAG, "Audio underrun: bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs")
            DiagLog.log("player", "audio underrun: bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs")
        }

        override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
            Log.e(TAG, "Audio sink error", audioSinkError)
            DiagLog.log("player", "AUDIO SINK ERROR: ${audioSinkError.javaClass.simpleName}")
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            for (group in tracks.groups) {
                for (i in 0 until group.length) {
                    if (!group.isTrackSelected(i)) continue
                    val f = group.getTrackFormat(i)
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> "Selected video: ${f.sampleMimeType} ${f.codecs} ${f.width}x${f.height} ${f.frameRate}fps".also { Log.i(TAG, it); DiagLog.log("player", it) }
                        C.TRACK_TYPE_AUDIO -> "Selected audio: ${f.sampleMimeType} ${f.codecs} ${f.channelCount}ch ${f.sampleRate}Hz lang=${f.language}".also { Log.i(TAG, it); DiagLog.log("player", it) }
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
                DiagLog.log("player", "looped back to the start (was at ${oldPosition.positionMs / 1000}s)")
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
            DiagLog.log("player", "state $name")
        }

        override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
            Log.i(TAG, "isPlaying=$isPlaying")
            DiagLog.log("player", "isPlaying=$isPlaying")
        }

        override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
            Log.e(TAG, "Player error: ${error.errorCodeName}", error)
            DiagLog.log("player", "PLAYER ERROR: ${error.errorCodeName} (${generateSequence<Throwable>(error) { it.cause }.last().javaClass.simpleName})")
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
        const val KEY_VERBOSE_EVENTS = "verbose_events"
        const val NO_PICTURE_MS = 5_000L
        val PICTURE_TOKEN = Any()

        const val PREFS_NAME = "poc"
        /** The leveled 0–150% scale (the old 0–200% "video_volume_percent" meant something else). */
        const val KEY_VOLUME_PERCENT = "ambience_level_percent"
        const val KEY_SPOTIFY_CAPTION = "spotify_caption"
        const val KEY_AUTO_RESUME = "auto_resume"
        const val MAX_RETRIES = 5
        /** How long the video may wait for data before giving up (see [onPlayerState]). */
        const val LOAD_TIMEOUT_MS = 60_000L
        val LOAD_TOKEN = Any()
    }
}
