package com.lankyjames.underscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import com.lankyjames.underscore.BuildConfig
import com.lankyjames.underscore.spotify.NowPlaying

private const val GRANT_COMMAND =
    "adb shell cmd notification allow_listener com.lankyjames.underscore/com.lankyjames.underscore.spotify.NowPlayingListener"

/** Settings: server, library, weather location (Open-Meteo search), Spotify access and caption, sign out. */
@Composable
fun SettingsScreen(
    state: UiState.Settings,
    onChangeServer: () -> Unit,
    onChangeLibrary: () -> Unit,
    onSearch: (String) -> Unit,
    onPickPlace: (com.lankyjames.underscore.weather.WeatherPlace) -> Unit,
    onClearPlace: () -> Unit,
    spotifyAccess: Boolean,
    nowPlaying: NowPlaying?,
    captionOn: Boolean,
    onToggleCaption: () -> Unit,
    autoResume: Boolean,
    onToggleAutoResume: () -> Unit,
    idleMinutes: Int,
    onNextIdle: () -> Unit,
    returnToVideo: Boolean,
    onToggleReturnToVideo: () -> Unit,
    themeName: String,
    seasonalThemes: Boolean,
    onOpenThemes: () -> Unit,
    onToggleSeasonal: () -> Unit,
    onSignOut: () -> Unit,
    onReportProblem: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val removeButton = remember { FocusRequester() }
    // New results: jump to the first one, so OK picks it.
    LaunchedEffect(state.results) { if (state.results.isNotEmpty()) runCatching { firstResult.requestFocus() } }
    // A place was just picked: the result list (and the focused result) disappears, so focus
    // would fall into the text field and pop the keyboard up again. Land on "Remove" instead.
    var shownPlace by remember { mutableStateOf(state.weatherPlace) }
    // Removed: the focused Remove button disappears; land on the search box.
    LaunchedEffect(state.weatherPlace) {
        if (state.weatherPlace != shownPlace) {
            withFrameNanos { }
            runCatching { if (state.weatherPlace != null) removeButton.requestFocus() else field.requestFocus() }
        }
        shownPlace = state.weatherPlace
    }
    // Leaving Settings mid-typing must not leave the keyboard up (it would eat the next Back).
    val keyboard = LocalSoftwareKeyboardController.current
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 80.dp, vertical = 40.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(24.dp))
        Column(Modifier.width(820.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ListItem(
                selected = false,
                onClick = onChangeServer,
                modifier = Modifier.focusRequester(first),
                headlineContent = { Text("Plex server") },
                supportingContent = { Text(listOfNotNull(state.serverName, state.userName?.let { "signed in as $it" }).joinToString("  ·  ")) },
                trailingContent = { Text("Change") },
            )
            ListItem(
                selected = false,
                onClick = onChangeLibrary,
                // Down goes to the search field (not the Search button beside it).
                modifier = Modifier.focusProperties { down = field },
                headlineContent = { Text("Library") },
                supportingContent = { Text(state.libraryTitle ?: "None chosen") },
                trailingContent = { Text("Change") },
            )

            SectionTitle("Weather location")
            Text(
                state.weatherPlace?.let { "Now: ${it.label}" } ?: "Not set. Search for your town or city.",
                style = MaterialTheme.typography.bodyLarge,
                color = AmbienceTokens.TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            PlaceSearch(initial = state.query, searching = state.searching, onSearch = onSearch, fieldFocus = field)
            state.searchMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary) }
            state.results.forEachIndexed { index, place ->
                ListItem(
                    selected = false,
                    onClick = { onPickPlace(place) },
                    modifier = if (index == 0) Modifier.focusRequester(firstResult) else Modifier,
                    headlineContent = { Text(place.name) },
                    supportingContent = { Text(listOfNotNull(place.admin1, place.country).joinToString(", ")) },
                )
            }
            if (state.weatherPlace != null) {
                OutlinedButton(onClick = onClearPlace, modifier = Modifier.focusRequester(removeButton)) { Text("Remove location") }
            }
            Text(
                "Search and weather by Open-Meteo.com · Location data based on GeoNames. Only the place you pick is sent, never your IP-based location.",
                style = MaterialTheme.typography.labelSmall,
                color = AmbienceTokens.TextSecondary.copy(alpha = 0.7f),
            )

            SectionTitle("Spotify")
            ListItem(
                selected = false,
                onClick = {},
                headlineContent = { Text("Now playing access") },
                supportingContent = {
                    Text(
                        when {
                            !spotifyAccess ->
                                "Not granted. The Shield has no setting for it; run this from your computer once:\n$GRANT_COMMAND"
                            nowPlaying?.hasTrack == true ->
                                "Granted. Spotify: ${nowPlaying.title}${nowPlaying.artist?.let { " by $it" } ?: ""}" +
                                    if (nowPlaying.isPlaying) "" else " (paused)"
                            else -> "Granted. Spotify isn't playing anything right now."
                        },
                    )
                },
            )
            ListItem(
                selected = false,
                onClick = onToggleCaption,
                enabled = spotifyAccess,
                headlineContent = { Text("Spotify caption during playback") },
                supportingContent = { Text("The track, artist, and album art in the bottom-left corner of full-screen video.") },
                trailingContent = { Switch(checked = captionOn && spotifyAccess, onCheckedChange = null) },
            )

            SectionTitle("Look")
            ListItem(
                selected = false,
                onClick = onOpenThemes,
                headlineContent = { Text("Theme") },
                supportingContent = { Text("Colour palettes, plus season and holiday themes.") },
                trailingContent = { Text(themeName) },
            )
            ListItem(
                selected = false,
                onClick = onToggleSeasonal,
                headlineContent = { Text("Season and holiday themes automatically") },
                supportingContent = { Text("Spring and Summer through their seasons, and 16 holidays on their own dates, from New Year's Eve to Yule. Your theme shows the rest of the year. Theme, above, lists the dates.") },
                trailingContent = { Switch(checked = seasonalThemes, onCheckedChange = null) },
            )

            SectionTitle("Dashboard")
            ListItem(
                selected = false,
                onClick = onToggleReturnToVideo,
                headlineContent = { Text("Fade back to the video") },
                supportingContent = {
                    Text(
                        if (returnToVideo) {
                            "On. While a scene is playing, the dashboard fades back to it after 5 seconds without a button press. Any button brings the dashboard back."
                        } else {
                            "Off. The dashboard stays over the playing scene until idle mode, below."
                        },
                    )
                },
                trailingContent = { Switch(checked = returnToVideo, onCheckedChange = null) },
            )
            ListItem(
                selected = false,
                onClick = onNextIdle,
                headlineContent = { Text("Idle mode") },
                supportingContent = {
                    Text(
                        if (idleMinutes == 0) {
                            if (returnToVideo) "Off. With nothing playing, the dashboard stays up until you leave it." else "Off. The dashboard stays up until you leave it."
                        } else {
                            if (returnToVideo) {
                                "After $idleMinutes min without a button press, the dashboard dims if nothing is playing. Any button brings it back."
                            } else {
                                "After $idleMinutes min without a button press, the dashboard fades away to the playing scene (or dims if nothing is playing). Any button brings it back."
                            }
                        },
                    )
                },
                trailingContent = { Text(if (idleMinutes == 0) "Off" else "$idleMinutes min") },
            )

            ListItem(
                selected = false,
                onClick = onToggleAutoResume,
                headlineContent = { Text("Resume the scene when you come back") },
                supportingContent = {
                    Text(
                        if (autoResume) {
                            "On. Coming back to Underscore starts the scene that was playing, where it left off."
                        } else {
                            "Off. Coming back to Underscore shows the dashboard; press Resume to carry on where you left off."
                        },
                    )
                },
                trailingContent = { Switch(checked = autoResume, onCheckedChange = null) },
            )

            SectionTitle("Help")
            ListItem(
                selected = false,
                onClick = onReportProblem,
                headlineContent = { Text("Report a problem") },
                supportingContent = { Text("Press this right after something goes wrong (black screen, silence, a freeze). It writes a marker into the diagnostic log kept on this device, so the moment is easy to find. Nothing is sent anywhere.") },
            )

            SectionTitle("Account")
            ListItem(
                selected = false,
                onClick = onSignOut,
                headlineContent = { Text("Sign out of Plex") },
                supportingContent = { Text("You'll need to link this device again at plex.tv/link.") },
            )
            Spacer(Modifier.height(16.dp))
            Text("Underscore ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(18.dp))
    Text(text, style = MaterialTheme.typography.titleLarge, color = AmbiencePalette.Linen)
    Spacer(Modifier.height(4.dp))
}

/** The place search box ([TvTextBox]) and its Search button. */
@Composable
private fun PlaceSearch(initial: String, searching: Boolean, onSearch: (String) -> Unit, fieldFocus: FocusRequester) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val keyboard = LocalSoftwareKeyboardController.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvTextBox(
            value = text,
            onValueChange = { text = it },
            placeholder = "Town or city, e.g. Springfield  (press OK to type)",
            imeAction = ImeAction.Search,
            onImeAction = { onSearch(text) },
            focusRequester = fieldFocus,
            modifier = Modifier.width(520.dp),
        )
        Spacer(Modifier.width(12.dp))
        Button(onClick = {
            keyboard?.hide()
            runCatching { fieldFocus.requestFocus() }
            onSearch(text)
        }) { Text(if (searching) "Searching…" else "Search") }
    }
}
