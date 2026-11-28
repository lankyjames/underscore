package com.lankyjames.underscore.playback

import com.lankyjames.underscore.history.SceneRef

/** One try at playing: where to fetch from, with which headers, and cleanup afterwards. */
class PlaybackAttempt(
    val url: String,
    /** Request headers for every media request (includes X-Plex-Token; never logged). */
    val headers: Map<String, String>,
    val isHls: Boolean,
    val onRelease: () -> Unit = {},
)

/**
 * What the player should play. [newAttempt] is called for the first try and again after a
 * playback error, so a transcode can restart with a fresh session.
 */
class PlaybackRequest(
    val title: String,
    /** Short description shown on screen, e.g. "Direct play · HEVC 4K · AAC stereo". */
    val description: String,
    /** Plex ratingKey, or null for the built-in test clip. */
    val ratingKey: String? = null,
    /** What play history records for this video; null = not recorded (test clip). */
    val scene: SceneRef? = null,
    /** Prepares the video after this one in the library, or null when there's no "next". */
    val next: (suspend () -> PrepareResult)? = null,
    private val attempts: () -> PlaybackAttempt,
) {
    fun newAttempt(): PlaybackAttempt = attempts()
}

/** Outcome of getting a video ready to play (metadata, stream choice, transcode decision). */
sealed interface PrepareResult {
    data class Ready(val request: PlaybackRequest) : PrepareResult

    data class Failed(val message: String, val kind: FailureKind = FailureKind.OTHER) : PrepareResult
}

enum class FailureKind {
    /** The server didn't answer: offline, or the network dropped. */
    SERVER_UNREACHABLE,

    /** The server rejected the token (401): the Plex sign-in needs refreshing or re-linking. */
    AUTH,

    /** This video can't be played (no media, Plex refused to convert it…). */
    OTHER,
}
