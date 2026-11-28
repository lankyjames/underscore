package com.lankyjames.underscore.playback

import kotlin.math.pow

/**
 * The in-app ambience volume, 0–150%, applied inside [AmbienceLeveler] after it has leveled
 * the video to music loudness.
 *
 * - 100% = the leveler's target, about the loudness Spotify normalizes music to.
 * - 0–100% attenuates (squared amplitude, so equal steps sound roughly equal: 50% ≈ -12 dB).
 * - 100–150% adds up to [MAX_EXTRA_DB] more, held under the limiter's ceiling.
 */
object VolumeCurve {
    const val DEFAULT_PERCENT = 80
    const val MAX_PERCENT = 150
    const val STEP_PERCENT = 5
    const val MAX_EXTRA_DB = 6f

    fun clamp(percent: Int): Int = percent.coerceIn(0, MAX_PERCENT)

    /** Linear amplitude for [AmbienceLeveler.userGain]. */
    fun amplitude(percent: Int): Float =
        if (percent <= 100) (percent.coerceAtLeast(0) / 100f).let { it * it } else 10f.pow(extraDb(percent) / 20f)

    fun extraDb(percent: Int): Float = (percent - 100).coerceAtLeast(0) / 50f * MAX_EXTRA_DB

    /** "85%", or "125%  ·  +3.0 dB". */
    fun label(percent: Int): String =
        if (percent > 100) "$percent%  ·  +${"%.1f".format(extraDb(percent))} dB" else "$percent%"
}
