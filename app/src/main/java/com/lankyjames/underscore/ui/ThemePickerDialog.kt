package com.lankyjames.underscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val SwatchShape = RoundedCornerShape(12.dp)

/**
 * Theme picker: a swatch card per theme (its background, a panel, the accent, and a line of
 * text, in its own colors). OK switches at once, so the dialog itself recolors and you can
 * try another; the chosen one is ticked. Seasons and holidays have their own groups, with the
 * dates each one switches on by itself.
 */
@Composable
fun ThemePickerDialog(selectedId: String, seasonalOn: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val selectedCard = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { selectedCard.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    TvDialog(onDismiss = onDismiss, width = 900.dp) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Theme", style = MaterialTheme.typography.headlineSmall, color = AmbiencePalette.Linen)
        Text(
            if (seasonalOn) "Season and holiday themes switch on by themselves (Settings). The rest of the year, your pick below is used."
            else "Press OK to try one; it applies straight away.",
            style = MaterialTheme.typography.bodyMedium,
            color = AmbienceTokens.TextSecondary,
        )
        val everyday = Themes.all.filter { !it.holiday && !it.season }
        listOf("Everyday" to everyday, "Seasons" to Themes.all.filter { it.season }, "Holidays" to Themes.all.filter { it.holiday })
            .forEach { (title, themes) ->
            Spacer(Modifier.height(18.dp))
            Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = AmbienceTokens.Highlight)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                themes.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { theme ->
                            Swatch(
                                theme = theme,
                                selected = theme.id == selectedId,
                                onClick = { onPick(theme.id) },
                                modifier = if (theme.id == selectedId) Modifier.focusRequester(selectedCard) else Modifier,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        Button(onClick = onDismiss) { Text("Done") }
        }
    }
}

@Composable
private fun Swatch(theme: AppTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = theme.palette
    Column(modifier.width(190.dp)) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(SwatchShape),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                border = if (selected) Border(BorderStroke(2.dp, AmbienceTokens.Highlight), shape = SwatchShape) else Border.None,
                focusedBorder = Border(BorderStroke(3.dp, AmbienceTokens.FocusRing), shape = SwatchShape),
            ),
            colors = CardDefaults.colors(containerColor = p.pine, focusedContainerColor = p.pine),
            modifier = Modifier.fillMaxWidth().height(108.dp),
        ) {
            Box(Modifier.fillMaxSize().padding(12.dp)) {
                // A tiny panel with a line of text and the accent, in the theme's own colors.
                Column(
                    Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text("Crackling Fireplace", style = MaterialTheme.typography.titleSmall, color = p.linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Now playing", style = MaterialTheme.typography.bodySmall, color = p.mist, maxLines = 1)
                }
                Box(Modifier.align(Alignment.BottomStart).size(22.dp).background(p.ember, CircleShape))
                Box(Modifier.align(Alignment.BottomStart).padding(start = 30.dp).size(width = 60.dp, height = 22.dp).background(p.surfaceRaised, RoundedCornerShape(11.dp)))
                if (selected) {
                    Icon(PlayerIcons.Check, contentDescription = "Selected", tint = p.ember, modifier = Modifier.align(Alignment.BottomEnd).size(22.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(theme.name, style = MaterialTheme.typography.titleSmall, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        theme.dates?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AmbienceTokens.TextSecondary, maxLines = 1) }
    }
}
