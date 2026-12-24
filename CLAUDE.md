# Underscore — project brief

An Android TV app for an NVIDIA Shield that plays ambience videos (rain, fireplace, nature scenes) from my Plex server **with their sound on**, while Spotify plays music over the top. Both audio streams must be audible at the same time.

## Why this app exists

The Plex Android TV app takes Android audio focus when it plays video and pauses when it loses focus. Spotify does the same. So the two can't play together. Android mixes simultaneous audio streams on its own; the only blocker is audio focus. This app plays video **without ever requesting audio focus and without reacting to focus changes**, so Spotify and the ambience video play side by side.

## Core requirements (non-negotiable)

1. **No audio focus.** Use Media3 ExoPlayer with `setAudioAttributes(attributes, /* handleAudioFocus = */ false)`. Never call `AudioManager.requestAudioFocus`. Playback must not pause, duck, or stop when Spotify starts, regardless of which app starts first.
2. **Video audio stays on**, with an in-app ambience volume control (`player.volume`, 0.0–1.0) that is separate from system volume. Persist the last-used level.
3. **Mixable audio.** Audio must be decoded to PCM on the device; never pass through bitstream (AC3/E-AC3/DTS/TrueHD) to a receiver, because passthrough can't be mixed with Spotify. Disable tunneled playback. Configure the audio sink for PCM-only output (check the current Media3 API for the right way to do this). If the source audio can't be decoded on the device, ask the Plex server to transcode the audio only to stereo AAC (video direct-stream).
4. **No MediaSession.** Don't create one, so the remote's play/pause keys keep controlling Spotify rather than this app.
5. **Seamless looping** (`REPEAT_MODE_ONE`) and the screen kept on during playback (`FLAG_KEEP_SCREEN_ON`) so the Shield doesn't sleep or start the screensaver.

## Plex integration

- Sign in with the plex.tv PIN flow (show a code; user enters it at plex.tv/link). Use the plex.tv v2 PIN and resources endpoints; send the required `X-Plex-*` headers (stable client identifier, product name, version, platform). Verify current endpoint details against Plex's developer documentation before implementing.
- After sign-in: choose a server (prefer a local connection, fall back to remote), then choose a library. Remember both.
- Show the library's videos as a grid with thumbnails (Plex photo transcoder for sized thumbs).
- Store the auth token in EncryptedSharedPreferences or DataStore with encryption. Never log it, never commit it.

## Tech stack

- Kotlin, Jetpack Compose for TV (`androidx.tv:tv-material`), Media3 ExoPlayer.
- Single-module Gradle project, Kotlin DSL, version catalog.
- OkHttp/Retrofit or Ktor for Plex API calls; kotlinx.serialization (request JSON with `Accept: application/json`).
- minSdk 28 (Shield runs Android 11); target the current stable SDK.
- Leanback launcher intent + TV banner so the app shows on the Shield home screen.

## UX

- Home: the **Dashboard** (below) opens every time the app starts. Its Libraries entry opens the library grid; selecting a video starts full-screen playback immediately.
- During playback, pressing OK/center shows an overlay: ambience volume slider, "next video", "back to library". Overlay hides after a few seconds of inactivity.
- Back from playback returns to where playback was started (dashboard or grid).
- D-pad focus must be obvious and never get lost.
- Visual style follows docs/DESIGN.md and `AmbienceTheme.kt` (Midnight Pine & Ember). No hard-coded colors in screens.

## Dashboard

The screen the app opens to every time. Horizontal rows on the Pine background, TV-style, D-pad first. When an ambience video is playing, it keeps playing full-screen behind a dimmed dashboard, so the dashboard is a layer over the scene, not a separate place.

