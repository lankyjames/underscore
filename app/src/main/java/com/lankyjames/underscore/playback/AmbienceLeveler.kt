package com.lankyjames.underscore.playback

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Loudness leveling for ambience, so the video can sit at the same loudness as Spotify.
 *
 * Music is mastered loud and Spotify normalizes it to about -14 LUFS; a fireplace or rain
 * video is far quieter on average (crackles peak high, the rest is soft), so a fixed boost
 * never balanced. This measures the stream's loudness the way Spotify and broadcasters do
 * (ITU-R BS.1770 K-weighting, mean square over a few seconds), and adjusts an automatic gain
 * toward [TARGET_LUFS]. The user's volume ([userGain]) is applied in the same stage, then a
 * look-ahead peak limiter keeps output under [CEILING], so at moderate volumes the crackles
 * aren't touched and at high volumes they're held down smoothly instead of clipping.
 *
 * Signal path per frame: K-weighted meter (side chain) → gain = auto × user (smoothed) →
 * 5 ms look-ahead limiter → out. 16-bit PCM in and out, any channel count.
 */
@OptIn(UnstableApi::class)
class AmbienceLeveler : BaseAudioProcessor() {

    /** Linear amplitude from the volume slider, set from the UI thread. 1.0 = target loudness. */
    @Volatile
    var userGain: Float = 1f

    private var channels = 2
    private var sampleRate = 48_000

    // K-weighting: high shelf then high pass, per channel (BS.1770-4 coefficients for this rate).
    private var shelf = Biquad.IDENTITY
    private var highPass = Biquad.IDENTITY
    private var z = DoubleArray(0) // 4 state values per channel: shelf z1, z2, high-pass z1, z2

    private var meanSquare = 0.0
    private var meterCoefficient = 0f
    private var startupMeterCoefficient = 0f
    private var autoGainDb = 0f
    private var framesSinceStart = 0L
    private var gain = 0f // smoothed total gain (auto × user), linear
    private var gainSmoothing = 0f

    // Look-ahead limiter.
    private var lookahead = 1
    private var delay = FloatArray(0)
    private var delayPos = 0
    private val window = SlidingMin()
    private var envelope = 1f
    private var attack = 0f
    private var release = 0f
    private var frameIndex = 0L

