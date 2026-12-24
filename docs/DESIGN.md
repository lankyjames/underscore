# Underscore — design

Visual direction for the app, written 2026-11-27. **Themes (2026-11-28):** Midnight Pine & Ember below is the default; Settings → Theme also offers Harbor Night, Plum & Rose, Charcoal & Moss, the season themes Spring (blossoms and petals) and Summer (fireflies over grass), and sixteen holiday themes, optionally switched on around each holiday. Each holiday scene shows **what the day is about**, behind the screens and never over video: New Year's Eve (a city clock showing the real time), New Year's Day (sunrise, hot-air balloons, confetti), Martin Luther King Jr. Day (people marching toward the dawn), Valentine's Day (two birds choosing each other, after Chaucer), Ancient Ireland for St. Patrick's Day (standing stones, Newgrange's triple spiral, clover), Ostara for Easter (the equinox, eggs, a hare), Earth Day (the planet), Memorial Day (headstones, flags, poppies), Juneteenth (the holiday flag's star, burst, and horizon, a broken chain, the date), Independence Day (thirteen stars, 1776), Labor Day (workers, gears, the eight-hour slogan), Indigenous Peoples' Day (nations' own names, generations hand in hand), Samhain for Halloween (a bonfire, the living, and the ancestors), Veterans Day (thanks, six stars for the six branches), Thanksgiving (one shared table), and Yule for the winter holidays (the log, evergreens, the returning sun). Rules: real history and people's own symbols and names, checked first; no stereotypes, no costume shorthand for a people; no religious symbols. Each theme fills the same roles with its own five base colors (the rest mixed by the same recipe), and a unit test checks every theme's contrast (text on background at least 14:1, secondary text on panels at least 7.5:1, accent on background at least 6:1). The banner and launcher icon stay Midnight Pine. The default palette is **Midnight Pine & Ember**: deep pine greens, warm linen text, and one ember accent, calm next to fire and nature footage. The code is in `app/src/main/java/com/lankyjames/underscore/ui/AmbienceTheme.kt`.

**Status:** applied to all existing screens on 2026-11-27 (see "Applying it" below). The launcher icon and banner move to the palette in the branding step.

## Palette

Dark only. Five base colors; every other shade is mixed from them.

| Token | Hex | Role |
|---|---|---|
| Pine | `#091B1B` | Background |
| Surface | `#132E2C` | Panels, dialogs, settings rows |
| Ember | `#D6905D` | Accent: links, selected states, status text |
| Linen | `#EDE6DA` | Primary text; **focus ring** |
| Mist | `#A9C1BB` | Secondary text, metadata |
| Band | `#0B1F1F` | Alternate row band (optional) |
| SurfaceRaised | `#2B413E` | Thumbnail placeholders, raised panels |
| SurfaceFocus | `#1E3A37` | Focused list or settings row |
| Hairline | `#283735` | Dividers |
| Outline | `#4E5855` | Outlines, unfocused borders |
| EmberLine | `#745940` | Accent borders |
| EmberDeep | `#5C4130` | Ember container: selected chips, the "Last played" tag |
| OnEmber | `#071717` | Text on ember |
| Coral | `#E8836F` | Errors |
| CoralDeep / CoralPale | `#5A2A24` / `#F6D5CC` | Error container and the text on it |
| Sage | `#8CC5A0` | Connected / OK |
| Scrim | black | Gradients and scrims over video |

**Contrast** (WCAG ratio; 4.5 is the normal-text minimum, 3 for large text):

| Foreground | on Pine | on Surface | on SurfaceRaised |
|---|---|---|---|
| Linen | 14.3 | 11.6 | 8.8 |
| Mist | 9.3 | 7.6 | 5.7 |
| Ember | 6.8 | 5.5 | 4.2 (large text only) |
| Coral | 6.7 | 5.4 | 4.1 (large text only) |
| Sage | 9.0 | 7.3 | 5.5 |

Text on its container: OnEmber on Ember 7.0; Linen on EmberDeep 7.5; CoralPale on CoralDeep 8.5; Linen on SurfaceFocus 9.9.

## Rules

1. **Card focus rings are Linen, never Ember.** The thumbnails are fireplaces, sunsets, and candlelight, so an ember ring vanishes on exactly the videos used most. Keep the current 3 dp ring, 1.08× scale and 25% glow; only the color changes from white to Linen. Ember is for buttons, selected states, and status text.
2. **Over video, use a black scrim, not pine.** A pine-tinted gradient makes video look muddy. Panels floating over video use `AmbienceTokens.PanelOverVideo` (Surface at 94%).
3. **One accent.** Ember replaces Plex gold and amber. Don't add a second accent hue for decoration; Sage and Coral are for status only.
4. **No large gradients on backgrounds.** Subtle gradients across very dark colors band on many TVs.
5. **TV safe area:** 48 dp side margins (as now), about 27 dp top and bottom.
6. **D-pad focus must always be visible:** the focused item gets the Linen ring (cards), the Linen fill (tv-material buttons do this by default with this scheme: focused container = `onSurface`), or SurfaceFocus plus a Linen label (list rows).

