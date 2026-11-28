package com.example.ambience.playback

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
    private val attempts: () -> PlaybackAttempt,
) {
    fun newAttempt(): PlaybackAttempt = attempts()
}

/**
 * Hands a request from the library screen to PlayerActivity in memory, so the token never
 * travels in an Intent. If the process died meanwhile, the player finds nothing and closes.
 */
object PlaybackHolder {
    @Volatile
    var request: PlaybackRequest? = null
}
