package com.lankyjames.underscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import androidx.media3.common.Player
import com.lankyjames.underscore.playback.VolumeCurve
import kotlinx.coroutines.delay

/** Over video: Linen text, Ember for status/boost, black scrims (DESIGN.md rule 2). */
private val OverlayText = AmbiencePalette.Linen
private val Amber = AmbienceTokens.StatusText

/** Seconds of no key presses before the playback overlay hides itself. */
private const val OVERLAY_TIMEOUT_MS = 6_000L

/**
 * The OK/center overlay: title and progress, ambience volume slider (focused first;
 * Left/Right adjust it), video controls, "Next video" and "Back to library". Any key press
 * restarts the hide timer. The video controls are on-screen only: the remote's own
 * play/pause key still goes to Spotify.
 */
@Composable
fun PlaybackOverlay(
    title: String,
    description: String,
    player: Player?,
    paused: Boolean,
    volumePercent: Int,
    busyText: String?,
    hasNext: Boolean,
    /** The Spotify caption switch: on, off, or null to leave the button out (no access). */
    captionOn: Boolean?,
    onToggleCaption: () -> Unit,
    /** "Save as scene", or null to leave the button out (e.g. the test clip). */
    onSaveScene: (() -> Unit)?,
    /** "Sleep timer: 23 min" when one is running, for the hint line. */
    sleepLabel: String?,
    onSleepTimer: () -> Unit,
    onInfo: () -> Unit,
    onVolumeStep: (Int) -> Unit,
    onTogglePause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onNext: () -> Unit,
    onBackToLibrary: () -> Unit,
    onTimeout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastKeyAt by remember { mutableStateOf(System.nanoTime()) }
    val slider = remember { FocusRequester() }
    val playPause = remember { FocusRequester() }
    /** Name of the focused symbol button, shown in the hint line. */
    var focusedName by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lastKeyAt) {
        delay(OVERLAY_TIMEOUT_MS)
        onTimeout()
    }
    LaunchedEffect(Unit) { focusSoon(slider) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
            .onPreviewKeyEvent {
                lastKeyAt = System.nanoTime()
                false
            }
            .padding(start = 56.dp, end = 56.dp, top = 72.dp, bottom = 36.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = OverlayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(description, style = MaterialTheme.typography.bodyLarge, color = OverlayText.copy(alpha = 0.7f), maxLines = 1)
        Spacer(Modifier.height(14.dp))
        Progress(player, paused)
        Spacer(Modifier.height(18.dp))
        VolumeSlider(
            percent = volumePercent,
            onStep = onVolumeStep,
            // Down from the slider goes to play/pause, not whichever button is nearest.
            modifier = Modifier
                .focusRequester(slider)
                .focusProperties { down = playPause }
                .onFocusChanged { if (it.isFocused) focusedName = null },
        )
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.height(6.dp))
        // Info at the left end; transport controls centered; sleep timer, Save as scene, the caption switch and "Dashboard" on the right.
        Box(Modifier.fillMaxWidth()) {
            val track = { name: String -> Modifier.onFocusChanged { if (it.isFocused) focusedName = name } }
            // Help on its own at the left end, balancing the group on the right.
            SymbolButton(onClick = onInfo, modifier = Modifier.align(Alignment.CenterStart).then(track("Controls and features"))) { tint ->
                Icon(PlayerIcons.Info, contentDescription = "Controls and features", tint = tint, modifier = Modifier.size(24.dp))
            }
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SymbolButton(onClick = { onSeekBy(-SEEK_STEP_MS) }, modifier = track("Back 30 seconds")) { tint ->
                    SeekGlyph(forward = false, tint = tint)
                }
                SymbolButton(
                    onClick = {
                        onTogglePause()
                        focusedName = if (paused) "Pause video" else "Play video"
                    },
                    large = true,
                    modifier = Modifier.focusRequester(playPause).then(track(if (paused) "Play video" else "Pause video")),
                ) { tint ->
                    Icon(
                        if (paused) PlayerIcons.Play else PlayerIcons.Pause,
                        contentDescription = if (paused) "Play video" else "Pause video",
                        tint = tint,
                        modifier = Modifier.size(34.dp),
                    )
                }
                SymbolButton(onClick = { onSeekBy(SEEK_STEP_MS) }, modifier = track("Forward 30 seconds")) { tint ->
                    SeekGlyph(forward = true, tint = tint)
                }
                if (hasNext) {
                    // Not disabled while loading: a disabled button drops focus. playNext() ignores repeats.
                    SymbolButton(onClick = onNext, modifier = track("Next video")) { tint ->
                        Icon(PlayerIcons.SkipNext, contentDescription = "Next video", tint = tint, modifier = Modifier.size(28.dp))
                    }
                }
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SymbolButton(onClick = onSleepTimer, modifier = track(sleepLabel?.let { "Sleep timer: $it" } ?: "Sleep timer")) { tint ->
                    Icon(PlayerIcons.Sleep, contentDescription = "Sleep timer", tint = if (sleepLabel != null && tint != Ink) Amber else tint, modifier = Modifier.size(22.dp))
                }
                if (onSaveScene != null) {
                    SymbolButton(onClick = onSaveScene, modifier = track("Save as scene")) { tint ->
                        Icon(PlayerIcons.SaveScene, contentDescription = "Save as scene", tint = tint, modifier = Modifier.size(24.dp))
                    }
                }
                if (captionOn != null) {
                    val name = if (captionOn) "Spotify caption: on" else "Spotify caption: off"
                    // The hint line only updates on focus changes, so update it on press too.
                    val click = {
                        onToggleCaption()
                        focusedName = if (captionOn) "Spotify caption: off" else "Spotify caption: on"
                    }
                    SymbolButton(onClick = click, modifier = track(name)) { tint ->
                        Icon(
                            if (captionOn) PlayerIcons.MusicNote else PlayerIcons.MusicOff,
                            contentDescription = name,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                SymbolButton(onClick = onBackToLibrary, modifier = track("Dashboard")) { tint ->
                    Icon(PlayerIcons.Library, contentDescription = "Dashboard", tint = tint, modifier = Modifier.size(24.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            busyText ?: focusedName ?: "",
            style = MaterialTheme.typography.titleSmall,
            color = if (busyText != null) Amber else AmbienceTokens.HintText.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Left / Right on the slider: volume  ·  Back: hide  ·  The remote's play/pause controls Spotify",
            style = MaterialTheme.typography.bodySmall,
            color = OverlayText.copy(alpha = 0.45f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

private val Ink = AmbiencePalette.Pine

/**
 * Borderless symbol button: a white glyph at rest; focused, a soft white disc with a dark
 * glyph, slightly enlarged. Handles OK/center through `clickable`.
 */
@Composable
private fun SymbolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    content: @Composable (tint: Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "focusScale")
    Box(
        modifier = modifier
            .size(if (large) 62.dp else 50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(if (focused) AmbienceTokens.FocusRing else Color.Transparent, CircleShape)
            .border(1.dp, if (large && !focused) OverlayText.copy(alpha = 0.35f) else Color.Transparent, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(if (focused) Ink else OverlayText.copy(alpha = 0.85f))
    }
}

/** Circular arrow with "30" inside: back (as drawn) or forward (mirrored arrow). */
@Composable
internal fun SeekGlyph(forward: Boolean, tint: Color) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            PlayerIcons.Replay,
            contentDescription = if (forward) "Forward 30 seconds" else "Back 30 seconds",
            tint = tint,
            modifier = Modifier.size(32.dp).graphicsLayer { scaleX = if (forward) -1f else 1f },
        )
        Text("30", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tint, modifier = Modifier.offset(y = 2.dp))
    }
}

private const val SEEK_STEP_MS = 30_000L

/** Position / duration and a thin bar, refreshed twice a second while the overlay is open. */
@Composable
private fun Progress(player: Player?, paused: Boolean) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            position = player?.currentPosition ?: 0L
            duration = player?.duration?.takeIf { it > 0 } ?: 0L
            delay(500)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .height(4.dp)
                .background(OverlayText.copy(alpha = 0.22f), RoundedCornerShape(2.dp)),
        ) {
            if (duration > 0) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f))
                        .background(OverlayText.copy(alpha = 0.85f), RoundedCornerShape(2.dp)),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            (if (duration > 0) "${clock(position)} / ${clock(duration)}" else clock(position)) + if (paused) "  ·  Paused" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = if (paused) Amber else OverlayText.copy(alpha = 0.75f),
        )
    }
}

/** "1:02:03" or "4:05". */
private fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** A focusable 0–150% bar; Left/Right step it. The tick marks 100% (music loudness). */
@Composable
private fun VolumeSlider(percent: Int, onStep: (Int) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.DirectionLeft -> { onStep(-VolumeCurve.STEP_PERCENT); true }
                    Key.DirectionRight -> { onStep(VolumeCurve.STEP_PERCENT); true }
                    else -> false
                }
            }
            .focusable()
            .background(OverlayText.copy(alpha = if (focused) 0.10f else 0.04f), shape)
            .border(BorderStroke(1.dp, OverlayText.copy(alpha = if (focused) 0.7f else 0f)), shape)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Ambience volume", style = MaterialTheme.typography.titleMedium, color = OverlayText)
        Spacer(Modifier.width(20.dp))
        VolumeBar(percent, Modifier.width(360.dp), bright = focused)
        Spacer(Modifier.width(20.dp))
        Text(
            VolumeCurve.label(percent),
            style = MaterialTheme.typography.titleMedium,
            color = if (percent > 100) Amber else OverlayText,
            modifier = Modifier.width(220.dp),
        )
    }
}

