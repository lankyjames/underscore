<p align="center">
  <img src="tools/branding/banner_preview.svg" alt="Underscore" width="520">
</p>

<p align="center"><em>Ambience under your music.</em></p>

<p align="center">
  An Android TV app that loops ambience videos (rain, fireplaces, forests, starry skies) from your
  <a href="https://www.plex.tv">Plex</a> server <strong>with their sound on</strong>, while Spotify plays music over the top.
</p>

<p align="center">
  <img src="docs/screenshots/dashboard-over-scene.jpg" alt="The Underscore dashboard over a playing fireplace scene" width="880">
</p>

---

## Why

Put a crackling fireplace on the TV, start a jazz playlist, and one of them stops. The Plex app takes Android's *audio focus* when it plays a video and pauses as soon as Spotify takes it back; Spotify does the same in return. Android is perfectly happy to mix two sounds. The only thing in the way is that tug-of-war.

Underscore plays your videos **without ever asking for audio focus**, so the fire keeps crackling under the music. It levels each video to the loudness Spotify uses, so 100% sits right with the music, and it shows and controls what Spotify is playing without getting in its way.

## Highlights

- **Video and music together.** Ambience audio mixes with Spotify (or anything else), started in either order.
- **Balanced automatically.** Each video is measured as it plays and levelled to music loudness, with a limiter so loud crackles never distort.
- **A dashboard made for a TV.** Clock, weather, what's playing (scene and Spotify), your saved scenes, recent ambience, and your Plex libraries, all D-pad first.
- **Scenes.** Save a video with its volume (and the Spotify playlist you had on) and bring it back in one press.
- **Spotify, gently.** Track, artist, and album art on the dashboard and in a corner caption, with play/pause/skip. No Spotify account linking.
- **Sleep timer.** 15–90 minutes or "end of this track": the ambience fades out over a minute, Spotify pauses, the video stops, and the TV can sleep.
- **Back to the video.** Leave the remote alone for 5 seconds and the dashboard fades back to the playing scene, with a small caption if you like. Any button brings it back; Settings can turn this off.
- **Themes.** Four palettes, spring and summer, and sixteen holiday themes with slow, quiet scenes about each day, optionally switched on by season and around each holiday.
- **Private by design.** No analytics, no ads, no account of its own. Play history stays on the device.

## Screenshots

> Screenshots are from a debug build's demo mode: the server name, account, weather town, and Spotify track and covers are placeholders. The videos are from a real Plex library.

### Dashboard

<p align="center">
  <img src="docs/screenshots/dashboard.jpg" alt="Dashboard" width="880">
</p>

The app opens here every time. **Resume** has focus, so one press brings your last scene back. Beside it is whatever Spotify is playing, and under it a quiet line of stats: ambience time this week, your most-played scene, a pick for this time of day, and whether your Plex server is online.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/dashboard-rows.jpg" alt="Scenes, Recent ambience, and Recently on Spotify rows"></td>
    <td width="50%"><img src="docs/screenshots/scene-dialog.jpg" alt="Scene options dialog"></td>
  </tr>
  <tr>
    <td>Further down: <strong>Scenes</strong>, <strong>Recent ambience</strong>, <strong>Recently on Spotify</strong>, and your libraries.</td>
    <td>Hold OK on a scene to play, rename, or delete it, or to change its playlist.</td>
  </tr>
</table>

### Watching

<p align="center">
  <img src="docs/screenshots/playback.jpg" alt="Full-screen playback with the Spotify caption" width="880">
</p>

Full screen, the scene loops forever. The small caption in the corner shows what Spotify is playing; it drifts a few pixels every few minutes so it never burns into an OLED screen, and you can switch it off. Press **Back** and the scene keeps playing behind the dashboard.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/overlay.jpg" alt="Playback controls"></td>
    <td width="50%"><img src="docs/screenshots/help.jpg" alt="Controls help"></td>
  </tr>
  <tr>
    <td>Press <strong>OK</strong> for the controls: ambience volume, the video controls, and a small row for info, sleep timer, save as scene, the Spotify caption, and the dashboard.</td>
    <td>The <strong>info</strong> button explains every button and remote key.</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/sleep-timer.jpg" alt="Sleep timer"></td>
    <td><img src="docs/screenshots/dashboard-over-scene.jpg" alt="Dashboard over the playing scene"></td>
  </tr>
  <tr>
    <td>The <strong>sleep timer</strong>, from the header or the controls.</td>
    <td>The dashboard over the playing scene.</td>
  </tr>
