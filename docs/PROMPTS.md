# Underscore — Claude Code prompts

> **About this file:** part of the development record for Underscore, which was built phase by phase with [Claude Code](https://claude.com/claude-code). It's written to the project owner ("you" means them). For using the app, see the [README](../README.md).

The app was called Ambience Player until it was renamed Underscore in Phase 4.

Run these in order in Claude Code, from inside the project folder with CLAUDE.md in it. Wait for each phase to work on the Shield before moving on.

---

## Before you start

Follow SETUP.md to create the `android` distrobox, install Claude Code, and enable network debugging on the Shield. Then run the setup prompt below.

---

## Setup — let Claude Code prepare the environment

```
Before Phase 0, set up my dev environment. Context: I'm on Bazzite (Fedora Atomic), and you're running inside a Fedora 44 distrobox called "android". Install things inside this box with sudo dnf, and never with rpm-ostree on the host. Java 21 isn't available in Fedora 44, so use java-25-openjdk-devel.

Do the following, checking whether each item is already done before doing it:
1. Install java-25-openjdk-devel.
2. Install the Android SDK command-line tools into ~/Android/Sdk/cmdline-tools/latest. Get the current Linux download link from developer.android.com rather than guessing it. A partial attempt may already exist; check before downloading.
3. Write ~/.bashrc.d/android.sh so it sets JAVA_HOME only when javac exists (worked out from the javac path), plus ANDROID_HOME=~/Android/Sdk and PATH entries for cmdline-tools/latest/bin and platform-tools. Then source it.
4. Accept the SDK licenses and install platform-tools. Confirm that java -version, sdkmanager --version, and adb version all work.
5. Ask me for my Shield's IP, run adb connect, tell me to accept the debugging prompt on the TV, then confirm the Shield appears in adb devices.
6. Update PROGRESS.md to mark setup done.

Give me a short summary when everything works, then wait for me before starting Phase 0.
```

---

## Phase 0 — Prove the audio mixing works (do this first)

This checks the whole idea on your actual Shield before any Plex work.

```
Read CLAUDE.md. Before building the real app, I want a throwaway proof of concept that tests the riskiest assumption: that a video can play with its sound on while Spotify also plays, on my NVIDIA Shield.

Set up the Gradle project as described in CLAUDE.md (Kotlin, Compose for TV, Media3), but for now the app should just loop one public sample video with audio (pick a reliable public test video URL with a stereo AAC track) full-screen using ExoPlayer with handleAudioFocus = false, PCM-only audio output, no tunneling, no MediaSession, and keep-screen-on.

Then help me connect to the Shield with adb (ask me for its IP), build, and install it. Give me a short test script: which order to start things in, what I should hear, and what to check in logcat if it fails.
```

**Test it:** (a) start Spotify music, then open the app; (b) open the app, then start Spotify from your phone via Spotify Connect. You should hear both both times. If Spotify pauses the video or vice versa, tell Claude Code exactly what happened and in which order. Fix this before moving on.

---

## Phase 1 — Plex sign-in

```
Phase 0 works. Now implement Plex sign-in per CLAUDE.md: the plex.tv PIN flow with a TV-friendly screen showing the code and "go to plex.tv/link", polling until linked, then storing the token securely. Then list my servers and let me pick one, preferring a local connection. Verify the current plex.tv API details before coding. Build, install to the Shield, and tell me what to test.
```

---

## Phase 2 — Library browsing

```
Sign-in works. Add library selection (show my video libraries, remember the choice) and a Compose for TV grid of that library's items with thumbnails from Plex's photo transcoder. D-pad navigation must be smooth with clear focus states. Selecting an item should, for now, just log its metadata key and media/part info (codecs, audio channels). Build, install, and give me a test checklist.
```

---

## Phase 3 — Playback with mixable audio

```
Browsing works. Now wire selection to full-screen playback using the Phase 0 player setup: no audio focus, PCM-only output, no tunneling, no MediaSession, REPEAT_MODE_ONE, keep-screen-on.

Choose the stream like this: if the file's audio is something the Shield can decode to PCM (check with the device's codec list), direct-play the Plex part URL. Otherwise, use Plex's universal transcoder to direct-stream the video and transcode only the audio to stereo AAC. Verify the transcoder parameters against current docs/community references and explain what you chose.

Test with at least one video that has stereo AAC audio and, if I have one, one with surround/AC3 audio. Build, install, and tell me exactly what to test, including running Spotify at the same time.
```

---

## Phase 4 — Playback overlay and polish

```
Playback works with Spotify mixing. Add the playback overlay from CLAUDE.md: OK/center shows an ambience volume slider (player.volume, persisted), "next video", and "back to library"; the overlay auto-hides. Back returns to the grid. Add a TV banner and launcher icon, an app name of "Ambience Player", sensible error screens (server offline, token expired → re-link), and remember the last-played video. Then do a pass for D-pad focus bugs. Build, install, give me a final test checklist, and update the README with build/install instructions.
```

---

## Phase 5 — Theme and app branding (done)

```
Read DESIGN.md and apply AmbienceTheme.kt using its "Applying it" table, and check every existing screen on the Shield. Then design the TV home-screen banner (320x180 px at xhdpi, set with android:banner, the app name on it) and an adaptive launcher icon (foreground, background, and monochrome layers), using the same palette and the DESIGN.md typeface for the wordmark, with a simple motif that reads at couch distance. Use vector drawables where possible and check the current Android TV docs for the banner requirements. Install, and tell me where to look on the Shield.
```

---

## Phase 6 — Local play history

The data the dashboard's Recent row, stats, and suggestions are built on. Nothing visible yet.

```
Read CLAUDE.md (Dashboard). Add on-device play history: one record per playback session (Plex ratingKey, server and library, title, thumb path, start time, seconds actually played, ambience volume, and whether Spotify was playing). Count only time the video was really playing (not paused or buffering), and save progress periodically so a long session survives the app being killed. Pick the storage (Room, or something lighter if that's enough), check that it works with our Gradle/AGP/Kotlin pins (PROGRESS.md), and keep it local: no backups, no uploads. Add queries for: recent distinct scenes, ambience hours this week, most-used scene, and usage by time of day. Log a summary at startup so I can check it on the Shield, and show me after a few test plays.
```

---

## Phase 7 — Dashboard layout and navigation

```
Read CLAUDE.md (Dashboard) and DESIGN.md. Make the dashboard the screen the app opens to every time: the header (clock, date, weather from Open-Meteo with no API key, sleep timer button as a placeholder), a Now Playing hero (current or last scene with Resume; Spotify comes in the next phase), a Recent ambience row from play history, a Libraries entry that opens the existing grid, and a Settings screen (server, sign out, weather location via Open-Meteo's geocoding search, Spotify access status). Don't use IP geolocation. When a scene is playing it should keep playing full-screen behind a dimmed dashboard, so plan how the player outlives PlayerActivity (one shared player, still with no audio focus, PCM only, and no MediaSession) and explain the approach before building it. Back from playback returns to wherever playback started. D-pad focus must start on Resume and never get lost. Build, install, and give me a checklist.
```

---

## Phase 8 — Spotify "Level 1": Now Playing card and overlay

```
The spike showed we can read and control Spotify's media session (PROGRESS.md). Build it out: the Now Playing hero shows Spotify's album art, title, and artist with play/pause/skip buttons next to the scene; the playback overlay gets the bottom-left Spotify caption from the backlog, switchable in Settings. Handle the states: access not granted (show the adb command in Settings), Spotify not running, paused, and track changes. Remember that this only controls Spotify's session: we still create no MediaSession of our own, and the remote's play/pause must keep going to Spotify. Build, install, and give me a checklist that includes running Spotify from my phone.
```

---

## Phase 9 — Scenes

```
Add Scenes: a saved preset of a video plus its ambience volume (and later a Spotify playlist, after Level 2). Save one from the playback overlay ("Save as scene") or from a long press in the grid; rename and delete from the dashboard. The Scenes row on the dashboard starts a scene in one press. Store scenes locally next to play history. Build, install, checklist.
```

---

## Phase 10 — Stats strip

```
Add the dashboard's stats strip from play history: ambience hours this week, most-used scene, a time-of-day suggestion (e.g. "Evening: Crackling Fireplace", from what I actually play at this hour, with a sensible default before there's history), and whether the Plex server is reachable right now (a light periodic check, not a constant poll). Keep it one quiet row; it's not a dashboard of numbers. Build, install, checklist.
```

---

## Phase 11 — Idle mode

```
Add idle mode: after a few minutes without input on the dashboard, fade it away to the playing scene with a small now-playing caption (scene and Spotify track), and bring it back on any key. If nothing is playing, dim the dashboard instead. Make the delay a setting. Keep the screen on only while a scene is playing, so the Shield can still sleep otherwise. Build, install, checklist.
```

---

## Phase 12 — Sleep timer

```
Add the sleep timer from CLAUDE.md: 15/30/60/90 minutes or end of the current Spotify track, from the dashboard header and the playback overlay, with the time left visible. When it ends, fade our ambience volume to silence over about a minute, then pause Spotify through the Level 1 media controller, then stop the video and let the Shield sleep normally. Cancelling restores the volume. Build, install, and give me a checklist (including a short test timer in debug builds).
```

---

## Later phase — Spotify "Level 2": recently played, playlists, start a playlist (Web API)

**Outcome (2026-11-28): shelved in favour of "Level 1.5"** (see PROGRESS.md). The rules check found the endpoints available, but TV sign-in needs an HTTPS relay and the Developer Policy's no-sync-with-video rule (III.6) is a poor fit for video + playlist scenes. Level 1.5 starts playlists through Spotify's media session ("play from URI") with no Web API.

This replaces the old Phase 5. Level 1 (reading and controlling what's already playing through Spotify's media session) is part of the dashboard phases. Level 2 needs the Spotify Web API and an app registered with Spotify, so it starts with a rules check.

Spotify's **Development Mode rules as of February 2026** apply: the account must have **Premium**, an app gets **one Client ID**, and Development Mode allows **at most five users**. That's fine for one household, but the endpoints themselves may be restricted too.

```
Read CLAUDE.md (Dashboard → Spotify integration levels) and DESIGN.md. Before writing any code, check the current Spotify developer documentation and terms, and report back:
1. Whether these Web API endpoints are still available to Development Mode apps under the February 2026 rules (Premium required, one Client ID, max five users): recently played (GET /me/player/recently-played), the user's playlists (GET /me/playlists), and start/resume playback on a device (PUT /me/player/play with device_id), plus listing devices (GET /me/player/devices) so the Shield can be targeted as a Spotify Connect device.
2. The OAuth flow for a TV app without a browser: Authorization Code with PKCE, started from a QR code or short URL that I open on my phone, with a redirect the TV can receive or poll for. Which redirect options Spotify currently allows for Development Mode apps, the scopes needed, and how to store and refresh tokens securely (same rules as the Plex token: encrypted, never logged, never committed).
3. Anything else that blocks this, e.g. quota limits or terms about TV or companion apps.
Give me a recommendation and wait for my go-ahead before implementing. If I approve: fill the dashboard's Spotify row with recently played and playlists, let a Scene include a playlist, and start playback on the Shield, without ever taking audio focus in this app.
```

---

## Backlog (ideas, not yet phases)

- **Seasonal themes for spring and summer** (built 2026-11-28): two more themes in the picker, with their own faint background shapes (e.g. spring: blossoms or rain; summer: fireflies or a warm sun), optionally switched on for the whole season by the automatic holiday setting, with the holiday themes taking priority on their dates.
- **Calmer playback controls** (built 2026-11-28): in the OK overlay, make the video controls (back 30 s, play/pause, forward 30 s, next) larger and more prominent, and set them apart from the smaller utility buttons (info, sleep timer, save scene, caption, dashboard). It looks too cluttered now.
- **Theme picker** (built 2026-11-28): choose between colour palettes (Midnight Pine & Ember plus others), and seasonal/holiday themes (e.g. a winter or Halloween look), in Settings.
- **A prettier startup screen** (built 2026-11-28): instead of the plain loading screen, something chill and cozy (a gentle animation or scene) while the app signs in and connects. Keep the status messages, but smaller, at the bottom, and snarky.
- **Info button in the playback overlay** (built 2026-11-28): when a video is playing and OK opens the overlay, an Info icon you can press that shows the controls and features (what each button and remote key does: volume, video controls, Save as scene, sleep timer, Spotify caption, play/pause going to Spotify, idle mode).

---

## If things go sideways

- **Spotify pauses when the video starts (or the reverse):** paste this to Claude Code: "Spotify and the ambience video aren't mixing. Here's the order I started them in and what happened: … Pull logcat for AudioFocus and AudioTrack events and figure out which app is reacting to focus."
- **No video sound through my receiver/soundbar:** "Ambience audio is silent on my receiver. Check whether the audio sink is trying to pass through a bitstream and confirm we're outputting PCM."
- **Can't connect to the Shield:** make sure the computer and Shield are on the same network, network debugging is still on, and accept the "Allow debugging?" prompt on the TV the first time.