@Composable
private fun VolumeBar(percent: Int, modifier: Modifier = Modifier, bright: Boolean = true) {
    Box(
        modifier
            .height(8.dp)
            .background(OverlayText.copy(alpha = 0.22f), RoundedCornerShape(4.dp)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(percent / VolumeCurve.MAX_PERCENT.toFloat())
                .background(if (percent > 100) Amber else OverlayText.copy(alpha = if (bright) 1f else 0.8f), RoundedCornerShape(4.dp)),
        )
        // Tick at 100% (music loudness).
        Box(Modifier.fillMaxWidth(100f / VolumeCurve.MAX_PERCENT).align(Alignment.CenterStart)) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(2.dp)
                    .height(16.dp)
                    .background(OverlayText.copy(alpha = 0.6f)),
            )
        }
    }
}

/** Small volume readout for the quick D-pad Up/Down adjustment while the overlay is hidden. */
@Composable
fun VolumeToast(percent: Int, changeCount: Int, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(changeCount) {
        if (changeCount == 0) return@LaunchedEffect
        visible = true
        delay(2_000)
        visible = false
    }
    if (!visible) return
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Ambience volume  ${VolumeCurve.label(percent)}", color = OverlayText, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        VolumeBar(percent, Modifier.width(320.dp))
    }
}

