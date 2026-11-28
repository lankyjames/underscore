package com.lankyjames.underscore.history

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Records one playback session of [scene] into [history]. It counts only seconds when
 * [isPlaying] is true (not paused or buffering), plus how many of those Spotify was also
 * playing, and saves every [SAVE_EVERY_SECONDS] so a long session survives the app being killed.
 *
 * Main-thread ticks once a second; the database work runs in [scope] (app-wide, so the
 * final save completes even after the activity is gone). Kept separate from PlayerActivity
 * because the player moves out of it in Phase 7.
 */
class PlayTracker(
    private val history: PlayHistory,
    private val scope: CoroutineScope,
    private val scene: SceneRef,
    private val isPlaying: () -> Boolean,
    private val spotifyPlaying: () -> Boolean,
    private val volumePercent: () -> Int,
    /** Called after the session's final save (or removal). */
    private val onEnded: () -> Unit = {},
) {
    private val handler = Handler(Looper.getMainLooper())
    /** Inserting the session row; later saves wait for it. */
    private var startJob: Job? = null
    private var id: Long? = null
    private var played = 0L
    private var spotify = 0L
    private var sinceSave = 0
    private var stopped = false

    private val tick = object : Runnable {
        override fun run() {
            if (isPlaying()) {
                played++
                if (spotifyPlaying()) spotify++
                if (++sinceSave >= SAVE_EVERY_SECONDS) save()
            }
            handler.postDelayed(this, 1_000)
        }
    }

    fun start() {
        val startedAt = System.currentTimeMillis()
        startJob = scope.launch {
            id = runCatching { history.startSession(scene, startedAt, volumePercent()) }
                .onFailure { Log.w(TAG, "History: couldn't start a session: ${it.message}") }
                .getOrNull()
        }
        handler.postDelayed(tick, 1_000)
        Log.i(TAG, "History: tracking '${scene.title}'")
    }

    /** Ends the session: a final save, or removal if the video never actually played. */
    fun stop() {
        if (stopped) return
        stopped = true
        handler.removeCallbacks(tick)
        val playedNow = played
        val spotifyNow = spotify
        val volume = volumePercent()
        val start = startJob
        scope.launch {
            start?.join()
            val sessionRowId = id ?: return@launch
            runCatching {
                if (playedNow == 0L) {
                    history.deleteSession(sessionRowId)
                } else {
                    history.updateSession(sessionRowId, playedNow, spotifyNow, volume, System.currentTimeMillis())
                }
            }.onFailure { Log.w(TAG, "History: final save failed: ${it.message}") }
            Log.i(TAG, "History: '${scene.title}' session ended, ${playedNow}s played (${spotifyNow}s with Spotify)")
            onEnded()
        }
    }

    private fun save() {
        sinceSave = 0
        val playedNow = played
        val spotifyNow = spotify
        val volume = volumePercent()
        val start = startJob
        scope.launch {
            start?.join()
            val sessionRowId = id ?: return@launch
            runCatching { history.updateSession(sessionRowId, playedNow, spotifyNow, volume, System.currentTimeMillis()) }
                .onFailure { Log.w(TAG, "History: periodic save failed: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "Underscore"
        const val SAVE_EVERY_SECONDS = 30
    }
}
