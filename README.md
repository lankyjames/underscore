# Underscore

*Ambience under your music.* An Android TV app for the NVIDIA Shield that loops ambience videos (rain, fireplace, nature scenes) from a Plex server **with their sound on**, while Spotify plays music over the top.

The Plex app can't do this: it takes Android's audio focus and pauses whenever Spotify takes it back. This app plays video without ever requesting audio focus, so the two sounds mix.

## Docs

- **[SETUP.md](SETUP.md)** — dev environment on Bazzite (distrobox, Java, Android SDK, Shield connection)
- **[CLAUDE.md](CLAUDE.md)** — project brief and requirements (read automatically by Claude Code)
- **[PROMPTS.md](PROMPTS.md)** — phase-by-phase prompts for building the app with Claude Code
- **[PROGRESS.md](PROGRESS.md)** — current status, decisions and log

## Using it

1. Open **Underscore** from the Shield's home screen (Apps row or "See all apps").
2. The first time, sign in: go to **plex.tv/link** on your phone and enter the code on screen (or scan the QR code). Then pick your server and library. The app remembers all three.
3. From then on the app opens to the **dashboard**:
   - **Header:** clock, date and weather.
   - **Hero:** your current or last scene, with **Resume** focused, so one OK press brings it back. Beside it, what Spotify is playing (album art, track, artist) with previous / play-pause / next buttons.
   - **Stats line** (under the hero): ambience time this week, most played (30 days), a time-of-day pick, and whether your Plex server is online.
   - **Scenes:** your saved scenes (a video, its ambience volume, and the Spotify playlist that was playing when you saved it). OK plays the video at its volume, and resumes the playlist if Spotify has it loaded (Spotify doesn't let other apps switch playlists, so otherwise a banner names the playlist to start). Hold OK for Play / Rename / Delete, and to add, change or drop the playlist.
   - **Recent ambience:** the scenes you've played lately.
   - **Recently on Spotify:** playlists and albums you've played in Spotify on the Shield. OK resumes the one Spotify has loaded; for others, a banner says to start it in Spotify (Spotify ignores other apps' requests to switch).
   - **Browse:** one card per library, opening its grid.
4. Pick a scene. It plays full screen and loops. Start music in Spotify (on the TV or from your phone via Spotify Connect) and both play together.
5. To keep a video and volume you like, save it as a **scene**: press the bookmark in the playback overlay, or hold OK on a video in the grid or the Recent row. It's saved at the current ambience volume. Saving the same video at the same volume again just tells you it's already saved.
6. Press **Back** and the scene keeps playing behind the dashboard. The hero then offers **Watch**, **Next video** and **Stop**.

**Sleep timer** (header button with the moon, or the moon in the playback overlay): 15, 30, 60 or 90 minutes, or the end of the current Spotify track. The time left shows on the header button, in the overlay and in the idle caption. When it ends, the ambience fades out over a minute, Spotify pauses, and the video stops, so the Shield can sleep. "End of this track" pauses Spotify just before the song ends, then fades the ambience. Open it again to cancel; cancelling during the fade brings the volume straight back. Debug builds add a 30-second test timer with a 10-second fade.

**Idle mode:** after 5 minutes without a button press (changeable in Settings, or off), the dashboard fades away to the playing scene with a small caption (scene and Spotify track), or dims if nothing is playing. Any button brings it back; that press only wakes it. Play/pause and volume keys pass straight through. The screen is kept on only while a scene is actually playing, so the Shield's screensaver and sleep still work otherwise.

