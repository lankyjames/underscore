package com.lankyjames.underscore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.lankyjames.underscore.history.SavedScene
import com.lankyjames.underscore.playback.VolumeCurve

/**
 * Reports a button press to idle mode. Dialogs have their own window, so their keys never
 * pass through the activity; they call this instead.
 */
val LocalUserActivity = staticCompositionLocalOf<() -> Unit> { {} }

private enum class SceneDialogMode { MENU, RENAME, DELETE }

/**
 * Options for a saved scene (hold OK on its card): Play, Rename, Delete. Rename opens
 * the keyboard at once; Delete asks first. Back closes the dialog from any step.
 */
@Composable
fun SceneDialog(
    scene: SavedScene,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    /** What Spotify is playing from now, to offer "Use what's playing". */
    currentSpotify: String?,
    onUseCurrentSpotify: () -> Unit,
    onRemoveSpotify: () -> Unit,
) {
    var mode by remember { mutableStateOf(SceneDialogMode.MENU) }
    var name by remember { mutableStateOf(scene.name) }
    val first = remember(mode) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(mode) {
        repeat(10) {
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    fun saveName() {
        keyboard?.hide()
        onRename(name)
        onDismiss()
    }

    TvDialog(onDismiss = {
        keyboard?.hide()
        onDismiss()
    }) {
        Text(scene.name, style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                scene.video.title.takeIf { it != scene.name },
                "Ambience volume ${VolumeCurve.label(scene.volumePercent)}",
                scene.spotifyUri?.let { "Spotify: ${scene.spotifyName ?: "a playlist"}" },
            ).joinToString("  ·  "),
            style = MaterialTheme.typography.bodyMedium,
            color = AmbienceTokens.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(24.dp))
        when (mode) {
            SceneDialogMode.MENU -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onPlay(); onDismiss() }, modifier = Modifier.focusRequester(first)) { Text("Play") }
                    OutlinedButton(onClick = { mode = SceneDialogMode.RENAME }) { Text("Rename") }
                    OutlinedButton(onClick = { mode = SceneDialogMode.DELETE }) { Text("Delete") }
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                }
                // The scene's Spotify playlist: take the one playing now, or drop it.
                val canUseCurrent = currentSpotify != null && currentSpotify != scene.spotifyUri
                if (canUseCurrent || scene.spotifyUri != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (canUseCurrent) {
                            OutlinedButton(onClick = { onUseCurrentSpotify(); onDismiss() }) {
                                Text(if (scene.spotifyUri == null) "Add the Spotify playlist playing now" else "Use the Spotify playlist playing now")
                            }
                        }
                        if (scene.spotifyUri != null) OutlinedButton(onClick = { onRemoveSpotify(); onDismiss() }) { Text("No playlist") }
                    }
                }
            }
            SceneDialogMode.RENAME -> {
                TvTextBox(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Scene name",
                    imeAction = ImeAction.Done,
                    onImeAction = ::saveName,
                    focusRequester = first,
                    modifier = Modifier.fillMaxWidth(),
                    startEditing = true,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::saveName, enabled = name.isNotBlank()) { Text("Save") }
                    OutlinedButton(onClick = { keyboard?.hide(); onDismiss() }) { Text("Cancel") }
                }
            }
            SceneDialogMode.DELETE -> {
                Text("Delete this scene? The video stays in your Plex library.", style = MaterialTheme.typography.bodyLarge, color = AmbiencePalette.Linen)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Cancel has focus, so a stray OK press doesn't delete.
                    Button(onClick = { onDelete(); onDismiss() }) { Text("Delete") }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(first)) { Text("Cancel") }
                }
            }
        }
    }
}

/**
 * The app's TV dialog: a Surface panel in its own window. Keys count as activity for idle
 * mode, and a press that was already held when the dialog opened (a long press) is ignored,
 * along with its release: the remote keeps sending repeated key-downs until release, and
 * they'd reach the focused button, so the release would press it. Only a fresh key-down acts.
 */
@Composable
fun TvDialog(onDismiss: () -> Unit, width: Dp = 600.dp, content: @Composable ColumnScope.() -> Unit) {
    val userActivity = LocalUserActivity.current
    var freshPress by remember { mutableStateOf(false) }
    // Own width, not the platform's dialog width (which caps it at about half the screen).
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .onPreviewKeyEvent {
                    userActivity()
                    if (!freshPress) {
                        if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) {
                            freshPress = true
                        } else {
                            return@onPreviewKeyEvent true
                        }
                    }
                    false
                }
                .width(width)
                .background(AmbiencePalette.Surface, RoundedCornerShape(16.dp))
                .padding(28.dp),
            content = content,
        )
    }
}
