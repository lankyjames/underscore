# Ambience Player — project brief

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

- Home: library grid → select a video → full-screen playback immediately.
- During playback, pressing OK/center shows an overlay: ambience volume slider, "next video", "back to library". Overlay hides after a few seconds of inactivity.
- Back from playback returns to the grid.
- D-pad focus must be obvious and never get lost.

## Development environment

- Host OS is Bazzite (Fedora Atomic, immutable). All dev tools live in a **Fedora 44 distrobox named `android`**. Install packages inside the box with `sudo dnf`; never use `rpm-ostree` on the host. See SETUP.md.
- JDK is **OpenJDK 25** (`java-25-openjdk-devel`; Java 21 isn't packaged for Fedora 44). Use Gradle wrapper and Android Gradle Plugin versions that officially support running on JDK 25 — check current compatibility docs.
- Android SDK lives at `~/Android/Sdk` (command-line tools only, no Android Studio). Env vars come from `~/.bashrc.d/android.sh`.
- Build with Gradle from the terminal (`./gradlew assembleDebug`).
- Install over Wi-Fi: Shield has developer options + network debugging enabled; `adb connect <SHIELD_IP>:5555`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- Debug with `adb logcat` filtered to the app's tag.
- Ask me for the Shield's IP address; don't guess it.
- Toolchain pins and their reasons (Gradle 9.7.x / AGP 9.5 / Kotlin 2.4.21, compileSdk 37.2, AGP built-in Kotlin, Media3 `@OptIn`, PCM-only output provider) are in PROGRESS.md → "Decisions so far". Read them before changing build versions.

## Out of scope for now

- A button inside the app that starts a Spotify playlist. This is a possible later phase and needs a feasibility check first (see PROMPTS.md, Phase 5). For now I start music myself in the Spotify TV app or from my phone via Spotify Connect.
- Phone/tablet layouts, Play Store publishing, multiple users.

## Working agreements

- Work in phases (see PROMPTS.md). Finish and verify each phase on the real Shield before starting the next.
- Commit at the end of each phase with a clear message, and update PROGRESS.md (status, decisions made, anything left open).
- When an API detail is uncertain (Plex endpoints, Media3 audio sink configuration), check current documentation rather than guessing, and tell me what you verified.