**Settings** (top right of the dashboard):
- **Plex:** server and library.
- **Weather location:** a town search by Open-Meteo. Press OK on the box to type. Only the place you pick is ever sent; there's no IP-based lookup.
- **Spotify:** access status (with the one-time grant command if it's missing) and the **Spotify caption during playback** switch.
- **Sleep timer** (header button with the moon, or the moon in the playback overlay): 15, 30, 60 or 90 minutes, or the end of the current Spotify track. The time left shows on the header button, in the overlay and in the idle caption. When it ends, the ambience fades out over a minute, Spotify pauses, and the video stops, so the Shield can sleep. "End of this track" pauses Spotify just before the song ends, then fades the ambience. Open it again to cancel; cancelling during the fade brings the volume straight back. Debug builds add a 30-second test timer with a 10-second fade.

- **Idle mode:** 1, 2, 5, 10, 15 or 30 minutes, or off (OK steps through them).
- **Theme:** Midnight Pine & Ember (default), Harbor Night, Plum & Rose, Charcoal & Moss, and holiday themes with faint background shapes: Martin Luther King Jr. Day (a dawn), Independence Day (slow fireworks), Labor Day (waves and gulls), Indigenous Peoples' Day (mountain ridges), Halloween (pumpkins and bats), Thanksgiving (falling leaves), Winter Holidays (trees, snow). OK on a swatch applies it at once. **Holiday themes automatically** puts each on around its holiday: the MLK, Labor Day and Indigenous Peoples' Day long weekends, July 2–5, October (Halloween), Thanksgiving week, and December 1–January 6.
- **Sign out.**

**Remote, during full-screen playback**

| Button | What it does |
|---|---|
| Up / Down | Ambience volume, 5% steps, 0–150%. Each video is automatically leveled to the loudness Spotify uses for music, so **100% ≈ music loudness**. Above 100% adds up to +6 dB, with a limiter so crackles never distort. Saved between sessions. |
| OK / center | Shows the overlay: progress, volume slider (Left/Right), the video controls large on their own row (back 30 s, pause/play, forward 30 s, next video), and below them a small row with **Info** (explains every control), **sleep timer** (moon), **Save as scene** (bookmark), the Spotify caption switch (music note) and dashboard. It hides after 6 seconds without a button press. |
| Back | Hides the overlay, or leaves full screen. The scene keeps playing behind the screen you started it from (dashboard or grid). |
| Play / pause | Controls **Spotify**, not the video. That's deliberate: the app has no media session. |
| TV volume keys | Change the TV's volume, so both sounds change. |

While a scene plays full screen, the bottom-left corner shows what Spotify is playing (art, track, artist). A paused track shows "Paused" and fades away after 10 seconds. It moves by a few pixels every 3 minutes so it never burns into an OLED screen. Switch it off in the overlay or in Settings.

Back on the dashboard leaves the app, which stops the scene. Pressing Home and coming back picks the scene up where it was. The library grid opens on the video you played last.

## Build and install

You need the dev environment from [SETUP.md](SETUP.md): the `android` distrobox with JDK 25 and the Android SDK command-line tools. Run these inside the box, from the project folder.

```bash
source ~/.bashrc.d/android.sh          # JAVA_HOME, ANDROID_HOME, PATH
./gradlew assembleDebug                # → app/build/outputs/apk/debug/app-debug.apk
```

Install over Wi-Fi. The Shield needs developer options with **Network debugging** turned on: Settings → Device Preferences → About → tap Build 7 times, then Device Preferences → Developer options. Use the IP address shown there:

```bash
adb connect <SHIELD_IP>:5555           # accept "Allow debugging?" on the TV the first time
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r` keeps the app's data, so you stay signed in. Uninstalling the app signs you out.

**Spotify now-playing access** (one time, after the first install). The Shield's Settings has no "Notification access" screen, so grant it over adb. This lets Underscore read and control what Spotify is playing (track, artist, album art, play/pause/skip). It survives reinstalls with `-r`, but uninstalling removes it.

```bash
adb shell cmd notification allow_listener com.lankyjames.underscore/com.lankyjames.underscore.spotify.NowPlayingListener
```

To revoke it, use `disallow_listener` with the same component.

**Logs**, when something goes wrong:

```bash
adb logcat -v time Underscore:V AndroidRuntime:E '*:S'
```

These show the stream choice (`Plan for …`), what Plex's transcoder does (`Video … -> copy`, `Audio … -> transcode`), audio levels, retries and errors. Tokens are never logged.

**Checks:** `./gradlew lintDebug` (report in `app/build/reports/`).

Debug builds also have a **Test video** button in the top bar (a public sample clip, for checking audio mixing without Plex). The remote's fast-forward key jumps to 15 seconds before the end, for testing looping.
