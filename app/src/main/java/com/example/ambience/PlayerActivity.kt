package com.example.ambience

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
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ambience.playback.AudioLevelMeter
import com.example.ambience.playback.BoostLimiter
import com.example.ambience.playback.PlaybackAttempt
import com.example.ambience.playback.PlaybackHolder
import com.example.ambience.playback.PlaybackRequest
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * Full-screen looping player for one [PlaybackRequest] (a Plex video or the test clip),
 * with the Phase 0 audio setup so it mixes with Spotify.
 *
 * The player never requests audio focus, so starting it does not tell Spotify to pause,
 * and Spotify taking focus later does not pause this player.
 *
 * D-pad up/down changes only this app's volume (ExoPlayer's software gain on its own
 * AudioTrack); Spotify's level is untouched. The remote's volume keys still change the
 * system/TV volume, which affects both.
 */
/** Most the in-app volume can boost a quiet source above its own level (at 200%). */
private const val MAX_BOOST_DB = 12f

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player by mutableStateOf<ExoPlayer?>(null)
    private var volumePercent by mutableIntStateOf(DEFAULT_VOLUME_PERCENT)
    private var request: PlaybackRequest? = null
    private var boostLimiter: BoostLimiter? = null
    private var attempt: PlaybackAttempt? = null
    private var consecutiveFailures = 0
    private var started = false
    private val handler = Handler(Looper.getMainLooper())

    /** Title card shown for a few seconds when playback starts. */
    private var infoText by mutableStateOf<String?>(null)
    private var infoShownCount by mutableIntStateOf(0)

    /** Incremented on every volume change so the overlay restarts its hide timer. */
    private var volumeChangeCount by mutableIntStateOf(0)

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumePercent = prefs.getInt(KEY_VOLUME_PERCENT, DEFAULT_VOLUME_PERCENT)
        setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ContentFrame(player = player, modifier = Modifier.fillMaxSize())
                    InfoOverlay(
                        text = infoText,
                        shownCount = infoShownCount,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 40.dp),
                    )
                    VolumeOverlay(
                        percent = volumePercent,
                        changeCount = volumeChangeCount,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                    )
                }
            }
        }
    }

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
        // Fires for the initial press and for auto-repeat while the button is held.
        val step = volumeStepFor(keyCode) ?: return super.onKeyDown(keyCode, event)
        setVideoVolume(volumePercent + step)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        volumeStepFor(keyCode) != null || super.onKeyUp(keyCode, event)

    private fun volumeStepFor(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> VOLUME_STEP_PERCENT
        KeyEvent.KEYCODE_DPAD_DOWN -> -VOLUME_STEP_PERCENT
        else -> null
    }

    private fun setVideoVolume(percent: Int) {
        volumePercent = percent.coerceIn(0, MAX_VOLUME_PERCENT)
        player?.volume = gainFor(volumePercent)
        boostLimiter?.gain = boostFor(volumePercent)
        prefs.edit { putInt(KEY_VOLUME_PERCENT, volumePercent) }
        volumeChangeCount++
        Log.i(TAG, "Video volume $volumePercent% (gain=${"%.3f".format(gainFor(volumePercent))}, boost=${"%.1f".format(boostDb(volumePercent))} dB)")
    }

    override fun onStart() {
        super.onStart()
        val current = PlaybackHolder.request
        if (current == null) {
            Log.w(TAG, "No playback request (app was restarted?); closing player")
            finish()
            return
        }
        request = current
        started = true
        consecutiveFailures = 0
        startAttempt(current)
        infoText = "${current.title}\n${current.description}"
        infoShownCount++
    }

    override fun onStop() {
        started = false
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onStop()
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
     * Ambience runs for hours, so a network blip or an expired transcode session shouldn't end
     * it: retry with a fresh attempt (a new transcode session) a few times before giving up.
     */
    private fun onPlaybackFailed(error: PlaybackException) {
        consecutiveFailures++
        if (consecutiveFailures > MAX_RETRIES) {
            Log.e(TAG, "Giving up after $MAX_RETRIES retries: ${error.errorCodeName}")
            infoText = "Playback stopped: ${error.errorCodeName}\nPress Back to return to the library."
            infoShownCount++
            return
        }
        val delayMs = 3_000L * consecutiveFailures
        Log.w(TAG, "Playback failed (${error.errorCodeName}); retry $consecutiveFailures/$MAX_RETRIES in ${delayMs / 1000}s")
        handler.postDelayed({
            val current = request
            if (started && current != null) {
                releasePlayer()
                startAttempt(current)
            }
        }, delayMs)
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
                        BoostLimiter().also {
                            it.gain = boostFor(volumePercent)
                            boostLimiter = it
                        },
                        // After the boost, before ExoPlayer's 0-100% volume is applied.
                        TeeAudioProcessor(AudioLevelMeter("after boost")),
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
                        if (isPlaying) consecutiveFailures = 0
                    }
                })
                volume = gainFor(volumePercent)
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(
                    MediaItem.Builder()
                        .setUri(attempt.url)
                        .apply { if (attempt.isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
                        .build(),
                )
                prepare()
                playWhenReady = true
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
        const val TAG = "Ambience"
        const val TAG_EVENTS = "Ambience-Events"

        const val PREFS_NAME = "poc"
        const val KEY_VOLUME_PERCENT = "video_volume_percent"
        const val DEFAULT_VOLUME_PERCENT = 100
        /** 100% = the file's own level; above that the limiter boosts, up to [MAX_BOOST_DB]. */
        const val MAX_VOLUME_PERCENT = 200
        const val VOLUME_STEP_PERCENT = 5
        const val MAX_RETRIES = 5

        /**
         * Maps the 0-100 slider to ExoPlayer's linear amplitude gain. Squaring makes equal
         * steps sound roughly equal, instead of the top half barely changing loudness.
         */
        fun gainFor(percent: Int): Float = (percent.coerceAtMost(100) / 100f).let { it * it }

        /** 100→200% maps linearly in dB to 0→+12 dB of limited boost. */
        fun boostDb(percent: Int): Float = (percent - 100).coerceAtLeast(0) / 100f * MAX_BOOST_DB

        fun boostFor(percent: Int): Float = Math.pow(10.0, boostDb(percent) / 20.0).toFloat()
    }
}

@Composable
private fun VolumeOverlay(percent: Int, changeCount: Int, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(changeCount) {
        if (changeCount == 0) return@LaunchedEffect
        visible = true
        delay(2_000)
        visible = false
    }
    if (!visible) return

    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val boost = if (percent > 100) "  (+${"%.1f".format((percent - 100) / 100f * MAX_BOOST_DB)} dB boost)" else ""
        Text(text = "Video volume  $percent%$boost", color = Color.White, fontSize = 20.sp)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .width(320.dp)
                .height(6.dp)
                .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(3.dp)),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(percent / 200f)
                    .background(Color.White, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun InfoOverlay(text: String?, shownCount: Int, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(shownCount) {
        if (shownCount == 0) return@LaunchedEffect
        visible = true
        delay(5_000)
        visible = false
    }
    if (!visible || text == null) return
    Text(
        text = text,
        color = Color.White,
        fontSize = 20.sp,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 14.dp),
    )
}
