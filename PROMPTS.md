# Ambience Player — Claude Code prompts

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
4. Accept the SDK licenses and install platform-tools. Confirm that java -version, sdkmanager --version and adb version all work.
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

## Phase 5 (optional) — Start a Spotify playlist from the app

Only if you still want this once everything else works. This step checks whether it's possible before anything gets built.

```
Before writing any code: research whether this app can start a specific Spotify playlist on the Shield without leaving the app. Evaluate (1) the Spotify Android App Remote SDK — does it work with the Spotify Android TV app (package com.spotify.tv.android) or only the phone app; (2) the Spotify Web API "start playback" endpoint targeting the Shield as a Connect device, including how a TV app can do OAuth (e.g. a QR code that opens the login on my phone), Premium requirements, and the current developer-app restrictions; (3) a simple deep link that opens the playlist in the Spotify TV app. Check current Spotify developer documentation and terms. Report back with what works, what doesn't, and a recommendation. Don't implement until I pick an option.
```

---

## If things go sideways

- **Spotify pauses when the video starts (or the reverse):** paste this to Claude Code: "Spotify and the ambience video aren't mixing. Here's the order I started them in and what happened: … Pull logcat for AudioFocus and AudioTrack events and figure out which app is reacting to focus."
- **No video sound through my receiver/soundbar:** "Ambience audio is silent on my receiver. Check whether the audio sink is trying to pass through a bitstream and confirm we're outputting PCM."
- **Can't connect to the Shield:** make sure the computer and Shield are on the same network, network debugging is still on, and accept the "Allow debugging?" prompt on the TV the first time.