/** Title card (and short notices) in the top-left, shown for a few seconds. */
@Composable
fun InfoOverlay(text: String?, shownCount: Int, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(shownCount) {
        if (shownCount == 0) return@LaunchedEffect
        visible = true
        delay(5_000)
        visible = false
    }
    if (!visible || text == null) return
    Text(
        text = text,
        color = OverlayText,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 14.dp),
    )
}

/** Shown when playback can't recover by itself; "Try again" has focus. */
@Composable
fun PlayerErrorPanel(
    title: String,
    detail: String,
    onRetry: () -> Unit,
    onBackToLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(title, detail) { focusSoon(retry) }
    Column(
        modifier = modifier
            .width(760.dp)
            .background(AmbienceTokens.PanelOverVideo, RoundedCornerShape(16.dp))
            .padding(36.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = OverlayText)
        Spacer(Modifier.height(10.dp))
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = OverlayText.copy(alpha = 0.8f))
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Button(onClick = onRetry, modifier = Modifier.focusRequester(retry)) { Text("Try again") }
            OutlinedButton(onClick = onBackToLibrary) { Text("Close") }
        }
    }
}

/** Small status line (e.g. "Reconnecting…") in the top-right. */
@Composable
fun StatusNote(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = Amber,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

/** Requests focus once the target is laid out (it may not be on the first frame). */
private suspend fun focusSoon(requester: FocusRequester) {
    repeat(10) {
        if (runCatching { requester.requestFocus() }.getOrDefault(false)) return
        withFrameNanos { }
    }
}