</table>

### Library, settings, and sign-in

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/library.jpg" alt="Library grid"></td>
    <td width="50%"><img src="docs/screenshots/settings.jpg" alt="Settings"></td>
  </tr>
  <tr>
    <td>Any Plex video library as a grid, opening on the video you played last.</td>
    <td>Settings: Plex server and library, weather town, Spotify, look, idle mode.</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/signin.jpg" alt="Sign in to Plex"></td>
    <td><img src="docs/screenshots/startup.jpg" alt="Startup screen"></td>
  </tr>
  <tr>
    <td>First run: sign in with a code at plex.tv/link (or scan it).</td>
    <td>The startup screen, with a little attitude.</td>
  </tr>
</table>

### Themes

Settings → Look → **Theme**. Everything recolours the moment you pick one.

<p align="center">
  <img src="docs/screenshots/theme-picker.jpg" alt="Theme picker" width="880">
</p>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-midnight.jpg" alt="Midnight Pine and Ember" width="200"><br><sub>Midnight Pine &amp; Ember (default)</sub></td>
    <td align="center"><img src="docs/screenshots/theme-harbor.jpg" alt="Harbor Night" width="200"><br><sub>Harbor Night</sub></td>
    <td align="center"><img src="docs/screenshots/theme-plum.jpg" alt="Plum and Rose" width="200"><br><sub>Plum &amp; Rose</sub></td>
    <td align="center"><img src="docs/screenshots/theme-moss.jpg" alt="Charcoal and Moss" width="200"><br><sub>Charcoal &amp; Moss</sub></td>
  </tr>
</table>

**Season themes** follow the year, with their own drifting shapes:

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/screenshots/theme-spring.jpg" alt="Spring" width="410"><br><sub>Spring: blossoms and drifting petals</sub></td>
    <td align="center" width="50%"><img src="docs/screenshots/theme-summer.jpg" alt="Summer" width="410"><br><sub>Summer: fireflies over tall grass</sub></td>
  </tr>
</table>

**Holiday themes** put a quiet scene behind the screens (never over your video) that shows what the day is about, and can switch on by themselves around each holiday. Where a holiday grew out of an older seasonal festival, the theme is that festival: Yule, Samhain, and Ostara. For St. Patrick's Day it's Ireland before St. Patrick.

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/theme-newyearseve.jpg" alt="New Year's Eve" width="270"><br><sub>New Year's Eve: the clock running down over the city</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/theme-newyearsday.jpg" alt="New Year's Day" width="270"><br><sub>New Year's Day: sunrise, balloons, and confetti</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/theme-mlk.jpg" alt="Martin Luther King Jr. Day" width="270"><br><sub>Martin Luther King Jr. Day: marching together toward the dawn</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-valentines.jpg" alt="Valentine's Day" width="270"><br><sub>Valentine's Day: two birds choosing each other</sub></td>
    <td align="center"><img src="docs/screenshots/theme-stpatricks.jpg" alt="Ancient Ireland" width="270"><br><sub>Ancient Ireland: standing stones and Newgrange's spiral</sub></td>
    <td align="center"><img src="docs/screenshots/theme-easter.jpg" alt="Ostara" width="270"><br><sub>Ostara: day and night in balance, eggs, and a hare</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-earthday.jpg" alt="Earth Day" width="270"><br><sub>Earth Day: the planet, slowly turning</sub></td>
    <td align="center"><img src="docs/screenshots/theme-memorial.jpg" alt="Memorial Day" width="270"><br><sub>Memorial Day: flags and poppies among the headstones</sub></td>
    <td align="center"><img src="docs/screenshots/theme-juneteenth.jpg" alt="Juneteenth" width="270"><br><sub>Juneteenth: the broken chain, and the holiday flag's star</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-july4.jpg" alt="Independence Day" width="270"><br><sub>Independence Day: thirteen stars for thirteen colonies</sub></td>
    <td align="center"><img src="docs/screenshots/theme-labor.jpg" alt="Labor Day" width="270"><br><sub>Labor Day: workers, and the eight-hour day they won</sub></td>
    <td align="center"><img src="docs/screenshots/theme-indigenous.jpg" alt="Indigenous Peoples' Day" width="270"><br><sub>Indigenous Peoples' Day: nations' own names for themselves</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-halloween.jpg" alt="Samhain" width="270"><br><sub>Samhain: a bonfire, with the ancestors close by</sub></td>
    <td align="center"><img src="docs/screenshots/theme-veterans.jpg" alt="Veterans Day" width="270"><br><sub>Veterans Day: thank you to all who served</sub></td>
    <td align="center"><img src="docs/screenshots/theme-thanksgiving.jpg" alt="Thanksgiving" width="270"><br><sub>Thanksgiving: everyone around one table</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/theme-winter.jpg" alt="Yule" width="270"><br><sub>Yule: the log burning through the longest night</sub></td>
    <td></td>
    <td></td>
  </tr>
