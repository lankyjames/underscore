package com.lankyjames.underscore.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.lankyjames.underscore.history.SceneUsage
import com.lankyjames.underscore.playback.AmbiencePlayback
import com.lankyjames.underscore.weather.WeatherNow
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val CardShape = RoundedCornerShape(12.dp)
private val PanelShape = RoundedCornerShape(16.dp)

/**
 * The dashboard: header (clock, date, weather, sleep timer, settings), the Now Playing hero,
 * Recent ambience and Browse rows. Drawn over the playing scene (dimmed) when one is loaded,
 * otherwise over Pine. Focus starts on the hero's main button.
 */
@Composable
fun DashboardScreen(
    state: UiState.Home,
    playback: AmbiencePlayback,
    recent: List<SceneUsage>,
    weather: WeatherNow?,
    onWatch: () -> Unit,
    onStop: () -> Unit,
    onPlayScene: (SceneUsage) -> Unit,
    onOpenLibrary: (String) -> Unit,
    onSettings: () -> Unit,
    onSleepTimer: () -> Unit,
) {
    val heroButton = remember { FocusRequester() }
    val active = playback.isActive
    val panel = if (active) AmbiencePalette.Surface.copy(alpha = 0.82f) else AmbiencePalette.Surface

    // Focus the hero on arrival, and again when its main button changes (history loaded,
    // scene started or stopped, error), since the old button leaving takes focus with it.
    val heroKey = when {
        active && playback.error != null -> "error"
        active -> "playing"
        recent.isNotEmpty() -> "resume"
        else -> "browse"
    }
    LaunchedEffect(heroKey) { focusWhenReady(heroButton) }

    Column(Modifier.fillMaxSize().padding(top = 27.dp)) {
        // Fixed header; the rows below scroll under it.
        Header(weather = weather, onSleepTimer = onSleepTimer, onSettings = onSettings, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 36.dp, end = 36.dp, top = 4.dp, bottom = 27.dp),
        ) {
        Hero(
            modifier = Modifier.padding(horizontal = 12.dp),
            state = state,
            playback = playback,
            last = recent.firstOrNull(),
            panel = panel,
            focus = heroButton,
            onWatch = onWatch,
            onStop = onStop,
            onPlayScene = onPlayScene,
            onOpenLibrary = onOpenLibrary,
        )
        if (recent.isNotEmpty()) {
            RowTitle("Recent ambience")
            val firstRecent = remember { FocusRequester() }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.dpadRow(firstRecent),
            ) {
                itemsIndexed(recent, key = { _, it -> "${it.scene.serverId}:${it.scene.ratingKey}" }) { index, usage ->
                    SceneCard(
                        usage,
                        state.thumbs,
                        onClick = { onPlayScene(usage) },
                        modifier = if (index == 0) Modifier.focusRequester(firstRecent) else Modifier,
                    )
                }
            }
        }
        if (state.libraries.isNotEmpty()) {
            RowTitle("Browse")
            val firstLibrary = remember { FocusRequester() }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.dpadRow(firstLibrary),
            ) {
                itemsIndexed(state.libraries, key = { _, it -> it.key }) { index, section ->
                    LibraryCard(
                        section.title,
                        section.kindLabel,
                        panel,
                        onClick = { onOpenLibrary(section.key) },
                        modifier = if (index == 0) Modifier.focusRequester(firstLibrary) else Modifier,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "${state.serverName}${state.userName?.let { "  ·  Signed in as $it" } ?: ""}",
            style = MaterialTheme.typography.bodySmall,
            color = AmbienceTokens.TextSecondary.copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        }
    }
}

@Composable
private fun Header(weather: WeatherNow?, onSleepTimer: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L) // tick on the minute
        }
    }
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"))

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(time, style = MaterialTheme.typography.displaySmall, color = AmbiencePalette.Linen)
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), style = MaterialTheme.typography.titleMedium, color = AmbienceTokens.TextSecondary)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (weather != null) {
                Text(
                    "${weather.temperature}${weather.unit}  ·  ${weather.description}",
                    style = MaterialTheme.typography.titleLarge,
                    color = AmbiencePalette.Linen,
                )
                Text(
                    listOfNotNull(
                        if (weather.high != null && weather.low != null) "H ${weather.high}°  L ${weather.low}°" else null,
                        weather.place.name,
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmbienceTokens.TextSecondary,
                )
                // CC BY 4.0 attribution, next to where the data is shown.
                Text("Weather data by Open-Meteo.com", style = MaterialTheme.typography.labelSmall, color = AmbienceTokens.TextSecondary.copy(alpha = 0.6f))
            } else {
                Text("Weather: set a location in Settings", style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary)
            }
        }
        Spacer(Modifier.width(24.dp))
        OutlinedButton(onClick = onSleepTimer) { Text("Sleep timer") }
        Spacer(Modifier.width(12.dp))
        OutlinedButton(onClick = onSettings) { Text("Settings") }
    }
}

