# CLAUDE.md

## Development environment

- Development happens in a Fedora 44 distrobox named "android" on Bazzite (Fedora Atomic) with JDK 25 (java-25-openjdk-devel); the Gradle wrapper and Android Gradle Plugin versions must officially support JDK 25.
- Install packages inside the distrobox with `sudo dnf`, never `rpm-ostree` on the host. Env vars come from `~/.bashrc.d/android.sh` (source it in non-interactive shells).
- Target device: NVIDIA Shield (Android 11 / API 30), reached over network adb, e.g. `adb connect <SHIELD_IP>:5555` (IP may change via DHCP).

## Stack and version constraints

- Kotlin, Compose for TV (`androidx.tv:tv-material`), Media3 ExoPlayer. Versions live in `gradle/libs.versions.toml`.
- AGP 9.x uses built-in Kotlin: do not apply `org.jetbrains.kotlin.android`; only `org.jetbrains.kotlin.plugin.compose`, whose version sets the Kotlin version.
- Gradle wrapper is held on 9.7.x: AGP 9.5 needs Gradle >= 9.6, and Kotlin 2.4.20–2.4.21 is fully supported only up to Gradle 9.7.0. Re-check both tables before bumping Gradle, AGP or Kotlin.
- compileSdk is 37.2 (`release(37) { minorApiLevel = 2 }`) because Compose 1.13 requires 37.1+.
- Media3 `@UnstableApi` is an AndroidX lint opt-in: use `@androidx.annotation.OptIn(UnstableApi::class)`, not a Kotlin `-opt-in` flag.
- Build: `./gradlew assembleDebug lintDebug`; install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Audio requirements (being tested by the Phase 0 PoC)

- The app's audio must mix with Spotify: ExoPlayer with `handleAudioFocus = false`, PCM-only output (`PcmOnlyAudioOutputProvider`), no offload, no tunneling, no MediaSession.
- Video volume is adjustable independently of Spotify via `player.volume` (software gain; only works because output is PCM, not passthrough). Remote volume keys go to the TV over HDMI-CEC and change both, so in-app volume uses D-pad up/down with an on-screen level, persisted between launches.
- Content: the user's ambience videos live in their Plex server and are typically 12+ hours long (looping matters less than long-run stability).