</table>

The shapes show on the startup screen too (Yule swaps the rising embers for snow; spring and summer let the petals and fireflies do the moving):

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/screenshots/startup-spring.jpg" alt="Spring startup screen" width="410"><br><sub>Spring</sub></td>
    <td align="center" width="50%"><img src="docs/screenshots/startup-summer.jpg" alt="Summer startup screen" width="410"><br><sub>Summer</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/startup-halloween.jpg" alt="Samhain startup screen" width="410"><br><sub>Samhain</sub></td>
    <td align="center"><img src="docs/screenshots/startup-winter.jpg" alt="Yule startup screen" width="410"><br><sub>Yule</sub></td>
  </tr>
</table>

With **Season and holiday themes automatically** on (Settings → Look), Spring runs March 20 – June 20 and Summer June 21 – September 22; holidays take over on their own dates (US calendar, the TV's local time):

| Holiday | When |
|---|---|
| New Year's Eve | December 31, until 5 AM the next morning |
| New Year's Day | January 1, from 5 AM |
| Martin Luther King Jr. Day, Memorial Day, Labor Day, Indigenous Peoples' Day | the long weekend, Saturday to Monday |
| Valentine's Day | February 12–14 |
| Ancient Ireland (St. Patrick's Day) | March 15–17 |
| Ostara (spring equinox) | March 19–21 |
| Earth Day, Juneteenth, Veterans Day | the day itself |
| Independence Day | July 2–5 |
| Samhain (Halloween) | October 1 – November 1 |
| Thanksgiving | the whole week |
| Yule (winter solstice) | December 1 – January 6 |

The switch happens on screen, even if the TV has been on all night. New Year's Eve picked by hand turns into New Year's Day at 5 AM too.

The names on Indigenous Peoples' Day are what 27 of the Indigenous nations of what is now the United States call themselves, in their own languages. If a spelling is wrong or your nation is missing, please open an issue.

## Requirements

- **An Android TV device**, Android 9 or newer. Built and tested on an **NVIDIA SHIELD** (Android 11); other Android TV / Google TV devices should work but haven't been tested.
- **A Plex Media Server** with at least one video library, and a Plex account.
- **Optional:** the **Spotify** Android TV app on the same device, for the now-playing card, caption, scene playlists, and sleep timer pause. Any Spotify account works; no linking needed.

## Build and install

Underscore isn't on the Play Store; you build it and sideload it.

You need **JDK 25** (what it's developed and tested with), the **Android SDK** command-line tools (platform 37) and **adb**. The Gradle wrapper fetches everything else.

```bash
git clone https://github.com/lankyjames/underscore.git
cd underscore
./gradlew assembleDebug        # → app/build/outputs/apk/debug/app-debug.apk
```

Turn on network debugging on the TV. On a SHIELD: Settings → Device Preferences → About → highlight **Build** and press OK 7 times, then Device Preferences → Developer options → **Network debugging**, and note the IP address it shows.

```bash
adb connect <TV_IP>:5555       # accept "Allow debugging?" on the TV the first time
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r` keeps the app's data, so you stay signed in. Underscore then appears in the TV's apps.

<details>
<summary><strong>Developing on Bazzite / Fedora Atomic?</strong></summary>

[docs/SETUP.md](docs/SETUP.md) describes the environment it was built in: the tools live in a Fedora distrobox, nothing is layered onto the host.
</details>

## First run

1. **Sign in to Plex.** Open Underscore, go to **plex.tv/link** on your phone, and enter the code on the TV (or scan the QR code). Then pick your server and a video library. All three are remembered.
2. **Let it see Spotify (optional, once).** Android only lets an app read another app's "now playing" if it has *notification access*. The SHIELD has no settings screen for that, so grant it from your computer:

   ```bash
   adb shell cmd notification allow_listener com.lankyjames.underscore/com.lankyjames.underscore.spotify.NowPlayingListener
   ```

   On devices that do have the screen, it's usually under Settings → Apps → Special app access → Notification access. Underscore only reads Spotify's media session; notifications themselves are ignored. Revoke it any time with `disallow_listener`.
3. **Pick a weather town (optional).** Settings → Weather location → press OK on the box and type a town.

## Using it

**On the dashboard:** OK plays or opens whatever is focused. **Hold OK** on a video (in the grid or Recent) to save it as a scene, or on a scene for its options. **Back** on the dashboard leaves the app and stops the scene; pressing Home instead keeps your place for later.

**During full-screen playback:**

| Button | What it does |
|---|---|
| **OK** | Show the controls. They hide after 6 seconds without a press. |
| **Up / Down** | Ambience volume in 5% steps, 0–150%. 100% sits at music loudness; above that adds up to +6 dB, with a limiter. Remembered. |
| **Back** | Hide the controls, then back to the dashboard (the scene keeps playing). |
| **Play / pause** | Controls **Spotify**, never the video. On purpose: Underscore has no media session of its own. |
| **TV volume** | Both sounds together. |

**Scenes** remember a video, its ambience volume, and the Spotify playlist that was playing when you saved it. Playing a scene resumes that playlist if Spotify has it loaded. (Spotify doesn't let other apps switch playlists, so if a different one is loaded, a note tells you which to start.)

**Settings** (top right of the dashboard): Plex server and library · weather town · Spotify access and the corner caption · theme and automatic season and holiday themes · fading back to the video after 5 seconds (on by default) · idle mode delay (1–30 minutes, or off) · whether coming back to the app resumes the scene by itself (off by default) · sign out.

## Privacy

- **No analytics, no ads, no tracking**, and no Underscore account.
- **Plex:** talks only to plex.tv (sign-in, finding your servers) and your own server. The sign-in token is encrypted with the Android Keystore and never logged.
- **Weather:** the town you search for and the place you pick go to [Open-Meteo](https://open-meteo.com). Nothing is looked up from your IP address, and without a town no weather calls are made.
- **Spotify:** read on the device from Spotify's own media session. To name the playlists you've played, their public share link goes to Spotify's public embed lookup (no account involved).
- **Play history, scenes, and settings** stay on the device and are excluded from backups.

## How it works

The interesting parts, for the curious:

- **No audio focus, ever.** Playback uses Media3 ExoPlayer with focus handling turned off; nothing ever requests or reacts to focus, so Spotify can't pause it and it can't pause Spotify.
- **Mixable audio.** Surround or passthrough audio (AC-3, E-AC-3, DTS) can't be mixed, so audio is always decoded to PCM on the device. If the device can't decode a track, Plex is asked to transcode just the audio to stereo AAC while the video streams untouched.
- **Loudness levelling.** An ITU-R BS.1770 meter measures each video as it plays and nudges it toward −14 LUFS (where Spotify normalises music), with a look-ahead limiter at −1 dBFS.
- **Spotify without the Web API.** A `NotificationListenerService` grant lets the app read Spotify's media session (track, art, state, playlist) and send play/pause/skip through it.

The full design notes and the phase-by-phase build log are in [`docs/`](docs).

## Roadmap

**Being considered**

- **Signed release builds** on GitHub Releases, so you don't have to build it yourself.
- **Pre-waking the next video**: quietly asking the server for the start of the next video while one plays, so Next starts instantly even if that file's drive was asleep.
- **Testing on more devices** (Chromecast with Google TV, other Android TV boxes).
- **Spotify Web API ("Level 2")**: browsing all your playlists from the TV and switching between them. Shelved for now: Spotify's developer rules make TV sign-in awkward, and its policy on pairing music with video is a poor fit. See [the notes](docs/PROGRESS.md).

Ideas and bug reports are welcome as issues.

## Project docs

| | |
|---|---|
| [docs/DESIGN.md](docs/DESIGN.md) | Visual design: palette, type, focus rules, branding |
| [docs/PROGRESS.md](docs/PROGRESS.md) | Build log and every design decision, phase by phase |
| [docs/PROMPTS.md](docs/PROMPTS.md) | The phase plan the app was built from |
| [docs/SETUP.md](docs/SETUP.md) | The development environment (Bazzite + distrobox) |
| [CLAUDE.md](CLAUDE.md) | Project brief and requirements |

Underscore was built with [Claude Code](https://claude.com/claude-code), one phase at a time; the docs above are that record.

<details>
<summary><strong>Debugging tips</strong></summary>

```bash
adb logcat -v time Underscore:V AndroidRuntime:E '*:S'
```

Logs show the stream choice, what Plex's transcoder does, audio levels, retries, and errors; tokens are never logged. `./gradlew lintDebug` and `./gradlew testDebugUnitTest` run the checks.

**Diagnostic log.** Logcat only keeps the last few minutes, so the app also writes a small rolling log of key events (activity lifecycle with each activity's identity, video surface attach/lost/size and its owner, player state, first frame, errors and retries, the stream plan, process start, Spotify session found/lost, sleep timer, idle mode, and a "NO PICTURE" line when no frame has been drawn a few seconds after a start or resume). It keeps up to 2 × 1 MB in the app's private storage, oldest dropped, and never leaves the device. It holds no tokens, server names, addresses, account names, weather town or Spotify titles.

When something goes wrong, open **Settings → Report a problem** (or **Info → Report a problem** during playback) right away. That writes a `>>>>>>>> USER REPORTED A PROBLEM HERE` line, so you can search for it later.

Pull it without root:

```bash
# Works on debug builds (the ones installed from ./gradlew assembleDebug):
adb shell "run-as com.lankyjames.underscore sh -c 'cat files/diagnostics.1.log files/diagnostics.log'" > underscore-diagnostics.log

# Or copy it to shared storage and pull it:
adb shell am broadcast -a com.lankyjames.underscore.debug.SPOTIFY --es cmd exportlog
adb pull /sdcard/Android/data/com.lankyjames.underscore/files/underscore-diagnostics.log
```

(`diagnostics.1.log` is the older half and may not exist yet.) The player's verbose Media3 `EventLogger` is off by default; a debug build can turn it on with `--es cmd events --ez on true`.

Debug builds add a few developer extras: a **Test video** button, a 30-second sleep timer, and adb broadcasts for testing (`am broadcast -a com.lankyjames.underscore.debug.SPOTIFY --es cmd …`, e.g. `demo`, `theme`, `clock`, `holdok`, `inspect`, `exportlog`, `events`).
</details>

## Credits

- Weather and town search: [Open-Meteo](https://open-meteo.com) (CC BY 4.0), with location data from [GeoNames](https://www.geonames.org).
- Player icons: path data from Google's [Material icons](https://fonts.google.com/icons) (Apache 2.0).
- The wordmark is set in [Source Serif 4](https://github.com/adobe-fonts/source-serif) (SIL Open Font License), stored as outlines.
- Built on [Jetpack Compose for TV](https://developer.android.com/training/tv/playback/compose), [Media3](https://developer.android.com/media/media3), [OkHttp](https://square.github.io/okhttp/), [Coil](https://coil-kt.github.io/coil/) and [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization).

## License

[MIT](LICENSE) © 2026 Lanky James

Underscore is an independent project, not affiliated with or endorsed by Plex, Spotify, or NVIDIA. Plex, Spotify, and SHIELD are trademarks of their respective owners.
