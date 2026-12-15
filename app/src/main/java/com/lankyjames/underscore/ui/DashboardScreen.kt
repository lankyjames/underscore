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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.lankyjames.underscore.history.SavedScene
import com.lankyjames.underscore.history.SpotifyContext
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.lankyjames.underscore.playback.VolumeCurve
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import com.lankyjames.underscore.spotify.NowPlaying
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.lankyjames.underscore.history.SceneUsage
import com.lankyjames.underscore.playback.AmbiencePlayback
import com.lankyjames.underscore.weather.WeatherNow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val CardShape = RoundedCornerShape(12.dp)
private val PanelShape = RoundedCornerShape(16.dp)

/**
 * The dashboard: header (clock, date, weather, sleep timer, settings), the Now Playing hero
 * (scene and Spotify), Scenes, Recent ambience and Browse rows. Drawn over the playing scene (dimmed) when one is loaded,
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
    nowPlaying: NowPlaying?,
    spotifyAccess: Boolean,
    scenes: List<SavedScene>,
    onPlaySavedScene: (SavedScene) -> Unit,
    onRenameScene: (SavedScene, String) -> Unit,
    onDeleteScene: (SavedScene) -> Unit,
    onSaveRecent: (SceneUsage) -> Unit,
    stats: DashboardStats?,
    serverStatus: ServerStatus,
    sleepLabel: String?,
    spotifyRecent: List<SpotifyContext>,
    onPlaySpotify: (SpotifyContext) -> Unit,
    onSetSceneSpotify: (SavedScene, Boolean) -> Unit,
) {
    val heroButton = remember { FocusRequester() }
    val firstScene = remember { FocusRequester() }
    var sceneMenu by remember { mutableStateOf<SavedScene?>(null) }
    // A deleted scene's card took focus with it: land on the first scene, or the hero.
    var sceneCount by remember { mutableIntStateOf(scenes.size) }
    /** The hero's scroll to the top of the page, while it runs. */
    var toTop by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(scenes.size) {
        if (scenes.size < sceneCount) {
            // Focus passed through the hero on its way here: its scroll would leave the card cut off.
            if (scenes.isNotEmpty()) toTop?.cancel()
            focusWhenReady(if (scenes.isNotEmpty()) firstScene else heroButton)
        }
        sceneCount = scenes.size
    }
    sceneMenu?.let { scene ->
        SceneDialog(
            scene = scene,
            onDismiss = { sceneMenu = null },
            onPlay = { onPlaySavedScene(scene) },
            onRename = { onRenameScene(scene, it) },
            onDelete = { onDeleteScene(scene) },
            currentSpotify = nowPlaying?.takeIf { spotifyAccess && it.hasTrack }?.contextUri,
            onUseCurrentSpotify = { onSetSceneSpotify(scene, true) },
            onRemoveSpotify = { onSetSceneSpotify(scene, false) },
        )
    }
    val active = playback.isActive
    val panel = if (active) AmbiencePalette.Surface.copy(alpha = 0.82f) else AmbiencePalette.Surface

    // Focus the hero on arrival, and again when its main button changes (history loaded,
    // scene started or stopped, error), since the old button leaving takes focus with it.
    val heroKey = when {
        active && playback.error != null -> "error"
        active -> "playing"
        playback.parked -> "parked"
        recent.isNotEmpty() -> "resume"
        else -> "browse"
    }
    LaunchedEffect(heroKey) { focusWhenReady(heroButton) }

    Column(Modifier.fillMaxSize().padding(top = 27.dp)) {
        // Fixed header; the rows below scroll under it.
        Header(weather = weather, sleepLabel = sleepLabel, onSleepTimer = onSleepTimer, onSettings = onSettings, modifier = Modifier.padding(horizontal = 48.dp))
        Spacer(Modifier.height(16.dp))
        // Compose's TV default scrolls every focused item to ~30% down the screen, which tucks
        // the hero under the header on launch. Vertically, scroll only as far as needed; the
        // rows inside keep the TV behavior.
        val rowSpec = LocalBringIntoViewSpec.current
        val density = LocalDensity.current
        val minimal = remember(density) { with(density) { MinimalScroll(above = 16.dp.toPx(), below = 64.dp.toPx()) } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides minimal) {
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(start = 36.dp, end = 36.dp, top = 4.dp, bottom = 27.dp),
        ) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
        Hero(
            // Back at the top row: show the whole page top, not just enough to see the button.
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .onFocusChanged {
                    if (!it.hasFocus) return@onFocusChanged
                    toTop?.cancel()
                    toTop = scope.launch {
                        withFrameNanos { } // after the focused button's own, shorter scroll, which would cancel this one
                        scroll.animateScrollTo(0)
                    }
                },
            state = state,
            playback = playback,
            last = recent.firstOrNull(),
            panel = panel,
            focus = heroButton,
            nowPlaying = nowPlaying,
            spotifyAccess = spotifyAccess,
            onWatch = onWatch,
            onStop = onStop,
            onPlayScene = onPlayScene,
            onOpenLibrary = onOpenLibrary,
        )
        StatsStrip(stats, state.serverName, serverStatus, Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp))
        RowTitle("Scenes")
        if (scenes.isEmpty()) {
            Text(
                "Save the video and volume you like as a scene: the bookmark button in the playback overlay, or hold OK on a video.",
                style = MaterialTheme.typography.bodyMedium,
                color = AmbienceTokens.TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.dpadRow(firstScene),
            ) {
                itemsIndexed(scenes, key = { _, it -> it.id }) { index, scene ->
                    SavedSceneCard(
                        scene,
                        state.thumbs,
                        playing = playback.isActive && playback.request?.scene?.ratingKey == scene.video.ratingKey && playback.volumePercent == scene.volumePercent,
                        onClick = { onPlaySavedScene(scene) },
                        onOptions = { sceneMenu = scene },
                        modifier = if (index == 0) Modifier.focusRequester(firstScene) else Modifier,
                    )
                }
            }
        }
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
                        onLongClick = { onSaveRecent(usage) },
                        modifier = if (index == 0) Modifier.focusRequester(firstRecent) else Modifier,
                    )
                }
            }
        }
        if (spotifyAccess && spotifyRecent.isNotEmpty()) {
            RowTitle("Recently on Spotify")
            val firstSpotify = remember { FocusRequester() }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.dpadRow(firstSpotify),
            ) {
                itemsIndexed(spotifyRecent, key = { _, it -> it.uri }) { index, context ->
                    SpotifyCard(
                        context,
                        playing = nowPlaying?.contextUri == context.uri && nowPlaying.isPlaying,
                        onClick = { onPlaySpotify(context) },
                        modifier = if (index == 0) Modifier.focusRequester(firstSpotify) else Modifier,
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
            state.userName?.let { "Signed in to Plex as $it" } ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = AmbienceTokens.TextSecondary.copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        }
        }
        }
    }
}

