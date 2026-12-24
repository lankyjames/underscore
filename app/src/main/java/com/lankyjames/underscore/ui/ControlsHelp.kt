package com.lankyjames.underscore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text

/**
 * The overlay's Info button: what the remote's keys and each control-row button do, plus a
 * line on the dashboard gestures. Static text; Back or Close dismisses it.
 */
@Composable
fun ControlsHelp(fadesAfter: String?, onReportProblem: () -> Unit, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    var marked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { close.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    TvDialog(onDismiss = onDismiss, width = 880.dp) {
        Text("Controls", style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HelpHeading("The remote, during playback")
                KeyRow("OK", "Show the controls")
                KeyRow("Left / Right", "On the volume bar: ambience volume")
                KeyRow("Up / Down", "Ambience volume in 5% steps (100% sits at music loudness)")
                KeyRow("Back", "Hide the controls, then back to the dashboard; the scene keeps playing")
                KeyRow("Play / pause", "Controls Spotify, never the video")
                KeyRow("TV volume", "Both sounds together")
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HelpHeading("The control row")
                GlyphRow({ SeekGlyph(forward = false, tint = it) }, "Back / forward 30 seconds")
                IconRow(PlayerIcons.Pause, "Pause or play the video (Spotify carries on)")
                IconRow(PlayerIcons.SkipNext, "Next video in the library")
                IconRow(PlayerIcons.Sleep, "Sleep timer: fade out, pause Spotify, stop")
                IconRow(PlayerIcons.SaveScene, "Save as scene: this video at this volume")
                IconRow(PlayerIcons.MusicNote, "Spotify caption in the corner, on or off")
                IconRow(PlayerIcons.Library, "Back to the dashboard")
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "On the dashboard: hold OK on a video to save it as a scene, or on a scene to rename or delete it." +
                if (fadesAfter != null) " After $fadesAfter without a button press it fades back to the playing scene (Settings → Dashboard)." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = AmbienceTokens.TextSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onDismiss, modifier = Modifier.focusRequester(close)) { Text("Close") }
            OutlinedButton(onClick = {
                if (!marked) onReportProblem()
                marked = true
            }) { Text(if (marked) "Marked. Thanks." else "Report a problem") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Something just went wrong? Report a problem marks this moment in the diagnostic log on this device (never uploaded).",
            style = MaterialTheme.typography.bodySmall,
            color = AmbienceTokens.TextSecondary,
        )
    }
}

@Composable
private fun HelpHeading(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = AmbienceTokens.Highlight)
}

@Composable
private fun KeyRow(key: String, what: String) {
    Row {
        Text(key, style = MaterialTheme.typography.titleSmall, color = AmbiencePalette.Linen, modifier = Modifier.width(130.dp))
        Text(what, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun IconRow(icon: ImageVector, what: String) =
    GlyphRow({ Icon(icon, contentDescription = null, tint = it, modifier = Modifier.size(22.dp)) }, what)

@Composable
private fun GlyphRow(glyph: @Composable (androidx.compose.ui.graphics.Color) -> Unit, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterStart) { glyph(AmbiencePalette.Linen) }
        Text(what, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary, modifier = Modifier.weight(1f))
    }
}
