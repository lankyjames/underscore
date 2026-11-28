package com.example.ambience.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Boost above 100% for quiet sources, without clipping.
 *
 * ExoPlayer's own volume only attenuates, and ambience files often already peak near 0 dBFS
 * (fireplace crackles), so a plain gain would distort. This applies [gain] and then a
 * stereo-linked peak limiter with instant attack and [RELEASE_SECONDS] release, so output
 * never exceeds [THRESHOLD]. At gain 1.0 it's a straight copy.
 */
@OptIn(UnstableApi::class)
class BoostLimiter : BaseAudioProcessor() {

    /** Linear gain, set from the UI thread; 1.0 = unchanged. */
    @Volatile
    var gain: Float = 1f

    private var channels = 2
    private var releaseCoefficient = 0.9999f
    private var envelope = 0f
    private var frame = FloatArray(8)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        channels = inputAudioFormat.channelCount
        frame = FloatArray(channels)
        releaseCoefficient = exp(-1.0 / (RELEASE_SECONDS * inputAudioFormat.sampleRate)).toFloat()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val g = gain
        if (g == 1f) {
            envelope = 0f
            out.put(inputBuffer)
            out.flip()
            return
        }
        val input = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        var pos = input.position()
        val frameBytes = 2 * channels
        val frames = size / frameBytes
        repeat(frames) {
            var peak = 0f
            for (c in 0 until channels) {
                val v = input.getShort(pos + 2 * c) / 32768f * g
                frame[c] = v
                peak = max(peak, abs(v))
            }
            envelope = max(peak, envelope * releaseCoefficient)
            val reduction = if (envelope > THRESHOLD) THRESHOLD / envelope else 1f
            for (c in 0 until channels) {
                out.putShort((frame[c] * reduction * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            pos += frameBytes
        }
        input.position(input.limit())
        out.flip()
    }

    override fun onFlush() {
        envelope = 0f
    }

    private companion object {
        /** -0.5 dBFS. */
        const val THRESHOLD = 0.944f
        const val RELEASE_SECONDS = 0.15
    }
}
