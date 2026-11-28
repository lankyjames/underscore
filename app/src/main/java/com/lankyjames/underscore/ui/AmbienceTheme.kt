package com.lankyjames.underscore.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Midnight Pine & Ember: the app's one palette (dark only). See DESIGN.md for the roles,
 * contrast figures and the rules (notably: card focus rings are off-white, never ember).
 *
 * Five base colors; everything else is mixed from them.
 */
object AmbiencePalette {
    // Base
    val Pine = Color(0xFF091B1B)        // background
    val Surface = Color(0xFF132E2C)     // panels, dialogs
    val Ember = Color(0xFFD6905D)       // accent
    val Linen = Color(0xFFEDE6DA)       // primary text, focus ring
    val Mist = Color(0xFFA9C1BB)        // secondary text

    // Derived (OKLab mixes of the base colors)
    val Band = Color(0xFF0B1F1F)        // 22% surface over pine: alternate row bands
    val SurfaceRaised = Color(0xFF2B413E) // surface + 12% linen: placeholders, raised panels
    val SurfaceFocus = Color(0xFF1E3A37)  // between surface and raised: focused rows/list items
    val Hairline = Color(0xFF283735)    // 16% linen over pine: dividers
    val Outline = Color(0xFF4E5855)     // 34% linen over pine: outlines, unfocused borders
    val EmberLine = Color(0xFF745940)   // 55% ember over pine: accent borders
    val EmberDeep = Color(0xFF5C4130)   // ember container (selected chips, "Last played" tag)
    val OnEmber = Color(0xFF071717)     // text on ember

    // Status (added for the app; checked against Pine and Surface)
    val Coral = Color(0xFFE8836F)       // errors
    val CoralDeep = Color(0xFF5A2A24)   // error container
    val CoralPale = Color(0xFFF6D5CC)   // text on error container
    val Sage = Color(0xFF8CC5A0)        // connected / OK

    // Over video: neutral black, not pine (pine scrims make video look muddy)
    val Scrim = Color.Black
}

/** Non-Material roles the screens need. Use these instead of hard-coded colors. */
object AmbienceTokens {
    /** Card and symbol-button focus ring + glow. Off-white so it shows on fire/sunset thumbnails. */
    val FocusRing = AmbiencePalette.Linen
    val FocusGlow = AmbiencePalette.Linen.copy(alpha = 0.25f)
    /** Thumbnail placeholder (was 0xFF2A2F36). */
    val Placeholder = AmbiencePalette.SurfaceRaised
    /** Floating panels and error dialogs over video (was 0xF01C2127). */
    val PanelOverVideo = AmbiencePalette.Surface.copy(alpha = 0.94f)
    /** Busy/status text in the playback overlay (was Amber 0xFFF4B860). */
    val StatusText = AmbiencePalette.Ember
    /** Focused-control name in the playback overlay (was Cyan 0xFF7FE3FF). */
    val HintText = AmbiencePalette.Linen
    /** Links and codes on the sign-in screen (was Plex gold 0xFFE5A00D). */
    val Highlight = AmbiencePalette.Ember
    /** Error text (was 0xFFFF8A80). */
    val ErrorText = AmbiencePalette.Coral
    /** Secondary text (replaces Color.White.copy(alpha = 0.65f) and similar). */
    val TextSecondary = AmbiencePalette.Mist
}

val AmbienceColorScheme: ColorScheme = darkColorScheme(
    primary = AmbiencePalette.Ember,
    onPrimary = AmbiencePalette.OnEmber,
    primaryContainer = AmbiencePalette.EmberDeep,
    onPrimaryContainer = AmbiencePalette.Linen,
    inversePrimary = Color(0xFF8A5530),
    secondary = AmbiencePalette.Mist,
    onSecondary = AmbiencePalette.OnEmber,
    secondaryContainer = AmbiencePalette.SurfaceRaised,
    onSecondaryContainer = AmbiencePalette.Linen,
    tertiary = AmbiencePalette.Sage,
    onTertiary = AmbiencePalette.OnEmber,
    tertiaryContainer = AmbiencePalette.SurfaceRaised,
    onTertiaryContainer = AmbiencePalette.Linen,
    background = AmbiencePalette.Pine,
    onBackground = AmbiencePalette.Linen,
    surface = AmbiencePalette.Surface,
    onSurface = AmbiencePalette.Linen,
    surfaceVariant = AmbiencePalette.SurfaceRaised,
    onSurfaceVariant = AmbiencePalette.Mist,
    // Neutral tint: an ember tint would wash elevated surfaces orange.
    surfaceTint = AmbiencePalette.Surface,
    inverseSurface = AmbiencePalette.Linen,
    inverseOnSurface = AmbiencePalette.Pine,
    error = AmbiencePalette.Coral,
    onError = AmbiencePalette.OnEmber,
    errorContainer = AmbiencePalette.CoralDeep,
    onErrorContainer = AmbiencePalette.CoralPale,
    border = AmbiencePalette.Outline,
    borderVariant = AmbiencePalette.Hairline,
    scrim = AmbiencePalette.Scrim,
)

/**
 * Wrap each activity's content in this instead of `MaterialTheme(colorScheme = darkColorScheme())`.
 * The root `Surface` then paints Pine automatically.
 */
@Composable
fun AmbienceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AmbienceColorScheme, content = content)
}
