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

/** Asks before signing out (which deletes the token and device key). Cancel has focus, so a stray OK does nothing. */
@Composable
fun SignOutDialog(onSignOut: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { cancel.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    TvDialog(onDismiss = onDismiss) {
        Text("Sign out of Plex?", style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen)
        Spacer(Modifier.height(8.dp))
        Text(
            "The video stops, and you'll need to link this device again at plex.tv/link. Your scenes and history stay.",
            style = MaterialTheme.typography.bodyLarge,
            color = AmbienceTokens.TextSecondary,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onDismiss(); onSignOut() }) { Text("Sign out") }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(cancel)) { Text("Cancel") }
        }
    }
}
