package com.example.ambience.ui

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.example.ambience.plex.PlexMetadata
import kotlinx.coroutines.delay
import kotlin.math.abs

private val CardShape = RoundedCornerShape(10.dp)

/**
 * TV-style scrolling: keep the focused row about 30% down the screen, so the grid scrolls
 * ahead of the user instead of only when focus reaches the bottom edge.
 */
@OptIn(ExperimentalFoundationApi::class)
private val PivotBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val itemSize = abs(size)
        val target = 0.3f * containerSize
        val leadingEdge = if (itemSize <= containerSize && containerSize - target < itemSize) {
            containerSize - itemSize
        } else {
            target
        }
        return offset - leadingEdge
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun LibraryScreen(
    state: UiState.Library,
    onSelect: (PlexMetadata) -> Unit,
    onChangeLibrary: () -> Unit,
    onChangeServer: () -> Unit,
    onPlayTest: () -> Unit,
    onSignOut: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    val firstItem = remember { FocusRequester() }
    val libraryButton = remember { FocusRequester() }
    var initialFocusDone by rememberSaveable(state.section.key) { mutableStateOf(false) }
    val posters = state.section.usesPosters

    Column(Modifier.fillMaxSize()) {
        // Top bar: what's showing, and the actions. D-pad Up from the first row lands here.
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 28.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(state.section.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        state.serverName,
                        countLabel(state),
                        state.userName?.let { "Signed in as $it" },
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val small = ButtonDefaults.ContentPadding
                OutlinedButton(onClick = onChangeLibrary, modifier = Modifier.focusRequester(libraryButton), contentPadding = small) { Text("Libraries") }
                OutlinedButton(onClick = onChangeServer, contentPadding = small) { Text("Server") }
                OutlinedButton(onClick = onPlayTest, contentPadding = small) { Text("Test video") }
                OutlinedButton(onClick = onSignOut, contentPadding = small) { Text("Sign out") }
            }
        }

        Box(Modifier.weight(1f)) {
            when {
                state.items.isEmpty() && state.loading -> CenteredNote("Loading ${state.section.title}…")
                state.items.isEmpty() -> CenteredNote(state.error ?: "This library is empty.")
                else -> CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoViewSpec) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(if (posters) 6 else 4),
                        // Room around the edges so focused (scaled-up) cards aren't clipped.
                        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        // Coming back down from the top bar returns to the last focused card.
                        modifier = Modifier.fillMaxSize().focusRestorer(firstItem),
                    ) {
                        itemsIndexed(state.items, key = { _, item -> item.ratingKey }, contentType = { _, _ -> "card" }) { index, item ->
                            MediaCard(
                                item = item,
                                thumbs = state.thumbs,
                                posters = posters,
                                showEpisodeInfo = state.section.type == "show",
                                onClick = { onSelect(item) },
                                modifier = if (index == 0) Modifier.focusRequester(firstItem) else Modifier,
                            )
                        }
                    }
                }
            }

            state.banner?.let { Banner(it, state.bannerId, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)) }
        }
    }

    // First time this library shows items, focus the first card; if it's empty, the Libraries button.
    LaunchedEffect(state.items.isNotEmpty(), state.loading) {
        if (initialFocusDone) return@LaunchedEffect
        if (state.items.isNotEmpty()) {
            runCatching { firstItem.requestFocus() }.onSuccess { initialFocusDone = true }
        } else if (!state.loading) {
            runCatching { libraryButton.requestFocus() }.onSuccess { initialFocusDone = true }
        }
    }
}

@Composable
private fun MediaCard(
    item: PlexMetadata,
    thumbs: Thumbnails,
    posters: Boolean,
    showEpisodeInfo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val (w, h) = if (posters) 360 to 540 else 640 to 360

    Column(modifier) {
        Card(
            onClick = onClick,
            interactionSource = interaction,
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CardShape),
            ),
            glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = Color.White.copy(alpha = 0.25f), elevation = 12.dp)),
            modifier = Modifier.fillMaxWidth().aspectRatio(if (posters) 2f / 3f else 16f / 9f),
        ) {
            Box(Modifier.fillMaxSize().background(Color(0xFF2A2F36))) {
                val path = item.thumb
                if (path != null) {
                    val context = LocalPlatformContext.current
                    val request = remember(path, thumbs) {
                        ImageRequest.Builder(context)
                            .data(thumbs.url(path, w, h))
                            .httpHeaders(NetworkHeaders.Builder().set("X-Plex-Token", thumbs.token).build())
                            .memoryCacheKey(thumbs.cacheKey(path, w, h))
                            .diskCacheKey(thumbs.cacheKey(path, w, h))
                            .listener(onError = { _, result -> logThumbFailure(result.throwable) })
                            .build()
                    }
                    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(item.title, modifier = Modifier.align(Alignment.Center).padding(12.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val alpha = if (focused) 1f else 0.7f
        Text(
            item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = Color.White.copy(alpha = alpha),
        )
        Text(
            secondaryLine(item, showEpisodeInfo),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = Color.White.copy(alpha = alpha * 0.75f),
        )
    }
}

private fun secondaryLine(item: PlexMetadata, episode: Boolean): String = if (episode) {
    listOfNotNull(
        item.grandparentTitle,
        if (item.parentIndex != null && item.index != null) "S${item.parentIndex} E${item.index}" else null,
        formatDuration(item.duration).takeIf { it != "?" },
    ).joinToString(" · ")
} else {
    listOfNotNull(item.year?.toString(), formatDuration(item.duration).takeIf { it != "?" }).joinToString(" · ")
}

private fun countLabel(state: UiState.Library): String {
    val n = state.items.size
    val total = state.totalSize
    return when {
        state.loading && total != null && n < total -> "Loading $n of $total…"
        state.loading -> "Loading…"
        else -> "$n ${if (n == 1) "item" else "items"}"
    }
}

/** Logs at most a few thumbnail failures so a bad server setup doesn't flood the log. */
private var thumbFailuresLogged = 0

private fun logThumbFailure(t: Throwable) {
    if (thumbFailuresLogged++ < 5) Log.w("Ambience", "Thumbnail failed: ${t.javaClass.simpleName}: ${t.message}")
}

@Composable
private fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun Banner(text: String, id: Int, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        visible = true
        delay(5_000)
        visible = false
    }
    if (!visible) return
    Box(
        modifier
            .width(820.dp)
            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
