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
    onSignOut: () -> Unit,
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
                supportingContent = { Text("The track, artist and album art in the bottom-left corner of full-screen video.") },
                trailingContent = { Switch(checked = captionOn && spotifyAccess, onCheckedChange = null) },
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

/**
 * Search box and button, TV-style: the box is a plain focusable field showing the text, so
 * D-pad focus passes over it without popping the keyboard (this keyboard ignores
 * showKeyboardOnFocus = false). OK swaps in the real text field and opens the keyboard;
 * its Search key, the Search button, or Up/Down end editing.
 */
@Composable
private fun PlaceSearch(initial: String, searching: Boolean, onSearch: (String) -> Unit, fieldFocus: FocusRequester) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var editing by remember { mutableStateOf(false) }
    val editor = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val boxFocused by interaction.collectIsFocusedAsState()
    var editorFocused by remember { mutableStateOf(false) }
    val focused = boxFocused || editorFocused
    val shape = RoundedCornerShape(10.dp)

    fun stopEditing(thenSearch: Boolean) {
        keyboard?.hide()
        editing = false
        runCatching { fieldFocus.requestFocus() }
        if (thenSearch) onSearch(text)
    }

    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos { }
            runCatching { editor.requestFocus() }
            keyboard?.show()
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(520.dp)
                .focusRequester(fieldFocus)
                .onKeyEvent {
                    val ok = it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter
                    if (ok && it.type == KeyEventType.KeyUp && !editing) {
                        editing = true
                        true
                    } else {
                        ok // swallow the matching KeyDown too
                    }
                }
                .focusable(interactionSource = interaction)
                .background(AmbiencePalette.Surface, shape)
                .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) AmbienceTokens.FocusRing else AmbiencePalette.Outline), shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (editing) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = AmbiencePalette.Linen),
                    cursorBrush = SolidColor(AmbiencePalette.Linen),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { stopEditing(thenSearch = true) }),
                    modifier = Modifier
                        .focusRequester(editor)
                        .onFocusChanged {
                            if (editorFocused && !it.isFocused) editing = false
                            editorFocused = it.isFocused
                        }
                        // A focused text field keeps the arrow keys for its cursor, which traps
                        // D-pad focus on a TV: Up/Down end editing and move on.
                        .onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (it.key) {
                                Key.DirectionDown -> { stopEditing(false); focusManager.moveFocus(FocusDirection.Down) }
                                Key.DirectionUp -> { stopEditing(false); focusManager.moveFocus(FocusDirection.Up) }
                                else -> false
                            }
                        },
                )
            } else if (text.isEmpty()) {
                Text("Town or city, e.g. Springfield  (press OK to type)", style = MaterialTheme.typography.titleMedium, color = AmbienceTokens.TextSecondary.copy(alpha = 0.7f))
            } else {
                Text(text, style = MaterialTheme.typography.titleMedium, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Button(onClick = { stopEditing(thenSearch = true) }) { Text(if (searching) "Searching…" else "Search") }
    }
}
