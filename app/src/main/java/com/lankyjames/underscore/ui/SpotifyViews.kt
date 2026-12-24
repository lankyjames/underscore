package com.lankyjames.underscore.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedIconButton
import androidx.tv.material3.Text
import com.lankyjames.underscore.spotify.NowPlaying
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import kotlinx.coroutines.delay

private val ArtShape = RoundedCornerShape(8.dp)

/**
 * The Spotify half of the dashboard's Now Playing hero: album art, title, artist and
 * previous / play-pause / next, or a short note when access isn't granted or Spotify has no
 * track. The buttons sit at the bottom, level with the scene's buttons, so Left/Right moves
 * between the two. [onControlsGone] is called if Spotify closes while one of its buttons has
 * focus (the buttons vanish and focus would be lost).
 */
@Composable
fun SpotifyPanel(
    nowPlaying: NowPlaying?,
    access: Boolean,
    panel: Color,
    onControlsGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = nowPlaying?.takeIf { access && it.hasTrack }
    var focusInside by remember { mutableStateOf(false) }
    // Read during composition, i.e. before the buttons are removed and focus is cleared.
    val wasInside = focusInside
    val controls = track != null
    LaunchedEffect(controls) { if (!controls && wasInside) onControlsGone() }

    Column(
        modifier
            .fillMaxHeight()
            .background(panel, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .onFocusChanged { focusInside = it.hasFocus },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(track, size = 112.dp, dim = track != null && !track.isPlaying)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                val label = when {
                    track == null -> "Spotify"
                    track.isPlaying -> "Spotify"
                    else -> "Spotify  ·  Paused"
                }
                Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = AmbienceTokens.Highlight)
                Spacer(Modifier.height(4.dp))
                when {
                    !access -> PanelNote("Not connected", "Underscore needs one-time access to see Spotify. See Settings.")
                    track == null -> PanelNote("Nothing playing", "Start music in Spotify, or from your phone with Spotify Connect.")
                    else -> {
                        Text(track.title.orEmpty(), style = MaterialTheme.typography.titleMedium, color = AmbiencePalette.Linen, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        track.artist?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (track != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (track.canSkipBack) {
                    OutlinedIconButton(onClick = { SpotifyNowPlaying.skipPrevious() }) {
                        Icon(PlayerIcons.SkipPrevious, contentDescription = "Previous track", modifier = Modifier.size(20.dp))
                    }
                }
                OutlinedIconButton(onClick = SpotifyNowPlaying::playPause) {
                    Icon(
                        if (track.isPlaying) PlayerIcons.Pause else PlayerIcons.Play,
                        contentDescription = if (track.isPlaying) "Pause Spotify" else "Play Spotify",
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (track.canSkip) {
                    OutlinedIconButton(onClick = { SpotifyNowPlaying.skipNext() }) {
                        Icon(PlayerIcons.SkipNext, contentDescription = "Next track", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelNote(title: String, detail: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = AmbiencePalette.Linen, maxLines = 1)
    Text(detail, style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** Album art, or a music-note placeholder when there's none. */
@Composable
private fun Artwork(track: NowPlaying?, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val image = track?.artImage
    Box(
        modifier
            .size(size)
            .clip(ArtShape)
            .background(AmbienceTokens.Placeholder)
            .alpha(if (dim) 0.55f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(PlayerIcons.MusicNote, contentDescription = null, tint = AmbienceTokens.TextSecondary, modifier = Modifier.size(size * 0.4f))
        }
    }
}

/** Seconds a paused track stays in the caption before it fades away. */
private const val PAUSED_CAPTION_MS = 10_000L

/** How often the caption shifts a few dp, so a static block never sits on one spot of an OLED. */
private const val DRIFT_MS = 3 * 60_000L
private val DriftSteps = listOf(0 to 0, 10 to -4, 4 to -10, 14 to -2, 6 to -6)

/** Keeps the captions readable over bright video, since their panel is see-through. */
private val CaptionShadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), blurRadius = 6f)

/** The small see-through panel behind both captions, so the video shows through. */
private fun Modifier.captionPanel(start: Dp = 7.dp): Modifier = this
    .alpha(0.9f)
    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
    .padding(start = start, top = 7.dp, bottom = 7.dp, end = 14.dp)

/**
 * The bottom-left caption over full-screen video: art, title, artist. Track changes
 * cross-fade. A paused track shows "Paused", then fades out after a few seconds and comes
 * back when Spotify plays again. Nothing shows when Spotify has no track.
 */
@Composable
fun SpotifyCaption(nowPlaying: NowPlaying?, modifier: Modifier = Modifier) {
    val track = nowPlaying?.takeIf { it.hasTrack }
    var pausedLong by remember { mutableStateOf(false) }
    LaunchedEffect(track?.isPlaying, track?.title) {
        pausedLong = false
        if (track != null && !track.isPlaying) {
            delay(PAUSED_CAPTION_MS)
            pausedLong = true
        }
    }
    val (dx, dy) = burnInDrift()

    AnimatedVisibility(
        visible = track != null && !pausedLong,
        enter = fadeIn(tween(500)),
        exit = fadeOut(tween(800)),
        modifier = modifier.offset { IntOffset(dx.roundToPx(), dy.roundToPx()) },
    ) {
        // Keeps showing the last track while fading out after Spotify closes.
        var shown by remember { mutableStateOf(track) }
        if (track != null) shown = track
        val current = shown ?: return@AnimatedVisibility
        AnimatedContent(
            targetState = current,
            contentKey = { it.title to it.artist },
            transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
            label = "track",
        ) { t ->
            Row(
                Modifier.captionPanel(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(t, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.widthIn(max = 240.dp)) {
                    Text(t.title.orEmpty(), style = MaterialTheme.typography.labelLarge.copy(shadow = CaptionShadow), color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    t.artist?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall.copy(shadow = CaptionShadow), color = AmbiencePalette.Linen.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Read from the live state, not the cross-fade's snapshot: play/pause isn't a track change.
                    if (track?.isPlaying == false) {
                        Text("Paused", style = MaterialTheme.typography.labelMedium, color = AmbienceTokens.StatusText)
                    }
                }
            }
        }
    }
}

/** A few dp of slow movement every [DRIFT_MS], for anything that sits on screen for hours. */
@Composable
private fun burnInDrift(): Pair<Dp, Dp> {
    var drift by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DRIFT_MS)
            drift = (drift + 1) % DriftSteps.size
        }
    }
    val dx by animateDpAsState(DriftSteps[drift].first.dp, tween(2_000), label = "driftX")
    val dy by animateDpAsState(DriftSteps[drift].second.dp, tween(2_000), label = "driftY")
    return dx to dy
}

/**
 * Idle mode's caption over the scene: the scene's title and, when Spotify has a track, its
 * art, title and artist. Drifts like the playback caption.
 */
@Composable
fun IdleCaption(sceneTitle: String, nowPlaying: NowPlaying?, modifier: Modifier = Modifier, sleepLabel: String? = null) {
    val track = nowPlaying?.takeIf { it.hasTrack }
    val (dx, dy) = burnInDrift()
    Row(
        modifier
            .offset { IntOffset(dx.roundToPx(), dy.roundToPx()) }
            .captionPanel(start = if (track != null) 7.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (track != null) {
            Artwork(track, size = 38.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.widthIn(max = 300.dp)) {
            Text(sceneTitle, style = MaterialTheme.typography.labelLarge.copy(shadow = CaptionShadow), color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
            sleepLabel?.let {
                Text("Sleep timer: $it", style = MaterialTheme.typography.labelMedium, color = AmbienceTokens.StatusText)
            }
            if (track != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(PlayerIcons.MusicNote, contentDescription = null, tint = AmbiencePalette.Linen.copy(alpha = 0.8f), modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        listOfNotNull(track.title, track.artist?.takeIf { it.isNotBlank() }).joinToString("  ·  ") +
                            if (track.isPlaying) "" else "  (paused)",
                        style = MaterialTheme.typography.bodySmall.copy(shadow = CaptionShadow),
                        color = AmbiencePalette.Linen.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
