package com.lankyjames.underscore.playback

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Taps the decoded PCM just before it reaches the AudioTrack and logs its loudness every
 * few seconds ("RMS -23 dBFS, peak -6 dBFS"), before the app's volume is applied. It answers
 * "is there actually sound in this stream?" when the speakers seem silent.
 */
@OptIn(UnstableApi::class)
class AudioLevelMeter(private val label: String) : TeeAudioProcessor.AudioBufferSink {

    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sumSquares = 0.0
    private var peak = 0
    private var samples = 0L
    private var windowStart = SystemClock.elapsedRealtime()
    private var meterStart = SystemClock.elapsedRealtime()

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        this.encoding = encoding
        this.channels = channelCount
        Log.i(TAG, "Audio level meter ($label): ${sampleRateHz}Hz ${channelCount}ch encoding=$encoding")
        meterStart = SystemClock.elapsedRealtime()
        reset()
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (encoding != C.ENCODING_PCM_16BIT) return
        val shorts = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        while (shorts.hasRemaining()) {
            val s = shorts.get().toInt()
            sumSquares += s.toDouble() * s
            val a = if (s < 0) -s else s
            if (a > peak) peak = a
            samples++
        }
        val now = SystemClock.elapsedRealtime()
        // Every 5 s for the first 30 s after (re)start, then once a minute for long sessions.
        val window = if (now - meterStart < 30_000) WINDOW_MS else LONG_WINDOW_MS
        if (now - windowStart >= window && samples > 0) {
            val rms = sqrt(sumSquares / samples) / 32768.0
            Log.i(TAG, "Audio level ($label): RMS ${dbfs(rms)} dBFS, peak ${dbfs(peak / 32768.0)} dBFS")
            reset()
        }
    }

    private fun reset() {
        sumSquares = 0.0
        peak = 0
        samples = 0
        windowStart = SystemClock.elapsedRealtime()
    }

    private fun dbfs(level: Double): String =
        if (level <= 1e-6) "-inf" else "%.1f".format(20 * log10(level))

    private companion object {
        const val TAG = "Underscore"
        const val WINDOW_MS = 5_000L
        const val LONG_WINDOW_MS = 60_000L
    }
}
