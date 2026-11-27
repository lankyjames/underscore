# Progress log

Running record of where the project stands. Update at the end of every phase.

## Status

| Phase | Description | Status |
|---|---|---|
| Plan | Project brief (CLAUDE.md), phased prompts (PROMPTS.md) | Done |
| Setup | Distrobox, Java, Android SDK, adb, Shield connection | Done |
| 0 | Proof of concept: video audio + Spotify mixing on the Shield | Done |
| 1 | Plex sign-in (plex.tv/link PIN flow), server selection | Done |
| 2 | Library selection and thumbnail grid | Done |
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
- **Plex sign-in uses JWT auth, not the legacy token.** Plex's docs (developer.plex.tv/pms, spec v1.2.3, "Authenticating with Plex") mark JWT "Recommended" for new apps and the classic token "Legacy". Flow: `POST clients.plex.tv/api/v2/pins` with the device's public JWK and `strong=false` → 4-character code for plex.tv/link (15 min) → poll `GET /api/v2/pins/{id}?deviceJWT=<signed>` once a second → `authToken` is a 7-day JWT. Refresh: `GET /api/v2/auth/nonce` → device-signed JWT → `POST /api/v2/auth/token`; works even after expiry. Refreshed when < 2 days remain or on HTTP 498; 401 → sign in again.
- **Device key is RSA-2048 (RS256) in the Android Keystore**, not Ed25519: Android 11 has no platform Ed25519, and the docs allow RS256. Confirmed on the Shield: linking returned a 7-day JWT. (plex.tv doesn't check the device signature until a PIN is linked, so only a real link proves it.)
- **PIN polling every 3 s, not the 1 s Plex's docs suggest.** 1 s polling hit plex.tv's rate limit (HTTP 429; `x-ratelimit-limit: 500`, window length undocumented) within minutes, so the app missed the first link. Polling now slows to 10 s / 30 s as `x-ratelimit-remaining` drops, honours `Retry-After`, backs off exponentially on 429, and logs it. A linked PIN expires within minutes, so a missed link means entering a new code.
- **Token storage:** AES-256-GCM under a non-exportable Keystore key, ciphertext in DataStore (EncryptedSharedPreferences is deprecated). Backups and device transfer are disabled. Tokens are never logged (only type and expiry).
- **Server choice:** only the server's `clientIdentifier` is saved. Each launch re-fetches `clients.plex.tv/api/v2/resources` (addresses and server tokens can change) and probes all connections in parallel, taking the best that answers `GET /` with the right `machineIdentifier`: local HTTPS (plex.direct) → local plain HTTP by IP (for routers that block plex.direct DNS) → remote HTTPS → relay. Plain HTTP is never used for non-local connections or when the server requires secure connections.
- **PIN QR code:** the PIN's `qr` URL is a PNG (white on transparent) encoding `https://www.plex.tv/link/?pin=<code>`; shown beside the code.
- **minSdk 28** (was 26 in the PoC), per CLAUDE.md. The Phase 0 player is now `PlayerActivity`, opened from the home screen's "Play test video".
- **Library grid is the home screen** (per CLAUDE.md UX). Video libraries = `type` movie or show from `GET /library/sections/all`; show libraries list all episodes flat (`/library/sections/{key}/all?type=4`), movie libraries `?type=1&sort=titleSort`. Paged 100 at a time with `X-Plex-Container-Start/Size` headers, advancing by items actually returned. Library choice is saved per server (changing server clears it).
- **Card shapes:** "Other videos" libraries (movie type, agent `tv.plex.agents.none`) and episodes use 16:9 frame thumbnails, 4 per row; movie libraries with an agent use 2:3 posters, 6 per row.
- **Thumbnails:** Plex photo transcoder `GET /photo/:/transcode?url=<thumb>&width&height&minSize=1&upscale=1` (640×360 or 360×540), loaded with Coil 3 over the shared OkHttp client. Token sent as an `X-Plex-Token` header, and memory/disk cache keys exclude it, so it never lands in a URL or on disk. The inner `url` didn't need a token for the server's own thumbs.
- **D-pad:** tv-material `Card` with 1.08× focus scale, white border and glow; titles brighten on focus. A custom `BringIntoViewSpec` keeps the focused row ~30% down the screen. `focusRestorer` returns focus to the last card when coming back down from the top bar.
- **Selecting an item (Phase 2 stand-in):** fetches `GET /library/metadata/{ratingKey}` and logs key, ratingKey, duration, Media (container, codecs, resolution, audio channels, bitrate), Part (key, container, size, file) and every stream; shows a one-line summary banner.
- **Test video for the PoC:** ExoPlayer's `BigBuckBunny_320x180.mp4` (AAC-LC stereo 48 kHz). The older `gtv-videos-bucket` samples now return 403.

## Open questions

- Seamless looping hasn't been tested on a real 12+ hour ambience video yet (planned for Phase 3).
- `applicationId` is still the placeholder `com.example.ambience`; pick the real one before Phase 4.
- The launcher tile is still a plain gradient with no text, so the app is hard to spot in "See all apps". Phase 4 adds a real banner with the name. (The label was renamed to "Ambience Player" in Phase 2.)
- **Nice to have, not planned:** browse TV Shows like Plex does (show → season → episode) instead of a flat episode list. Low priority: the ambience videos are in Other Videos, which has no shows or seasons.
- "Sign out" hasn't been exercised on the Shield yet (it forces a re-link). Try it once; it should show a fresh code.
- Home screen: the long `plex.direct` hostname wraps onto a second line. Show the plain LAN address instead (Phase 4 polish).

## Log

- **2026-11-27** — Planned the app, wrote CLAUDE.md and PROMPTS.md. Worked out Bazzite setup: host `dnf` blocked → distrobox; Java 21 not in Fedora 44 → JDK 25. Created repo.
- **2026-11-27** — Setup done: JDK 25, SDK command-line tools 22.0 (matches the current developer.android.com download), platform-tools 37.0.3, `~/.bashrc.d/android.sh`. Shield (SHIELD Android TV, Android 11 / API 30) paired over network adb.
- **2026-11-27** — Phase 2 done. Confirmed on the Shield: navigation feels good, selecting Crackling Fireplace shows the title and encoding banner, the top bar switches libraries, TV Shows lists all episodes flat. App label renamed from "Ambience PoC" to "Ambience Player" after it was hard to find in the launcher. Earlier self-test via adb: libraries Movies / TV Shows / Other Videos found; the ambience videos are the 9 items in **Other Videos** (2–12 h each). Thumbnails load, focus ring and pivot scrolling work, focus restores from the top bar, Movies (1,509 items) pages in fully with posters. Selecting "Crackling Fireplace" logged: mkv, HEVC 4K 3840×2160, AAC stereo 48 kHz, ~50 Mbps, 11 h 54 m.
- **2026-11-27** — Phase 1 done. JWT PIN sign-in with a Keystore RSA key, encrypted token storage, server list and connection probing. Verified on the Shield: linked as the Plex account, found server `Home Server`, chose local HTTPS via plex.direct (~90 ms; local HTTP also answered), relaunch skips sign-in and reconnects in ~2 s, Change server → Back returns home, test video still mixes with Spotify. The `/resources` fields (`connections`, `local`, `relay`, `httpsRequired`, `accessToken`) parsed as expected. Found and fixed: 1 s PIN polling tripped plex.tv's rate limit.
- **2026-11-27** — Phase 0 done. PoC loops a sample video with `handleAudioFocus = false`, PCM-only output, no tunneling, no MediaSession, keep-screen-on. Confirmed by ear on the Shield: Spotify and the video play together, and D-pad volume changes only the video. Pushed to the private GitHub repo `lankyjames/AmbienceApp` (commit `57995aa`).
