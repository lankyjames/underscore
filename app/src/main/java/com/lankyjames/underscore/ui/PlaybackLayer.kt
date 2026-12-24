package com.lankyjames.underscore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lankyjames.underscore.playback.AmbiencePlayback
import com.lankyjames.underscore.spotify.NowPlaying

/**
 * Everything drawn over full-screen video: title card, status, the Spotify caption,
 * quick-volume toast, the OK/center overlay, and the error panel. Back hides the overlay first; otherwise it leaves
 * full screen (the scene keeps playing) or, with an error showing, closes the scene.
 */
@Composable
fun PlaybackLayer(
    playback: AmbiencePlayback,
    nowPlaying: NowPlaying?,
    spotifyAccess: Boolean,
    onLeaveFullScreen: () -> Unit,
    onSaveScene: () -> Unit,
    sleepLabel: String?,
    sleepFading: Boolean,
    onSleepTimer: () -> Unit,
    sleepDialogOpen: Boolean,
    fadesAfter: String?,
) {
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) {
        ControlsHelp(fadesAfter = fadesAfter, onReportProblem = { playback.reportProblem("Info panel") }, onDismiss = {
            showHelp = false
            playback.overlayVisible = true // back to the controls, not bare video
        })
    }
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
        val loading = playback.loading
        if (loading != null && loading.starting && error == null) {
            LoadingCard(loading.text, loading.detail, Modifier.align(Alignment.Center))
        }
        StatusNote(
            playback.statusText
                ?: loading?.takeIf { !it.starting && error == null }?.text
                ?: (if (sleepFading) "Sleep timer: fading out" else null)
                ?: if (playback.videoPaused && !playback.overlayVisible) "Video paused  ·  OK for controls" else null,
            Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 40.dp),
        )
        // Bottom-left Spotify caption (switchable). Hidden under the overlay and error panel.
        val caption = spotifyAccess && playback.spotifyCaption && nowPlaying?.hasTrack == true
        if (!playback.overlayVisible && error == null && playback.spotifyCaption) {
            SpotifyCaption(nowPlaying, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 40.dp))
        }
        if (!playback.overlayVisible) {
            VolumeToast(
                percent = playback.volumePercent,
                changeCount = playback.volumeChangeCount,
                // Above the caption when it's showing, so the two never overlap.
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (caption) 140.dp else 48.dp),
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
                captionOn = if (spotifyAccess) playback.spotifyCaption else null,
                onToggleCaption = playback::toggleSpotifyCaption,
                onSaveScene = if (request.scene != null) onSaveScene else null,
                sleepLabel = sleepLabel,
                onSleepTimer = onSleepTimer,
                onInfo = { showHelp = true },
                dialogOpen = showHelp || sleepDialogOpen,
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
                onNext = if (request?.next != null) playback::playNext else null,
                busyText = playback.busyText,
            )
        }
    }
}
