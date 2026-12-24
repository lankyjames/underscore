package com.lankyjames.underscore

import android.app.Application
import android.os.SystemClock
import android.util.Log
import com.lankyjames.underscore.diag.ActivityDiagnostics
import com.lankyjames.underscore.diag.DiagLog
import com.lankyjames.underscore.history.PlayHistory
import com.lankyjames.underscore.playback.AmbiencePlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.util.concurrent.TimeUnit

/** Shares one OkHttp client between Plex API calls and the thumbnail loader. */
class AmbienceApp : Application(), SingletonImageLoader.Factory {

    /** App-wide scope for work that must finish even when a screen closes (e.g. history saves). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val history: PlayHistory by lazy { PlayHistory(this) }

    val uiPrefs: com.lankyjames.underscore.data.UiPrefs by lazy { com.lankyjames.underscore.data.UiPrefs(this) }

    /** The one ambience player, shared by the dashboard and full-screen playback. */
    val playback: AmbiencePlayback by lazy { AmbiencePlayback(this) }

    val sleepTimer: com.lankyjames.underscore.playback.SleepTimer by lazy { com.lankyjames.underscore.playback.SleepTimer(playback) }

    /** Spotify playlists seen playing, with names and covers. */
    val spotifyLibrary: com.lankyjames.underscore.spotify.SpotifyLibrary by lazy {
        com.lankyjames.underscore.spotify.SpotifyLibrary(history, http, appScope)
    }

    override fun onCreate() {
        super.onCreate()
        DiagLog.init(this)
        registerActivityLifecycleCallbacks(ActivityDiagnostics)
        uiPrefs.applyTheme() // before any screen draws
        SpotifyNowPlaying.start(this)
        spotifyLibrary.start()
        logHistorySummary()
        if (BuildConfig.DEBUG) registerSpotifyDebugReceiver()
    }

    fun logHistorySummary() {
        appScope.launch {
            runCatching { history.summary() }
                .onSuccess { Log.i("Underscore", it) }
                .onFailure { Log.w("Underscore", "History summary failed: ${it.message}") }
        }
    }

    /**
     * Debug builds only: drive Spotify's transport from adb, to test Level 1 without a UI:
     * `adb shell am broadcast -a com.lankyjames.underscore.debug.SPOTIFY --es cmd pause|play|next|start`
     * (and `--es cmd history` logs the play-history summary; `--es cmd holdok` holds OK for
     * 1.5 s the way the real remote does: a key-down, auto-repeats, then the key-up).
     */
    private fun registerSpotifyDebugReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getStringExtra("cmd")) {
                    "start" -> SpotifyNowPlaying.start(context)
                    "pause" -> SpotifyNowPlaying.pause()
                    "play", "toggle" -> SpotifyNowPlaying.playPause()
                    "next" -> SpotifyNowPlaying.skipNext()
                    "history" -> logHistorySummary()
                    "holdok" -> holdOk()
                    "inspect" -> SpotifyNowPlaying.inspect()
                    "exportlog" -> exportDiagnostics()
                    "events" -> playback.setVerboseEvents(intent.getBooleanExtra("on", true))
                    "losesurface" -> playback.debugLoseSurface()
                    // Holds video requests for N seconds, like a server whose drive is asleep.
                    "slowload" -> {
                        val seconds = intent.getIntExtra("seconds", 20)
                        debugStallUntil = SystemClock.elapsedRealtime() + seconds * 1000L
                        Log.i("Underscore", "slowload: holding video requests for ${seconds}s")
                    }
                    // Pretend it's another time, to see themes switch: --es at 2027-01-01T04:59:30 (no "at" = real time).
                    "clock" -> {
                        val at = intent.getStringExtra("at")?.let { java.time.LocalDateTime.parse(it) }
                        uiPrefs.clockShift = at?.let { java.time.Duration.between(java.time.LocalDateTime.now(), it) } ?: java.time.Duration.ZERO
                        uiPrefs.applyTheme()
                    }
                    "theme" -> uiPrefs.setTheme(intent.getStringExtra("id") ?: "midnight")
                    "demo" -> com.lankyjames.underscore.ui.Demo.on = intent.getBooleanExtra("on", true)
                    "preview" -> com.lankyjames.underscore.ui.Demo.preview = intent.getStringExtra("screen")?.takeIf { it != "off" }
                }
            }
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter("com.lankyjames.underscore.debug.SPOTIFY"), ContextCompat.RECEIVER_EXPORTED)
    }

    /**
     * Debug: copies the diagnostic log to app-specific shared storage, where `adb pull` reaches it
     * without root: `adb pull /sdcard/Android/data/com.lankyjames.underscore/files/underscore-diagnostics.log`.
     */
    private fun exportDiagnostics() {
        val target = java.io.File(getExternalFilesDir(null), DiagLog.EXPORT_NAME)
        val ok = DiagLog.exportTo(target)
        Log.i("Underscore", if (ok) "Diagnostic log exported to ${target.path}" else "Diagnostic log export failed")
    }

    /**
     * Debug: a held OK like the real remote's (adb's `input keyevent --longpress` sends only one
     * repeat, which hides bugs that the remote's stream of repeats triggers). Instrumentation may
     * inject into this app's own windows, including dialogs.
     */
    private fun holdOk() {
        Thread {
            val inst = android.app.Instrumentation()
            val down = android.os.SystemClock.uptimeMillis()
            val code = android.view.KeyEvent.KEYCODE_DPAD_CENTER
            fun send(action: Int, repeat: Int, flags: Int = 0) = runCatching {
                inst.sendKeySync(android.view.KeyEvent(down, android.os.SystemClock.uptimeMillis(), action, code, repeat, 0, -1, 0, flags))
            }.onFailure { Log.w("Underscore", "holdok: ${it.message}") }
            send(android.view.KeyEvent.ACTION_DOWN, 0)
            Thread.sleep(500)
            for (i in 1..20) {
                send(android.view.KeyEvent.ACTION_DOWN, i, if (i == 1) android.view.KeyEvent.FLAG_LONG_PRESS else 0)
                Thread.sleep(50)
            }
            send(android.view.KeyEvent.ACTION_UP, 0)
            Log.i("Underscore", "holdok: done")
        }.start()
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * For the video itself: the same client (and connection pool) with a longer read timeout,
     * so a Plex server whose drive is spinning up (10–30 s before the first bytes) isn't cut
     * off at 15 s. The player shows "Waiting for your Plex server…" meanwhile, and gives up
     * after a minute (AmbiencePlayback.LOAD_TIMEOUT_MS).
     */
    val mediaHttp: OkHttpClient by lazy {
        http.newBuilder()
            .readTimeout(45, TimeUnit.SECONDS)
            .apply {
                if (BuildConfig.DEBUG) addInterceptor { chain ->
                    val wait = debugStallUntil - SystemClock.elapsedRealtime()
                    if (wait > 0) runCatching { Thread.sleep(wait) }
                    chain.proceed(chain.request())
                }
            }
            .build()
    }

    /** Debug "slowload": video requests wait until this time (elapsedRealtime). */
    @Volatile private var debugStallUntil = 0L

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("thumbnails").toOkioPath())
                    .maxSizeBytes(200L * 1024 * 1024)
                    .build()
            }
            .crossfade(150)
            .build()
}
