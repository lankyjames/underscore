# Progress log

Running record of where the project stands. Update at the end of every phase.

## Status

| Phase | Description | Status |
|---|---|---|
| Plan | Project brief (CLAUDE.md), phased prompts (PROMPTS.md) | Done |
| Setup | Distrobox, Java, Android SDK, adb, Shield connection | In progress |
| 0 | Proof of concept: video audio + Spotify mixing on the Shield | Not started |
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

## Open questions

- Does the Spotify Android TV app keep playing while another app plays sound without audio focus? (Phase 0 answers this.)
- Do the ambience videos live in their own Plex library?

## Log

- **2026-11-27** — Planned the app, wrote CLAUDE.md and PROMPTS.md. Worked out Bazzite setup: host `dnf` blocked → distrobox; Java 21 not in Fedora 44 → JDK 25. Created repo.
