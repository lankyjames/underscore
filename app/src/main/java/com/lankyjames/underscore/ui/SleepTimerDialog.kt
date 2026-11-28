package com.lankyjames.underscore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.lankyjames.underscore.BuildConfig
import com.lankyjames.underscore.playback.SleepTimer

/**
 * Sleep timer choices: 15/30/60/90 minutes, or the end of the current Spotify track (only
 * when Spotify has one). With a timer running, it shows the time left and offers Cancel.
 * Debug builds add a 30-second test timer.
 */
@Composable
fun SleepTimerDialog(timer: SleepTimer, spotifyTrack: Boolean, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    fun pick(start: () -> Unit) {
        start()
        onDismiss()
    }

    TvDialog(onDismiss = onDismiss, width = 640.dp) {
        Text("Sleep timer", style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen)
        Text(
            timer.label()?.let { "Running: $it. Pick another time to replace it." }
                ?: "When it ends, the ambience fades out over a minute, Spotify pauses, and the video stops.",
            style = MaterialTheme.typography.bodyMedium,
            color = AmbienceTokens.TextSecondary,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(15, 30, 60, 90).forEachIndexed { i, minutes ->
                val m = if (i == 0) Modifier.focusRequester(first) else Modifier
                OutlinedButton(onClick = { pick { timer.startMinutes(minutes) } }, modifier = m) { Text("$minutes min") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (spotifyTrack) OutlinedButton(onClick = { pick(timer::startEndOfTrack) }) { Text("End of this track") }
            if (timer.isActive) Button(onClick = { pick(timer::cancel) }) { Text("Cancel timer") }
            if (BuildConfig.DEBUG && !Demo.on) OutlinedButton(onClick = { pick(timer::startTest) }) { Text("Test: 30 s") }
            OutlinedButton(onClick = onDismiss) { Text("Close") }
        }
    }
}
