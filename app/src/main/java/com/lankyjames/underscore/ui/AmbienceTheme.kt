package com.lankyjames.underscore.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * A palette: five base colors plus the colors mixed from them. Every theme fills the same
 * roles, so screens never change; only the values do. Dark only (it's a TV in a dim room).
 */
data class Palette(
    val pine: Color, // background
    val surface: Color, // panels, dialogs
    val ember: Color, // accent
    val linen: Color, // primary text, focus ring
    val mist: Color, // secondary text
    val band: Color,
    val surfaceRaised: Color,
    val surfaceFocus: Color,
    val hairline: Color,
    val outline: Color,
    val emberLine: Color,
    val emberDeep: Color,
    val onEmber: Color,
) {
    companion object {
        /** Derives the mixed colors from the five base colors (the same recipe as Midnight Pine). */
        fun of(background: Color, surface: Color, accent: Color, text: Color, secondary: Color): Palette {
            val raised = lerp(surface, text, 0.12f)
            return Palette(
                pine = background,
                surface = surface,
                ember = accent,
                linen = text,
                mist = secondary,
                band = lerp(background, surface, 0.22f),
                surfaceRaised = raised,
                surfaceFocus = lerp(surface, raised, 0.5f),
                hairline = lerp(background, text, 0.16f),
                outline = lerp(background, text, 0.34f),
                emberLine = lerp(background, accent, 0.55f),
                emberDeep = lerp(background, accent, 0.40f),
                onEmber = lerp(background, Color.Black, 0.2f),
            )
        }
    }
}

/** What drifts through the startup scene. */
/** NONE: the season's backdrop shapes do the moving instead (petals, fireflies). */
enum class Particles { EMBERS, SNOW, NONE }

/**
 * A theme: a palette, plus a touch for the startup scene. Contrast checked for every theme:
 * text on background at least 14:1, secondary text on panels at least 7.5:1, accent on
 * background at least 6:1 (WCAG AA needs 4.5:1).
 */
data class AppTheme(
    val id: String,
    val name: String,
    val palette: Palette,
    val holiday: Boolean = false,
    /** A season theme (spring, summer): its own group in the picker, and on for its whole season. */
    val season: Boolean = false,
    val particles: Particles = Particles.EMBERS,
    /** Faint holiday shapes behind the screens (HolidayBackdrop). */
    val decorations: Decorations = Decorations.NONE,
)

object Themes {
    /** Midnight Pine & Ember, the original (exact values from docs/DESIGN.md, mixed in OKLab). */
    val Midnight = AppTheme(
        id = "midnight",
        name = "Midnight Pine & Ember",
        palette = Palette(
            pine = Color(0xFF091B1B),
            surface = Color(0xFF132E2C),
            ember = Color(0xFFD6905D),
            linen = Color(0xFFEDE6DA),
            mist = Color(0xFFA9C1BB),
            band = Color(0xFF0B1F1F),
            surfaceRaised = Color(0xFF2B413E),
            surfaceFocus = Color(0xFF1E3A37),
            hairline = Color(0xFF283735),
            outline = Color(0xFF4E5855),
            emberLine = Color(0xFF745940),
            emberDeep = Color(0xFF5C4130),
            onEmber = Color(0xFF071717),
        ),
    )

    val Harbor = AppTheme(
        "harbor", "Harbor Night",
        Palette.of(Color(0xFF0B1421), Color(0xFF172536), Color(0xFFE3AE6F), Color(0xFFECE7DF), Color(0xFFA9B6C6)),
    )
    val Plum = AppTheme(
        "plum", "Plum & Rose",
        Palette.of(Color(0xFF16111B), Color(0xFF251C2D), Color(0xFFDE9FB4), Color(0xFFEFE8EB), Color(0xFFBBADBF)),
    )
    val Moss = AppTheme(
        "moss", "Charcoal & Moss",
        Palette.of(Color(0xFF111311), Color(0xFF1E221E), Color(0xFFBCC77E), Color(0xFFE9E7DF), Color(0xFFAFB4A8)),
    )
    val Winter = AppTheme(
        "winter", "Winter Holidays",
        Palette.of(Color(0xFF0A1913), Color(0xFF14291F), Color(0xFFE86F80), Color(0xFFF1EEE6), Color(0xFFB3C8BD)),
        holiday = true,
        particles = Particles.SNOW,
        decorations = Decorations.WINTER,
    )
    val Halloween = AppTheme(
        "halloween", "Halloween",
        Palette.of(Color(0xFF120D16), Color(0xFF211829), Color(0xFFEC8A3C), Color(0xFFEEE4D4), Color(0xFFB6A8C2)),
        holiday = true,
        decorations = Decorations.HALLOWEEN,
    )

    val Mlk = AppTheme(
        "mlk", "Martin Luther King Jr. Day",
        Palette.of(Color(0xFF0E1220), Color(0xFF1A2032), Color(0xFFE6C27A), Color(0xFFEEEAE2), Color(0xFFAEB4C6)),
        holiday = true,
        decorations = Decorations.DAWN,
    )
    val July4 = AppTheme(
        "july4", "Independence Day",
        Palette.of(Color(0xFF0B1222), Color(0xFF17203A), Color(0xFFEC6E73), Color(0xFFF2EFE8), Color(0xFFAFB8CC)),
        holiday = true,
        decorations = Decorations.FIREWORKS,
    )
    val Labor = AppTheme(
        "labor", "Labor Day",
        Palette.of(Color(0xFF0C1A22), Color(0xFF172A35), Color(0xFFF0A35E), Color(0xFFEDE9E1), Color(0xFFA9BEC8)),
        holiday = true,
        decorations = Decorations.SUMMER,
    )
    val Indigenous = AppTheme(
        "indigenous", "Indigenous Peoples' Day",
        Palette.of(Color(0xFF0D1A17), Color(0xFF182A26), Color(0xFF72C6B8), Color(0xFFEEE8DD), Color(0xFFADC0B9)),
        holiday = true,
        decorations = Decorations.LANDSCAPE,
    )
    val Thanksgiving = AppTheme(
        "thanksgiving", "Thanksgiving",
        Palette.of(Color(0xFF1A120C), Color(0xFF2A1E15), Color(0xFFE0A246), Color(0xFFF0E8DA), Color(0xFFC2B29E)),
        holiday = true,
        decorations = Decorations.LEAVES,
    )

    val Spring = AppTheme(
        "spring", "Spring",
        Palette.of(Color(0xFF111A16), Color(0xFF1E2B25), Color(0xFFEBA8BA), Color(0xFFF1ECE4), Color(0xFFB7C6BD)),
        season = true,
        particles = Particles.NONE,
        decorations = Decorations.BLOSSOMS,
    )
    val Summer = AppTheme(
        "summer", "Summer",
        Palette.of(Color(0xFF0E1A17), Color(0xFF1A2B25), Color(0xFFF2C552), Color(0xFFF2EEE2), Color(0xFFB5C4B5)),
        season = true,
        particles = Particles.NONE,
        decorations = Decorations.FIREFLIES,
    )

    /** Everyday themes, seasons, then holidays in calendar order. */
    val all = listOf(Midnight, Harbor, Plum, Moss, Spring, Summer, Mlk, July4, Labor, Indigenous, Halloween, Thanksgiving, Winter)

    fun byId(id: String?): AppTheme = all.firstOrNull { it.id == id } ?: Midnight

    /**
     * The seasonal or holiday theme for [date], if any (US dates). Monday holidays show over
     * their long weekend (Saturday to Monday); Thanksgiving for its whole week (Monday to
     * Sunday). Indigenous Peoples' Day takes precedence over Halloween's October. Outside the
     * holidays: Spring from March 20 to June 20, Summer from June 21 to September 22.
     */
    fun seasonal(date: java.time.LocalDate): AppTheme? {
        fun nthMonday(month: Int, n: Int) =
            date.withDayOfMonth(1).withMonth(month)
                .with(java.time.temporal.TemporalAdjusters.dayOfWeekInMonth(n, java.time.DayOfWeek.MONDAY))
        fun weekendOf(monday: java.time.LocalDate) = !date.isBefore(monday.minusDays(2)) && !date.isAfter(monday)
        val m = date.monthValue
        val d = date.dayOfMonth
        return when {
            m == 1 && weekendOf(nthMonday(1, 3)) -> Mlk
            m == 7 && d in 2..5 -> July4
            m == 9 && weekendOf(nthMonday(9, 1)) -> Labor
            m == 10 && weekendOf(nthMonday(10, 2)) -> Indigenous
            m == 10 -> Halloween
            m == 11 -> {
                val thanksgiving = date.with(java.time.temporal.TemporalAdjusters.dayOfWeekInMonth(4, java.time.DayOfWeek.THURSDAY))
                if (!date.isBefore(thanksgiving.minusDays(3)) && !date.isAfter(thanksgiving.plusDays(3))) Thanksgiving else null
            }
            m == 12 || (m == 1 && d <= 6) -> Winter
            date >= date.withMonth(3).withDayOfMonth(20) && date <= date.withMonth(6).withDayOfMonth(20) -> Spring
            date >= date.withMonth(6).withDayOfMonth(21) && date <= date.withMonth(9).withDayOfMonth(22) -> Summer
            else -> null
        }
    }

    /** The theme on screen. Compose state, so everything recolors the moment it changes. */
    var active: AppTheme by mutableStateOf(Midnight)
}

/**
 * The palette's roles by name, read from the active theme. Reading one in a composable
 * subscribes to theme changes, so screens recolor live. Names are from the original palette.
 */
object AmbiencePalette {
    private val p: Palette get() = Themes.active.palette

    // Base
    val Pine: Color get() = p.pine
    val Surface: Color get() = p.surface
    val Ember: Color get() = p.ember
    val Linen: Color get() = p.linen
    val Mist: Color get() = p.mist

    // Derived
    val Band: Color get() = p.band
    val SurfaceRaised: Color get() = p.surfaceRaised
    val SurfaceFocus: Color get() = p.surfaceFocus
    val Hairline: Color get() = p.hairline
    val Outline: Color get() = p.outline
    val EmberLine: Color get() = p.emberLine
    val EmberDeep: Color get() = p.emberDeep
    val OnEmber: Color get() = p.onEmber

    // Status (the same in every theme; checked against each background and panel)
    val Coral = Color(0xFFE8836F)       // errors
    val CoralDeep = Color(0xFF5A2A24)   // error container
    val CoralPale = Color(0xFFF6D5CC)   // text on error container
    val Sage = Color(0xFF8CC5A0)        // connected / OK

    // Over video: neutral black, not the background (tinted scrims make video look muddy)
    val Scrim = Color.Black
}

/** Non-Material roles the screens need. Use these instead of hard-coded colors. */
object AmbienceTokens {
    /** Card and symbol-button focus ring + glow. Off-white so it shows on fire/sunset thumbnails. */
    val FocusRing: Color get() = AmbiencePalette.Linen
    val FocusGlow: Color get() = AmbiencePalette.Linen.copy(alpha = 0.25f)
    /** Thumbnail placeholder (was 0xFF2A2F36). */
    val Placeholder: Color get() = AmbiencePalette.SurfaceRaised
    /** Floating panels and error dialogs over video (was 0xF01C2127). */
    val PanelOverVideo: Color get() = AmbiencePalette.Surface.copy(alpha = 0.94f)
    /** Busy/status text in the playback overlay (was Amber 0xFFF4B860). */
    val StatusText: Color get() = AmbiencePalette.Ember
    /** Focused-control name in the playback overlay (was Cyan 0xFF7FE3FF). */
    val HintText: Color get() = AmbiencePalette.Linen
    /** Links and codes on the sign-in screen (was Plex gold 0xFFE5A00D). */
    val Highlight: Color get() = AmbiencePalette.Ember
    /** Error text (was 0xFFFF8A80). */
    val ErrorText: Color get() = AmbiencePalette.Coral
    /** Secondary text (replaces Color.White.copy(alpha = 0.65f) and similar). */
    val TextSecondary: Color get() = AmbiencePalette.Mist
}

/** The Material roles for the active theme. */
private fun colorScheme(): ColorScheme = darkColorScheme(
    primary = AmbiencePalette.Ember,
    onPrimary = AmbiencePalette.OnEmber,
    primaryContainer = AmbiencePalette.EmberDeep,
    onPrimaryContainer = AmbiencePalette.Linen,
    inversePrimary = AmbiencePalette.EmberLine,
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
    val theme = Themes.active
    val scheme = remember(theme) { colorScheme() }
    MaterialTheme(colorScheme = scheme, content = content)
}
