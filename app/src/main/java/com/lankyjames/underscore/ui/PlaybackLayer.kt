package com.lankyjames.underscore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lankyjames.underscore.playback.AmbiencePlayback

/**
 * Everything drawn over full-screen video: title card, status, quick-volume toast, the
 * OK/center overlay, and the error panel. Back hides the overlay first; otherwise it leaves
 * full screen (the scene keeps playing) or, with an error showing, closes the scene.
 */
@Composable
fun PlaybackLayer(playback: AmbiencePlayback, onLeaveFullScreen: () -> Unit) {
    val error = playback.error
    BackHandler(enabled = error == null && !playback.overlayVisible) { onLeaveFullScreen() }
    BackHandler(enabled = error == null && playback.overlayVisible) { playback.overlayVisible = false }
    BackHandler(enabled = error != null) {
        playback.dismissError()
        onLeaveFullScreen()
    }

    Box(Modifier.fillMaxSize()) {
        InfoOverlay(
            text = playback.infoText,
            shownCount = playback.infoShownCount,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 40.dp),
        )
        StatusNote(
            playback.statusText ?: if (playback.videoPaused && !playback.overlayVisible) "Video paused  ·  OK for controls" else null,
            Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 40.dp),
        )
        if (!playback.overlayVisible) {
            VolumeToast(
                percent = playback.volumePercent,
                changeCount = playback.volumeChangeCount,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
            )
        }
        val request = playback.request
        if (playback.overlayVisible && error == null && request != null) {
            PlaybackOverlay(
                title = request.title,
                description = request.description,
                player = playback.player,
                paused = playback.videoPaused,
                volumePercent = playback.volumePercent,
                busyText = playback.busyText,
                hasNext = request.next != null,
                onVolumeStep = { playback.setVolume(playback.volumePercent + it) },
                onTogglePause = playback::togglePause,
                onSeekBy = playback::seekBy,
                onNext = playback::playNext,
                onBackToLibrary = {
                    playback.overlayVisible = false
                    onLeaveFullScreen()
                },
                onTimeout = { playback.overlayVisible = false },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        if (error != null) {
            PlayerErrorPanel(
                title = error.title,
                detail = error.detail,
                onRetry = playback::retryNow,
                onBackToLibrary = {
                    playback.dismissError()
                    onLeaveFullScreen()
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
