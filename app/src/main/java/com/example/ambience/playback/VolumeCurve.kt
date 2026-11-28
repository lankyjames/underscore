package com.example.ambience.playback

import kotlin.math.pow

/**
 * The in-app ambience volume, 0–200%.
 *
 * - 0–100% attenuates with ExoPlayer's `player.volume` ([gainFor], squared so equal steps
 *   sound roughly equal).
 * - 100–200% boosts quiet sources by up to [MAX_BOOST_DB] through [BoostLimiter] ([boostFor]),
 *   since `player.volume` can't go above the file's own level.
 */
object VolumeCurve {
    const val DEFAULT_PERCENT = 100
    const val MAX_PERCENT = 200
    const val STEP_PERCENT = 5
    const val MAX_BOOST_DB = 12f

    fun clamp(percent: Int): Int = percent.coerceIn(0, MAX_PERCENT)

    /** ExoPlayer's linear amplitude gain for the 0–100% part. */
    fun gainFor(percent: Int): Float = (percent.coerceIn(0, 100) / 100f).let { it * it }

    /** 100→200% maps linearly in dB to 0→+[MAX_BOOST_DB]. */
    fun boostDb(percent: Int): Float = (percent - 100).coerceAtLeast(0) / 100f * MAX_BOOST_DB

    fun boostFor(percent: Int): Float = 10.0.pow(boostDb(percent) / 20.0).toFloat()

    /** "85%", or "150%  ·  +6.0 dB boost". */
    fun label(percent: Int): String =
        if (percent > 100) "$percent%  ·  +${"%.1f".format(boostDb(percent))} dB boost" else "$percent%"
}