/**
 * Scrolls just enough to show the focused item, with margins for its focus scale and, below,
 * for the title lines under a card (the card is what has focus, not its labels).
 */
@OptIn(ExperimentalFoundationApi::class)
private class MinimalScroll(private val above: Float, private val below: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = offset - above
        val end = offset + size + below
        return when {
            start < 0f -> start
            end > containerSize -> minOf(end - containerSize, start)
            else -> 0f
        }
    }
}

@Composable
private fun Header(weather: WeatherNow?, sleepLabel: String?, onSleepTimer: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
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
        OutlinedButton(onClick = onSleepTimer) {
            Icon(PlayerIcons.Sleep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(sleepLabel?.let { "Sleep: $it" } ?: "Sleep timer")
        }
        Spacer(Modifier.width(12.dp))
        OutlinedButton(onClick = onSettings) { Text("Settings") }
    }
}

/**
 * The Now Playing hero: the scene (thumbnail, title, Watch / Next video / Stop, or Resume)
 * beside Spotify's track. The two button rows sit level at the bottom so Left/Right moves
 * between them; the whole hero is one D-pad row.
 */
@Composable
private fun Hero(
    modifier: Modifier = Modifier,
    state: UiState.Home,
    playback: AmbiencePlayback,
    last: SceneUsage?,
    panel: Color,
    focus: FocusRequester,
    nowPlaying: NowPlaying?,
    spotifyAccess: Boolean,
    onWatch: () -> Unit,
    onStop: () -> Unit,
    onPlayScene: (SceneUsage) -> Unit,
    onOpenLibrary: (String) -> Unit,
) {
    val request = playback.request
    val error = playback.error
    val thumbPath = request?.scene?.thumb ?: last?.scene?.thumb
    val scope = rememberCoroutineScope()
    Row(modifier.fillMaxWidth().height(212.dp).dpadRow(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(panel, PanelShape)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlexThumb(
                    path = thumbPath,
                    thumbs = state.thumbs,
                    width = 400,
                    height = 224,
                    modifier = Modifier.height(112.dp).aspectRatio(16f / 9f).clip(CardShape),
                )
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    val (label, title, detail) = when {
                        request != null && error != null -> Triple("Playback stopped", request.title, error.title)
                        request != null && playback.parked -> Triple("Paused when you left", request.title, request.description)
                        request != null -> Triple(if (playback.videoPaused) "Paused" else "Now playing", request.title, request.description)
                        last != null -> Triple("Last played", last.scene.title, "${played(last.seconds)} played")
                        else -> Triple("Nothing playing yet", "Pick a scene to start", "Browse a library below")
                    }
                    Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = AmbienceTokens.Highlight)
                    Spacer(Modifier.height(4.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val busy = playback.busyText ?: playback.loading?.text?.takeIf { error == null }
                    Text(
                        busy ?: detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (busy != null) AmbienceTokens.StatusText else AmbienceTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val main = Modifier.focusRequester(focus)
                when {
                    request != null && error != null -> {
                        Button(onClick = playback::retryNow, modifier = main) { Text("Try again") }
                        if (request.next != null) OutlinedButton(onClick = playback::playNext) { Text("Next video") }
                        OutlinedButton(onClick = onStop) { Text("Stop") }
                    }
                    request != null -> {
                        Button(onClick = onWatch, modifier = main) { Text(if (playback.parked) "Resume" else "Watch") }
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
        }
        SpotifyPanel(
            nowPlaying = nowPlaying,
            access = spotifyAccess,
            panel = panel,
            onControlsGone = { scope.launch { focusWhenReady(focus) } },
            modifier = Modifier.width(340.dp),
        )
    }
}

/**
 * One quiet line under the hero: this week's ambience time, most played, a time-of-day pick,
 * and the Plex server's status (a small dot: Sage when it answers, Coral when it doesn't).
 */
@Composable
private fun StatsStrip(stats: DashboardStats?, serverName: String, status: ServerStatus, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val quiet = AmbienceTokens.TextSecondary
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val parts = buildList {
            if (stats != null) {
                add(if (stats.weekSeconds > 0) "${ambienceTime(stats.weekSeconds)} of ambience this week" else "No ambience yet this week")
                stats.mostUsed?.let { add("Most played: ${it.scene.title}") }
                add("${stats.suggestion.daypart.label}: ${stats.suggestion.text}")
            }
        }
        Text(
            parts.joinToString("   ·   "),
            style = style,
            color = quiet,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (parts.isNotEmpty()) Text("   ·   ", style = style, color = quiet)
        val (dot, label) = when (status) {
            ServerStatus.CHECKING -> AmbienceTokens.TextSecondary to "$serverName: checking…"
            ServerStatus.REACHABLE -> AmbiencePalette.Sage to "$serverName: online"
            ServerStatus.UNREACHABLE -> AmbiencePalette.Coral to "$serverName: not responding"
        }
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, style = style, color = if (status == ServerStatus.UNREACHABLE) AmbiencePalette.Coral else quiet, maxLines = 1)
    }
}

@Composable
private fun RowTitle(text: String) {
    Spacer(Modifier.height(22.dp))
    Text(text, style = MaterialTheme.typography.titleLarge, color = AmbiencePalette.Linen, modifier = Modifier.padding(horizontal = 12.dp))
    Spacer(Modifier.height(6.dp))
}

/**
 * A saved scene: thumbnail, name, volume. OK plays it; holding OK opens its options. (Not the
 * remote's Menu key: the Shield keeps that for itself and never passes it to apps.)
 */
@Composable
private fun SavedSceneCard(
    scene: SavedScene,
    thumbs: Thumbnails,
    playing: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(228.dp)) {
        Card(
            onClick = onClick,
            onLongClick = onOptions,
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, AmbienceTokens.FocusRing), shape = CardShape)),
            glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = AmbienceTokens.FocusGlow, elevation = 12.dp)),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            PlexThumb(scene.video.thumb, thumbs, 640, 360, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(scene.name, style = MaterialTheme.typography.titleSmall, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (playing) "Playing  ·  ${VolumeCurve.label(scene.volumePercent)}" else "Volume ${VolumeCurve.label(scene.volumePercent)}",
            style = MaterialTheme.typography.bodySmall,
            color = if (playing) AmbienceTokens.Highlight else AmbienceTokens.TextSecondary,
        )
        if (scene.spotifyUri != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PlayerIcons.MusicNote, contentDescription = null, tint = AmbienceTokens.TextSecondary, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(scene.spotifyName ?: "Spotify playlist", style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A playlist/album seen playing on Spotify: cover, name, kind. OK plays it on the Shield. */
@Composable
private fun SpotifyCard(context: SpotifyContext, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(150.dp)) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, AmbienceTokens.FocusRing), shape = CardShape)),
            glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = AmbienceTokens.FocusGlow, elevation = 12.dp)),
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        ) {
            Box(Modifier.fillMaxSize().background(AmbienceTokens.Placeholder), contentAlignment = Alignment.Center) {
                if (context.image?.startsWith("demo:") == true) {
                    DemoCover(context.image)
                } else if (context.image != null) {
                    AsyncImage(model = context.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(PlayerIcons.MusicNote, contentDescription = null, tint = AmbienceTokens.TextSecondary, modifier = Modifier.size(40.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(context.name ?: context.kind, style = MaterialTheme.typography.titleSmall, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (playing) "Playing" else context.kind,
            style = MaterialTheme.typography.bodySmall,
            color = if (playing) AmbienceTokens.Highlight else AmbienceTokens.TextSecondary,
        )
    }
}

@Composable
private fun SceneCard(usage: SceneUsage, thumbs: Thumbnails, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(228.dp)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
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
internal fun Modifier.dpadRow(first: FocusRequester? = null): Modifier =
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