- **Header:** clock and date; current weather from **Open-Meteo** (no API key; location chosen once in Settings via Open-Meteo's geocoding search, never from IP lookups); a **sleep timer** button.
- **Now Playing hero card:** the Spotify track (album art, title, artist, play/pause/skip, from Spotify "Level 1" below) next to the current or last ambience video (thumbnail, title, Resume). Focused on launch, so one OK press resumes the scene.
- **Scenes row:** saved presets of a video plus its ambience volume, and the Spotify playlist that was playing when saved (Level 1.5).
- **Recent ambience row:** from local play history (on-device only, never uploaded).
- **Spotify row:** "Recently on Spotify": playlists and albums seen playing on the Shield (Level 1.5), OK plays one.
- **Stats strip:** ambience hours this week, most-used scene, a time-of-day suggestion (e.g. evening → fireplace, based on history), and whether the Plex server is reachable.
- **Idle mode:** after 5 seconds without input while a scene plays (Settings can turn this off; then after a few minutes), the dashboard fades away to the playing video with a small now-playing caption (scene and Spotify track). Any key brings the dashboard back. If nothing is playing, the dashboard dims instead.
- **Sleep timer:** 15/30/60/90 minutes or "end of track". When it ends, it fades our ambience volume to silence over about a minute, then pauses Spotify (through Level 1's media controller) and stops the video. Reachable from the header and the playback overlay.

### Spotify integration levels

- **Level 1 (on-device, no Spotify account linking):** a `NotificationListenerService` plus `MediaSessionManager.getActiveSessions()` reads the Spotify TV app's media session (track, artist, album art, playback state) and sends play/pause/skip through its `MediaController`. This only *reads and controls Spotify's* session; this app still never creates its own MediaSession and never takes audio focus (requirements 1 and 4). Needs notification-listener access granted once.
- **Level 1.5 (on-device, no Web API, built):** Spotify's media session also reports the playing context (`com.spotify.music.extra.CONTEXT_URI`, e.g. `spotify:playlist:…`) and supports "play from URI". Scenes store the context playing when saved and start it with `playFromUri`; the Spotify row lists contexts seen playing, named via Spotify's public oEmbed endpoint (no account). Needs the Spotify TV app running on the Shield.
- **Level 2 (Spotify Web API): shelved.** Checked 2026-11-28: the endpoints still work in Development Mode, but sign-in needs an HTTPS hop (Spotify allows only HTTPS or loopback redirects, and no device flow for third parties), and Spotify's Developer Policy (III.6) forbids synchronizing sound recordings with video, which a video + playlist scene resembles. Revisit only for browsing all playlists from the TV. See docs/PROGRESS.md.

## Development environment

- Host OS is Bazzite (Fedora Atomic, immutable). All dev tools live in a **Fedora 44 distrobox named `android`**. Install packages inside the box with `sudo dnf`; never use `rpm-ostree` on the host. See docs/SETUP.md.
- JDK is **OpenJDK 25** (`java-25-openjdk-devel`; Java 21 isn't packaged for Fedora 44). Use Gradle wrapper and Android Gradle Plugin versions that officially support running on JDK 25 — check current compatibility docs.
- Android SDK lives at `~/Android/Sdk` (command-line tools only, no Android Studio). Env vars come from `~/.bashrc.d/android.sh`.
- Build with Gradle from the terminal (`./gradlew assembleDebug`).
- Install over Wi-Fi: Shield has developer options + network debugging enabled; `adb connect <SHIELD_IP>:5555`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- Debug with `adb logcat` filtered to the app's tag.
- Ask me for the Shield's IP address; don't guess it.
- Toolchain pins and their reasons (Gradle 9.7.x / AGP 9.5 / Kotlin 2.4.21, compileSdk 37.2, AGP built-in Kotlin, Media3 `@OptIn`, PCM-only output provider) are in docs/PROGRESS.md → "Decisions so far". Read them before changing build versions.

## Out of scope for now

- Spotify's Web API (Level 2): shelved for the reasons above. Playlists start through Spotify's own media session (Level 1.5) instead.
- Phone/tablet layouts, Play Store publishing, multiple users.

## Working agreements

- Work in phases (see docs/PROMPTS.md). Finish and verify each phase on the real Shield before starting the next.
- Commit at the end of each phase with a clear message, and update docs/PROGRESS.md (status, decisions made, anything left open).
- When an API detail is uncertain (Plex endpoints, Media3 audio sink configuration), check current documentation rather than guessing, and tell me what you verified.
