package com.lankyjames.underscore.playback

import com.lankyjames.underscore.diag.DiagLog
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.pow

/**
 * The sleep timer: after N minutes, or at the end of the current Spotify track, the ambience
 * fades to silence over about a minute, Spotify is paused through Level 1's media controller,
 * and the video stops, so nothing keeps the screen on and the Shield sleeps normally.
 *
 * End of track: Spotify is paused just before the track ends (or as soon as it changes, if its
 * length is unknown), then the ambience fades out. Cancelling, even mid-fade, restores the
 * volume. App-wide (owned by AmbienceApp), so it keeps running if the app is in the background.
 * Compose state; main thread only.
 */
class SleepTimer(private val playback: AmbiencePlayback) {

    sealed interface Mode {
        data class Minutes(val minutes: Int) : Mode
        data object EndOfTrack : Mode

        /** Debug builds: a 30-second timer with a 10-second fade, for testing. */
        data object Test : Mode
    }

    var mode by mutableStateOf<Mode?>(null)
        private set

    /** When it ends (elapsedRealtime); for end of track, Spotify's estimate (null if unknown). */
    var endsAt by mutableStateOf<Long?>(null)
        private set

    var fading by mutableStateOf(false)
        private set

    /** Ticks once a second while active, so the time left on screen counts down. */
    var now by mutableLongStateOf(SystemClock.elapsedRealtime())
        private set

    val isActive: Boolean get() = mode != null

    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The timer ran out (ambience faded, Spotify paused, video stopped). */
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    fun startMinutes(minutes: Int) = start(Mode.Minutes(minutes))

    fun startTest() = start(Mode.Test)

    /** Needs a Spotify track playing (the dialog only offers it then). */
    fun startEndOfTrack() = start(Mode.EndOfTrack)

    fun cancel() {
        if (mode == null) return
        Log.i(TAG, "Sleep timer cancelled${if (fading) " during the fade (volume restored)" else ""}")
        DiagLog.log("sleep", "timer cancelled${if (fading) " during the fade" else ""}")
        job?.cancel()
        reset()
    }

    private fun start(next: Mode) {
        job?.cancel()
        reset()
        mode = next
        Log.i(TAG, "Sleep timer: $next")
        DiagLog.log("sleep", "timer started: $next")
        job = scope.launch {
            when (next) {
                is Mode.Minutes -> countdown(next.minutes * 60_000L, FADE_MS)
                Mode.Test -> countdown(30_000L, 10_000L)
                Mode.EndOfTrack -> untilTrackEnds()
            }
        }
    }

    private suspend fun countdown(lengthMs: Long, fadeMs: Long) {
        val end = SystemClock.elapsedRealtime() + lengthMs
        endsAt = end
        while (tick() < end) delay(minOf(1_000L, end - now))
        fadeOut(fadeMs)
        SpotifyNowPlaying.pause()
        finish()
    }

    private suspend fun untilTrackEnds() {
        val track = SpotifyNowPlaying.state.value?.trackKey
        while (true) {
            tick()
            val np = SpotifyNowPlaying.state.value
            if (np == null || np.trackKey != track) break // changed or closed: stop now
            val left = np.remainingMs(now)
            endsAt = left?.let { now + it }
            if (left != null && np.isPlaying && left <= PAUSE_EARLY_MS) break
            delay(if (left != null && left < 2_000) 100L else 500L)
        }
        SpotifyNowPlaying.pause()
        fadeOut(FADE_MS)
        finish()
    }

    /** Fades in decibels (60 dB over [fadeMs]), which sounds even, unlike a linear ramp. */
    private suspend fun fadeOut(fadeMs: Long) {
        fading = true
        Log.i(TAG, "Sleep timer: fading the ambience out over ${fadeMs / 1000}s")
        DiagLog.log("sleep", "timer fired: fading out over ${fadeMs / 1000}s")
        val start = SystemClock.elapsedRealtime()
        while (scope.isActive) {
            val t = ((tick() - start).toFloat() / fadeMs).coerceIn(0f, 1f)
            playback.applyFade(if (t >= 1f) 0f else 10f.pow(-3f * t))
            if (t >= 1f) break
            delay(100)
        }
    }

    private fun finish() {
        Log.i(TAG, "Sleep timer: done (Spotify paused, video stopped)")
        DiagLog.log("sleep", "timer done (Spotify paused, video stopped)")
        playback.stop()
        reset()
        _finished.tryEmit(Unit)
    }

    private fun reset() {
        mode = null
        endsAt = null
        fading = false
        playback.applyFade(1f)
    }

    private fun tick(): Long {
        now = SystemClock.elapsedRealtime()
        return now
    }

    /** "23 min", "0:45", "end of track", "fading out…" for the header and overlay. */
    fun label(): String? {
        val m = mode ?: return null
        if (fading) return "fading out…"
        val left = endsAt?.let { (it - now).coerceAtLeast(0) }
        return when {
            m == Mode.EndOfTrack && left == null -> "end of track"
            m == Mode.EndOfTrack -> "end of track (${clock(left!!)})"
            left == null -> null
            left >= 60_000 -> "${(left + 59_999) / 60_000} min"
            else -> clock(left)
        }
    }

    private fun clock(ms: Long): String {
        val s = (ms + 999) / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    private companion object {
        const val TAG = "Underscore"
        const val FADE_MS = 60_000L

        /** Pause this close to the end, so the next track doesn't start playing. */
        const val PAUSE_EARLY_MS = 400L
    }
}
