# Progress log

Running record of where the project stands. Update at the end of every phase.

## Status

| Phase | Description | Status |
|---|---|---|
| Plan | Project brief (CLAUDE.md), phased prompts (PROMPTS.md) | Done |
| Setup | Distrobox, Java, Android SDK, adb, Shield connection | Done |
| 0 | Proof of concept: video audio + Spotify mixing on the Shield | Done |
| 1 | Plex sign-in (plex.tv/link PIN flow), server selection | Not started |
| 2 | Library selection and thumbnail grid | Not started |
| 3 | Playback with mixable audio (direct play / audio-only transcode) | Not started |
| 4 | Playback overlay, volume, polish, README | Not started |
| 5 | (Optional) Start a Spotify playlist from the app — feasibility first | Not started |

## Decisions so far

- **No Plex plugin.** Plex's plugin framework has been deprecated since 2018, and plugins ran server-side anyway, so they couldn't mix audio on the TV.
- **Own player instead of the Plex app.** The Plex Android TV app takes audio focus and pauses when it loses it, so it can't play alongside Spotify. Our player uses ExoPlayer with `handleAudioFocus = false` and never reacts to focus changes.
- **Audio decoded to PCM on the Shield, no passthrough.** Bitstream passthrough to a receiver can't be mixed with Spotify. Undecodable audio gets transcoded to stereo AAC by the Plex server.
- **No MediaSession**, so the remote's play/pause keys keep controlling Spotify.
- **Spotify stays in the Spotify app** (started on the TV or from a phone via Spotify Connect). An in-app "start playlist" button is optional and gated on a feasibility check.
- **Dev environment:** Bazzite host → Fedora 44 distrobox `android` → JDK 25 + Android SDK command-line tools, no Android Studio. Claude Code runs inside the box.
- **Toolchain: Gradle 9.7.1, AGP 9.5.3, Kotlin 2.4.21** on JDK 25. AGP 9.5 needs Gradle ≥ 9.6; Kotlin 2.4.20–2.4.21 is fully supported only up to Gradle 9.7.0, so Gradle stays on 9.7.x until Kotlin catches up. Gradle runs on Java 25 from 9.1. AGP's docs list only a minimum JDK (17), not a maximum; AGP 9.5 fixed a JDK 25 build warning. Re-check these tables before bumping any of the three.
- **AGP 9 built-in Kotlin:** don't apply `org.jetbrains.kotlin.android`; the `org.jetbrains.kotlin.plugin.compose` version sets the Kotlin version.
- **compileSdk 37.2** (`release(37) { minorApiLevel = 2 }`), because Compose 1.13 (BOM 2026.11.01) requires 37.1+.
- **PCM-only output in Media3 1.11:** `DefaultAudioSink.Builder.setAudioCapabilities` is ignored when a Context is given, so `PcmOnlyAudioOutputProvider` wraps `AudioTrackAudioOutputProvider` and reports every non-PCM format as unsupported, with offload and tunneling stripped. Verified on the Shield: `PCM_16BIT`, 48 kHz stereo, `offload=false tunneling=false`, and the app never appears in the audio-focus stack.
- **Media3 `@UnstableApi`** is an AndroidX lint opt-in: use `@androidx.annotation.OptIn(UnstableApi::class)`, not a Kotlin `-opt-in` compiler flag.
- **Ambience volume = D-pad up/down** during playback (5% steps, squared curve so steps sound even, on-screen level, persisted). The remote's volume keys go to the TV over HDMI-CEC and change both sounds, so they can't be used for this. Phase 4 moves this into the OK/center overlay.
- **Test video for the PoC:** ExoPlayer's `BigBuckBunny_320x180.mp4` (AAC-LC stereo 48 kHz). The older `gtv-videos-bucket` samples now return 403.

## Open questions

- Do the ambience videos live in their own Plex library?
- Seamless looping hasn't been tested on a real 12+ hour ambience video yet (planned for Phase 3).
- `applicationId` is still the placeholder `com.example.ambience`; pick the real one before Phase 4. minSdk is still 26 in code; CLAUDE.md says 28, so this changes in Phase 1.

## Log

- **2026-11-27** — Planned the app, wrote CLAUDE.md and PROMPTS.md. Worked out Bazzite setup: host `dnf` blocked → distrobox; Java 21 not in Fedora 44 → JDK 25. Created repo.
- **2026-11-27** — Setup done: JDK 25, SDK command-line tools 22.0 (matches the current developer.android.com download), platform-tools 37.0.3, `~/.bashrc.d/android.sh`. Shield (SHIELD Android TV, Android 11 / API 30) paired over network adb.
- **2026-11-27** — Phase 0 done. PoC loops a sample video with `handleAudioFocus = false`, PCM-only output, no tunneling, no MediaSession, keep-screen-on. Confirmed by ear on the Shield: Spotify and the video play together, and D-pad volume changes only the video. Pushed to the private GitHub repo `lankyjames/AmbienceApp` (commit `57995aa`).