    // Logging.
    private var minEnvelopeSinceLog = 1f
    private var nextLogFrame = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        channels = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate
        shelf = Biquad.kWeightingShelf(sampleRate)
        highPass = Biquad.kWeightingHighPass(sampleRate)
        lookahead = max(1, (LOOKAHEAD_SECONDS * sampleRate).roundToInt())
        gainSmoothing = coefficient(GAIN_SMOOTHING_SECONDS)
        meterCoefficient = coefficient(METER_SECONDS)
        startupMeterCoefficient = coefficient(STARTUP_METER_SECONDS)
        delay = FloatArray(lookahead * channels)
        delayPos = 0
        z = DoubleArray(4 * channels)
        attack = 1f - exp(-5.0 / lookahead).toFloat() // reaches the needed reduction within the look-ahead
        release = coefficient(RELEASE_SECONDS)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val input = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val out = replaceOutputBuffer(size).order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = 2 * channels
        var pos = input.position()
        repeat(size / frameBytes) {
            processFrame(input, pos, out)
            pos += frameBytes
        }
        input.position(input.limit())
        out.flip()
    }

    private fun processFrame(input: ByteBuffer, pos: Int, out: ByteBuffer) {
        // 1. Meter: K-weighted mean square, summed over channels (BS.1770, all weights 1).
        var sumSquares = 0.0
        val slot = delayPos * channels
        for (c in 0 until channels) {
            val x = input.getShort(pos + 2 * c) / 32768f
            val k = highPass.process(shelf.process(x.toDouble(), z, 4 * c), z, 4 * c + 2)
            sumSquares += k * k
            delay[slot + c] = x // raw sample; gain is applied on the way out (see 3.)
        }
        val starting = framesSinceStart < STARTUP_FRAMES_SECONDS * sampleRate
        meanSquare += (if (starting) startupMeterCoefficient else meterCoefficient) * (sumSquares - meanSquare)
        framesSinceStart++

        // 2. Every 10 ms, steer the automatic gain toward the target (slowly, so it never pumps).
        if (framesSinceStart % (sampleRate / 100) == 0L) {
            val lufs = -0.691 + 10 * log10(meanSquare + 1e-12)
            if (lufs > GATE_LUFS) {
                val wanted = (TARGET_LUFS - lufs).toFloat().coerceIn(MIN_AUTO_GAIN_DB, MAX_AUTO_GAIN_DB)
                val maxStep = (if (starting) STARTUP_SLEW_DB_PER_S else SLEW_DB_PER_S) / 100f
                autoGainDb += (wanted - autoGainDb).coerceIn(-maxStep, maxStep)
            }
            if (framesSinceStart >= nextLogFrame) logState(lufs)
        }

        // 3. Gain for the frame now leaving the delay line, and the limiter's needed reduction
        //    for the frame entering it (its peak after gain), tracked as a sliding minimum.
        val targetGain = dbToLinear(autoGainDb) * userGain
        gain += gainSmoothing * (targetGain - gain)
        var peakIn = 0f
        for (c in 0 until channels) peakIn = max(peakIn, abs(delay[slot + c]))
        val needed = if (peakIn * gain > CEILING) CEILING / (peakIn * gain) else 1f
        window.push(frameIndex, needed, lookahead)
        frameIndex++

        val required = window.min()
        envelope += (if (required < envelope) attack else release) * (required - envelope)
        minEnvelopeSinceLog = min(minEnvelopeSinceLog, envelope)

        // 4. Output the delayed frame (written `lookahead` frames ago).
        delayPos = (delayPos + 1) % lookahead
        val outSlot = delayPos * channels
        var peakOut = 0f
        for (c in 0 until channels) peakOut = max(peakOut, abs(delay[outSlot + c]))
        var g = gain * envelope
        if (peakOut * g > CEILING) g = CEILING / peakOut // safety net; the envelope normally gets there first
        for (c in 0 until channels) {
            out.putShort((delay[outSlot + c] * g * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
    }

    private fun logState(lufs: Double) {
        val limitDb = 20 * log10(minEnvelopeSinceLog.toDouble())
        Log.i(
            TAG,
            "Leveler: source %.1f LUFS, auto gain %+.1f dB, volume %+.1f dB, peak limiting %.1f dB"
                .format(lufs, autoGainDb, 20 * log10(max(userGain, 1e-6f).toDouble()), limitDb),
        )
        minEnvelopeSinceLog = 1f
        nextLogFrame = framesSinceStart + sampleRate.toLong() * (if (framesSinceStart < 30L * sampleRate) 5 else 60)
    }

    /** Seeks and loops: drop the few ms in the delay line, keep the learned loudness and gain. */
    override fun onFlush() {
        delay = FloatArray(lookahead * channels)
        delayPos = 0
        window.clear()
        envelope = 1f
        if (z.size != 4 * channels) z = DoubleArray(4 * channels) else z.fill(0.0)
    }

    override fun onReset() {
        meanSquare = 0.0
        autoGainDb = 0f
        framesSinceStart = 0
        gain = 0f // fade in from silence over the first moments
        nextLogFrame = 0
        minEnvelopeSinceLog = 1f
    }

    private fun coefficient(seconds: Double): Float = (1 - exp(-1.0 / (seconds * sampleRate))).toFloat()

    private fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

    /** Direct form II transposed biquad; state lives in the caller's array at [offset], [offset+1]. */
    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        fun process(x: Double, state: DoubleArray, offset: Int): Double {
            val y = b0 * x + state[offset]
            state[offset] = b1 * x - a1 * y + state[offset + 1]
            state[offset + 1] = b2 * x - a2 * y
            return y
        }

        companion object {
            val IDENTITY = Biquad(1.0, 0.0, 0.0, 0.0, 0.0)

            /** BS.1770 stage 1 (head-related high shelf, +4 dB), derived for any sample rate. */
            fun kWeightingShelf(fs: Int): Biquad {
                val f0 = 1681.974450955533
                val g = 3.999843853973347
                val q = 0.7071752369554196
                val k = tan(Math.PI * f0 / fs)
                val vh = 10.0.pow(g / 20)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1 + k / q + k * k
                return Biquad(
                    (vh + vb * k / q + k * k) / a0,
                    2 * (k * k - vh) / a0,
                    (vh - vb * k / q + k * k) / a0,
                    2 * (k * k - 1) / a0,
                    (1 - k / q + k * k) / a0,
                )
            }

            /** BS.1770 stage 2 (RLB high pass at ~38 Hz). */
            fun kWeightingHighPass(fs: Int): Biquad {
                val f0 = 38.13547087602444
                val q = 0.5003270373238773
                val k = tan(Math.PI * f0 / fs)
                val d = 1 + k / q + k * k
                return Biquad(1.0, -2.0, 1.0, 2 * (k * k - 1) / d, (1 - k / q + k * k) / d)
            }
        }
    }

    /** Minimum over the last `width` pushed values (monotonic deque). */
    private class SlidingMin {
        private var index = LongArray(16)
        private var value = FloatArray(16)
        private var head = 0
        private var count = 0

        fun push(i: Long, v: Float, width: Int) {
            if (index.size < width + 2) {
                index = LongArray(width + 2)
                value = FloatArray(width + 2)
                head = 0
                count = 0
            }
            val cap = index.size
            while (count > 0 && value[(head + count - 1) % cap] >= v) count--
            index[(head + count) % cap] = i
            value[(head + count) % cap] = v
            count++
            while (index[head] <= i - width) {
                head = (head + 1) % cap
                count--
            }
        }

        fun min(): Float = if (count == 0) 1f else value[head]

        fun clear() {
            head = 0
            count = 0
        }
    }

    private companion object {
        const val TAG = "Underscore"

        /** Spotify's default normalization level ("Normal"). 100% volume = this loudness. */
        const val TARGET_LUFS = -14.0
        /** Below this the stream counts as silence and the gain is held (no boosting hiss). */
        const val GATE_LUFS = -50.0
        const val MAX_AUTO_GAIN_DB = 24f
        const val MIN_AUTO_GAIN_DB = -12f

        /** Loudness averaging: ~3 s, like EBU "short-term" loudness; shorter while starting. */
        const val METER_SECONDS = 3.0
        const val STARTUP_METER_SECONDS = 0.4
        const val STARTUP_FRAMES_SECONDS = 2.0
        const val SLEW_DB_PER_S = 1.5f
        const val STARTUP_SLEW_DB_PER_S = 30f
        const val GAIN_SMOOTHING_SECONDS = 0.03

        /** -1 dBFS. */
        const val CEILING = 0.891f
        const val LOOKAHEAD_SECONDS = 0.005
        const val RELEASE_SECONDS = 0.12
    }
}
