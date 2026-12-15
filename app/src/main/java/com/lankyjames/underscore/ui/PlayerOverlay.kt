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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import androidx.media3.common.Player
import com.lankyjames.underscore.playback.VolumeCurve
import kotlinx.coroutines.delay

/** Over video: Linen text, Ember for status/boost, black scrims (docs/DESIGN.md rule 2). */
private val OverlayText: Color get() = AmbiencePalette.Linen
private val Amber: Color get() = AmbienceTokens.StatusText

/** Seconds of no key presses before the playback overlay hides itself. */
private const val OVERLAY_TIMEOUT_MS = 6_000L

/**
 * The OK/center overlay: title and progress, ambience volume slider (Left/Right adjust it),
 * the video controls large on their own row (play/pause focused first), and the utility buttons
 * (info, sleep timer, save scene, caption, dashboard) small in a quiet pill below. Any key press
 * restarts the hide timer, and so does a new video starting: after Next video the overlay
 * stays up with Next still focused, so OK again skips again. The video controls are on-screen
 * only: the remote's own play/pause key still goes to Spotify.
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
    /** Help or the sleep timer menu is open on top: stay up, and start the hide timer over after. */
    dialogOpen: Boolean,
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

    LaunchedEffect(lastKeyAt, title, dialogOpen) {
        if (dialogOpen) return@LaunchedEffect
        delay(OVERLAY_TIMEOUT_MS)
        onTimeout()
    }
    LaunchedEffect(Unit) { focusSoon(playPause) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
            .onPreviewKeyEvent {
                lastKeyAt = System.nanoTime()
                false
            }
            .padding(start = 56.dp, end = 56.dp, top = 56.dp, bottom = 32.dp),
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
        Spacer(Modifier.height(20.dp))
        val track = { name: String -> Modifier.onFocusChanged { if (it.isFocused) focusedName = name } }
        // The video controls: large, on their own row, play/pause biggest with a ring.
        Row(
            modifier = Modifier.align(Alignment.CenterHorizontally).dpadRow(),
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SymbolButton(onClick = { onSeekBy(-SEEK_STEP_MS) }, size = 68.dp, modifier = track("Back 30 seconds")) { tint ->
                SeekGlyph(forward = false, tint = tint, size = 42.dp)
            }
            SymbolButton(
                onClick = {
                    onTogglePause()
                    focusedName = if (paused) "Pause video" else "Play video"
                },
                size = 92.dp,
                ring = true,
                modifier = Modifier.focusRequester(playPause).then(track(if (paused) "Play video" else "Pause video")),
            ) { tint ->
                Icon(
                    if (paused) PlayerIcons.Play else PlayerIcons.Pause,
                    contentDescription = if (paused) "Play video" else "Pause video",
                    tint = tint,
                    modifier = Modifier.size(48.dp),
                )
            }
            SymbolButton(onClick = { onSeekBy(SEEK_STEP_MS) }, size = 68.dp, modifier = track("Forward 30 seconds")) { tint ->
                SeekGlyph(forward = true, tint = tint, size = 42.dp)
            }
            if (hasNext) {
                // Not disabled while loading: a disabled button drops focus. playNext() ignores repeats.
                SymbolButton(onClick = onNext, size = 68.dp, modifier = track("Next video")) { tint ->
                    Icon(PlayerIcons.SkipNext, contentDescription = "Next video", tint = tint, modifier = Modifier.size(38.dp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        // Everything else: small, dimmer, gathered in a quiet pill below.
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .dpadRow()
                .background(OverlayText.copy(alpha = 0.07f), RoundedCornerShape(28.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val small = 42.dp
            val glyph = Modifier.size(20.dp)
            SymbolButton(onClick = onInfo, size = small, restAlpha = UtilityAlpha, modifier = track("Controls and features")) { tint ->
                Icon(PlayerIcons.Info, contentDescription = "Controls and features", tint = tint, modifier = glyph)
            }
            SymbolButton(onClick = onSleepTimer, size = small, restAlpha = UtilityAlpha, modifier = track(SLEEP_TIMER)) { tint ->
                Icon(PlayerIcons.Sleep, contentDescription = "Sleep timer", tint = if (sleepLabel != null && tint != Ink) Amber else tint, modifier = glyph)
            }
            if (onSaveScene != null) {
                SymbolButton(onClick = onSaveScene, size = small, restAlpha = UtilityAlpha, modifier = track("Save as scene")) { tint ->
                    Icon(PlayerIcons.SaveScene, contentDescription = "Save as scene", tint = tint, modifier = glyph)
                }
            }
            if (captionOn != null) {
                val name = if (captionOn) "Spotify caption: on" else "Spotify caption: off"
                // The hint line only updates on focus changes, so update it on press too.
                val click = {
                    onToggleCaption()
                    focusedName = if (captionOn) "Spotify caption: off" else "Spotify caption: on"
                }
                SymbolButton(onClick = click, size = small, restAlpha = UtilityAlpha, modifier = track(name)) { tint ->
                    Icon(if (captionOn) PlayerIcons.MusicNote else PlayerIcons.MusicOff, contentDescription = name, tint = tint, modifier = glyph)
                }
            }
            SymbolButton(onClick = onBackToLibrary, size = small, restAlpha = UtilityAlpha, modifier = track("Dashboard")) { tint ->
                Icon(PlayerIcons.Library, contentDescription = "Dashboard", tint = tint, modifier = glyph)
            }
        }
        Spacer(Modifier.height(12.dp))
        // What the focused button does (the Info button explains everything else).
        Text(
            busyText
                // Live, not set on focus: it counts down, and shows a time just picked in the menu.
                ?: sleepLabel?.takeIf { focusedName == SLEEP_TIMER }?.let { "$SLEEP_TIMER: $it" }
                ?: focusedName
                ?: " ",
            style = MaterialTheme.typography.titleSmall,
            color = if (busyText != null) Amber else AmbienceTokens.HintText.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/** Resting glyph strength for the small utility buttons, quieter than the video controls. */
private const val UtilityAlpha = 0.6f

/** The sleep timer button's name in the hint line (the time left is added while one runs). */
private const val SLEEP_TIMER = "Sleep timer"

private val Ink: Color get() = AmbiencePalette.Pine

/**
 * Borderless symbol button: a white glyph at rest; focused, a soft white disc with a dark
 * glyph, slightly enlarged. Handles OK/center through `clickable`.
 */
@Composable
private fun SymbolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    ring: Boolean = false,
    restAlpha: Float = 0.9f,
    content: @Composable (tint: Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "focusScale")
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(if (focused) AmbienceTokens.FocusRing else Color.Transparent, CircleShape)
            .border(1.5.dp, if (ring && !focused) OverlayText.copy(alpha = 0.4f) else Color.Transparent, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(if (focused) Ink else OverlayText.copy(alpha = restAlpha))
    }
}

/** Circular arrow with "30" inside: back (as drawn) or forward (mirrored arrow). */
@Composable
internal fun SeekGlyph(forward: Boolean, tint: Color, size: Dp = 32.dp) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            PlayerIcons.Replay,
            contentDescription = if (forward) "Forward 30 seconds" else "Back 30 seconds",
            tint = tint,
            modifier = Modifier.size(size).graphicsLayer { scaleX = if (forward) -1f else 1f },
        )
        Text("30", fontSize = (size.value / 4).sp, fontWeight = FontWeight.Bold, color = tint, modifier = Modifier.offset(y = size / 16))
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
    onNext: (() -> Unit)? = null,
    busyText: String? = null,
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
            if (onNext != null) OutlinedButton(onClick = onNext) { Text("Next video") }
            OutlinedButton(onClick = onBackToLibrary) { Text("Close") }
        }
        if (busyText != null) {
            Spacer(Modifier.height(16.dp))
            Text(busyText, style = MaterialTheme.typography.bodyMedium, color = Amber)
        }
    }
}

/**
 * Centred over the black screen while a video takes a while to start: three ember dots
 * breathing in turn, what's happening, and (for long waits) why.
 */
@Composable
fun LoadingCard(text: String, detail: String?, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "loading")
    val phase by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2400, easing = LinearEasing)),
        label = "phase",
    )
    Column(
        modifier = modifier
            .widthIn(max = 720.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(horizontal = 40.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(3) { i ->
                // Each dot brightens as the phase passes it, then fades back.
                val d = ((phase - i + 3f) % 3f).let { if (it > 1.5f) 3f - it else it }
                val glow = (1f - d / 1.5f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .size(12.dp)
                        .graphicsLayer { alpha = 0.25f + 0.75f * glow }
                        .background(AmbiencePalette.Ember, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(text, style = MaterialTheme.typography.titleLarge, color = OverlayText, textAlign = TextAlign.Center)
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = OverlayText.copy(alpha = 0.75f), textAlign = TextAlign.Center)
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