@Composable
private fun Hero(
    modifier: Modifier = Modifier,
    state: UiState.Home,
    playback: AmbiencePlayback,
    last: SceneUsage?,
    panel: Color,
    focus: FocusRequester,
    onWatch: () -> Unit,
    onStop: () -> Unit,
    onPlayScene: (SceneUsage) -> Unit,
    onOpenLibrary: (String) -> Unit,
) {
    val request = playback.request
    val error = playback.error
    val thumbPath = request?.scene?.thumb ?: last?.scene?.thumb
    Row(
        modifier
            .fillMaxWidth()
            .height(210.dp)
            .background(panel, PanelShape)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlexThumb(
            path = thumbPath,
            thumbs = state.thumbs,
            width = 640,
            height = 360,
            modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f).background(AmbienceTokens.Placeholder, CardShape),
        )
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(1f)) {
            val (label, title, detail) = when {
                request != null && error != null -> Triple("Playback stopped", request.title, error.title)
                request != null -> Triple(if (playback.videoPaused) "Paused" else "Now playing", request.title, request.description)
                last != null -> Triple("Last played", last.scene.title, "${played(last.seconds)} played")
                else -> Triple("Nothing playing yet", "Pick a scene to start", "Browse a library below")
            }
            Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = AmbienceTokens.Highlight)
            Spacer(Modifier.height(4.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = AmbienceTokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.dpadRow()) {
                val main = Modifier.focusRequester(focus)
                when {
                    request != null && error != null -> {
                        Button(onClick = playback::retryNow, modifier = main) { Text("Try again") }
                        OutlinedButton(onClick = onStop) { Text("Stop") }
                    }
                    request != null -> {
                        Button(onClick = onWatch, modifier = main) { Text("Watch") }
                        if (request.next != null) OutlinedButton(onClick = playback::playNext) { Text("Next video") }
                        OutlinedButton(onClick = onStop) { Text("Stop") }
                    }
                    last != null -> Button(onClick = { onPlayScene(last) }, modifier = main) { Text("Resume") }
                    state.libraries.isNotEmpty() -> {
                        val first = state.libraries.first()
                        Button(onClick = { onOpenLibrary(first.key) }, modifier = main) { Text("Browse ${first.title}") }
                    }
                    else -> Unit
                }
            }
            playback.busyText?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.StatusText)
            }
        }
    }
}

@Composable
private fun RowTitle(text: String) {
    Spacer(Modifier.height(22.dp))
    Text(text, style = MaterialTheme.typography.titleLarge, color = AmbiencePalette.Linen, modifier = Modifier.padding(horizontal = 12.dp))
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SceneCard(usage: SceneUsage, thumbs: Thumbnails, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(228.dp)) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, AmbienceTokens.FocusRing), shape = CardShape)),
            glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = AmbienceTokens.FocusGlow, elevation = 12.dp)),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            PlexThumb(usage.scene.thumb, thumbs, 640, 360, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(usage.scene.title, style = MaterialTheme.typography.titleSmall, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${played(usage.seconds)} played", style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary)
    }
}

@Composable
private fun LibraryCard(title: String, kind: String, panel: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(CardShape),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        colors = CardDefaults.colors(containerColor = panel, focusedContainerColor = AmbiencePalette.SurfaceFocus),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, AmbienceTokens.FocusRing), shape = CardShape)),
        modifier = modifier.width(228.dp).height(84.dp),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(kind, style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary)
        }
    }
}

/**
 * A D-pad row: Left/Right stay inside it (otherwise Right on the last card jumps to whatever
 * is nearest on screen, like the header's Settings button), and entering it from above or
 * below lands on the last-focused item, or [first] the first time.
 */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.dpadRow(first: FocusRequester? = null): Modifier =
    focusProperties {
        exit = { direction ->
            if (direction == FocusDirection.Left || direction == FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default
        }
    }.then(if (first != null) Modifier.focusRestorer(first) else Modifier.focusGroup())

/** "1h 12m played" style durations from seconds. */
private fun played(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600}h ${seconds % 3600 / 60}m"
    seconds >= 60 -> "${seconds / 60}m"
    else -> "${seconds}s"
}

/** Requests focus once the target is laid out (it may not be on the first frame). */
private suspend fun focusWhenReady(requester: FocusRequester) {
    repeat(10) {
        if (runCatching { requester.requestFocus() }.getOrDefault(false)) return
        withFrameNanos { }
    }
}