## Type (optional, later)

Suggested pairing: **Source Serif 4** for headings and **IBM Plex Sans** for body text, with **IBM Plex Mono** for figures and the sign-in code. All three are OFL-licensed, so they can be bundled as `.ttf` files in `res/font/`. Use the serif only at `headlineSmall` and up; at TV distance, body text stays sans. Until fonts are added, the default typography is fine.

## Applying it

These are the hard-coded colors that the tokens replace. All edits are mechanical.

| File | Now | Replace with |
|---|---|---|
| `MainActivity.kt`, `PlayerActivity.kt` | `MaterialTheme(colorScheme = darkColorScheme())` | `AmbienceTheme { … }` |
| `LibraryScreen.kt` | card placeholder `Color(0xFF2A2F36)` | `AmbienceTokens.Placeholder` |
| `LibraryScreen.kt` | focus border and glow `Color.White` | `AmbienceTokens.FocusRing` / `FocusGlow` |
| `LibraryScreen.kt` | `Color.White.copy(alpha = 0.65f / 0.7f)` text | `onSurface` / `AmbienceTokens.TextSecondary` |
| `LibraryScreen.kt` | "Last played" tag on black 70% | `EmberDeep` background, Linen text |
| `Screens.kt` | `PlexAccent` `#E5A00D` | `AmbienceTokens.Highlight` |
| `Screens.kt` | `ErrorText` `#FF8A80` | `AmbienceTokens.ErrorText` |
| `Screens.kt` | QR panel `Color(0xFF1C2127)` | `AmbiencePalette.Surface` |
| `PlayerOverlay.kt` | `Amber` `#F4B860` | `AmbienceTokens.StatusText` |
| `PlayerOverlay.kt` | control focus disc (white 92%, `Ink` glyph) and hint text | `AmbienceTokens.FocusRing` (Linen) with a Pine glyph / `HintText` |
| `PlayerOverlay.kt` | error panel `Color(0xF01C2127)` | `AmbienceTokens.PanelOverVideo` |
| `PlayerOverlay.kt` | black gradient scrim | keep |
| `res/values/colors.xml` | `ic_launcher_background` `#12293A` | done: replaced by the vector layers in "Branding" below |

After applying: check every screen on the Shield, especially focus on fire and sunset thumbnails, the sign-in code and QR panel, and the overlay over a bright scene.

## Branding

- **Motif:** an ember sun setting over a Linen wave. The wave is the "underscore" under the scene, and also water; the sun is the warmth of fire or a sunset. It's offset to the right and sits just above the crest, so it reads as a sun over water rather than a head and shoulders.
- **Wordmark:** "Underscore" in **Source Serif 4** (the heading face from "Type"), stored as vector outlines so no font ships in the app.
- **TV banner** (`drawable/tv_banner.xml`): a vector at 160×90 dp, which is 320×180 px at xhdpi as the Android TV docs require ("Text must be included in the image"). It's flat Pine, with the motif on the left and the wordmark on the right, 16-unit side margins, and no border (the docs warn borders get cropped). Checked on the Shield: the TV launcher accepts a vector banner. It caches banners, so after changing one, force-stop `com.google.android.tvlauncher` to refresh it.
- **Launcher icon** (`mipmap-anydpi/ic_launcher.xml`): adaptive, with a flat Pine background vector, the motif as the foreground inside the 66 dp safe zone, and a white monochrome layer. Android TV doesn't use themed icons, so the monochrome layer only matters on other devices.
- **Sources:** `tools/branding/` holds the shape helpers, the wordmark path, and an SVG preview.

## Home screen (backlog item)

A start screen of horizontal rows, not a page of stat tiles; the app has almost no numbers to show. In priority order:

1. **Resume (hero).** The last-played video large, its thumbnail softly blurred behind the row, focused on launch so one OK press resumes it.
2. **Favorites.** Scenes pinned from the grid or the overlay, stored in DataStore (Plex's Other Videos libraries have no favorites).
3. **Spotify card.** "Now playing: song · artist" with album art. It needs the same notification-listener access as the backlogged now-playing overlay (see PROGRESS.md → Open questions), so build the two together. Hide the card when access isn't granted or nothing is playing.
4. **Libraries.** Opens the existing grid.
5. **Settings.** Spotify overlay on/off, default ambience volume, overlay timeout, sleep timer default, "Resume last video on launch", plus **Server** and **Sign out** (moved out of the grid's top bar, which then keeps only Libraries).

Ideas that suit ambience use: a **sleep timer** (stop after 30, 60, or 90 minutes; reachable from the overlay too) and **resume on launch** for skipping the home screen.
