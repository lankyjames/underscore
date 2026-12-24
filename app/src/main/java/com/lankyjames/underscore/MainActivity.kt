package com.lankyjames.underscore

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lankyjames.underscore.diag.DiagLog
import com.lankyjames.underscore.data.UiPrefs
import com.lankyjames.underscore.ui.IdleCaption
import androidx.compose.ui.platform.LocalWindowInfo
import com.lankyjames.underscore.ui.SleepTimerDialog
import com.lankyjames.underscore.ui.StartupScreen
import com.lankyjames.underscore.ui.Demo
import com.lankyjames.underscore.ui.ThemePickerDialog
import com.lankyjames.underscore.ui.Themes
import com.lankyjames.underscore.ui.HolidayBackdrop
import androidx.core.graphics.drawable.toDrawable
import androidx.compose.ui.graphics.toArgb
import com.lankyjames.underscore.ui.rememberStartupStatus
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.lankyjames.underscore.ui.LocalUserActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.lankyjames.underscore.playback.VolumeCurve
import com.lankyjames.underscore.spotify.NowPlaying
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import com.lankyjames.underscore.ui.AmbiencePalette
import com.lankyjames.underscore.ui.AmbienceTheme
import com.lankyjames.underscore.ui.AppViewModel
import com.lankyjames.underscore.ui.BannerMessage
import com.lankyjames.underscore.ui.DashboardScreen
import com.lankyjames.underscore.ui.LibraryPickerScreen
import com.lankyjames.underscore.ui.LibraryScreen
import com.lankyjames.underscore.ui.LoadingScreen
import com.lankyjames.underscore.ui.PlaybackLayer
import com.lankyjames.underscore.ui.ProblemAction
import com.lankyjames.underscore.ui.ProblemScreen
import com.lankyjames.underscore.ui.ServerPickerScreen
import com.lankyjames.underscore.ui.SettingsScreen
import com.lankyjames.underscore.ui.SignInScreen
import com.lankyjames.underscore.ui.SignOutDialog
import com.lankyjames.underscore.ui.UiState

/**
 * The app's one screen. Bottom to top: the shared ambience video (when a scene is loaded),
 * then either the current screen (dashboard, grid, settings, sign-in…) or, when watching,
 * the full-screen playback layer, then the banner.
 *
 * The dashboard is drawn over the scene with a dark wash, so the scene keeps playing behind
 * it; other screens are opaque Pine (the scene's sound carries on). Back from full screen
 * returns to whichever screen started playback; Back on the dashboard leaves the app.
 *
 * Idle mode: without a button press on the dashboard for 5 seconds while a scene plays (can be
 * switched off), or for the chosen minutes, it fades away to the playing scene with a small
 * caption, or dims if nothing is playing; any button wakes it.
 */
@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()
    private val playback by lazy { (application as AmbienceApp).playback }
    private val uiPrefs by lazy { (application as AmbienceApp).uiPrefs }
    private val sleepTimer by lazy { (application as AmbienceApp).sleepTimer }
    private var sleepDialog by mutableStateOf(false)
    private var themeDialog by mutableStateOf(false)
    private var signOutDialog by mutableStateOf(false)

    /** Idle mode: last button press (uptime ms), and whether the dashboard has gone idle. */
    private var lastInputAt by mutableLongStateOf(SystemClock.uptimeMillis())
    private var idle by mutableStateOf(false)

    /**
     * A key whose press already did its job (woke the dashboard, opened the overlay): the rest
     * of that press, its repeats and key-up, is swallowed so it can't act on what now has focus.
     */
    private var spentKey: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Themes change with the date (and New Year's at 5 AM), also while the app stays open.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    uiPrefs.applyTheme()
                    delay(60_000L - System.currentTimeMillis() % 60_000L) // on the minute
                }
            }
        }
        setContent {
            AmbienceTheme {
                val realState by viewModel.state.collectAsStateWithLifecycle()
                // Debug demo mode (README screenshots): neutral names, town, and Spotify track and covers.
                val state = Demo.state(realState)
                val watching by viewModel.watching.collectAsStateWithLifecycle()
                val banner by viewModel.banner.collectAsStateWithLifecycle()
                val recent by viewModel.recent.collectAsStateWithLifecycle()
                val realWeather by viewModel.weather.collectAsStateWithLifecycle()
                val weather = Demo.weather(realWeather)
                val realScenes by viewModel.scenes.collectAsStateWithLifecycle()
                val scenes = Demo.scenes(realScenes)
                val stats by viewModel.stats.collectAsStateWithLifecycle()
                val realSpotifyRecent by viewModel.spotifyRecent.collectAsStateWithLifecycle()
                val spotifyRecent = Demo.spotifyRecent(realSpotifyRecent)
                val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
                val realNowPlaying by SpotifyNowPlaying.state.collectAsStateWithLifecycle()
                val nowPlaying = Demo.nowPlaying(realNowPlaying)
                val spotifyAccess by SpotifyNowPlaying.access.collectAsStateWithLifecycle()
                val active = playback.isActive
                // The startup screen, paced so it's up at least 5 s and every status can be read.
                val startupStatus = rememberStartupStatus(state)

                // Each screen starts with clean focus: otherwise the button that had focus on the
                // previous screen lingers as stale focus, which swallows a Back press and can
                // defeat the new screen's own initial focus (e.g. the grid's last-played card).
                val focusManager = LocalFocusManager.current
                LaunchedEffect(state::class, watching) { focusManager.clearFocus(force = true) }

                // The window behind everything follows the theme (seen for a frame on start/resume).
                val themeBackground = Themes.active.palette.pine
                LaunchedEffect(themeBackground) { window.setBackgroundDrawable(themeBackground.toArgb().toDrawable()) }

                // Keep the screen on only while a scene is actually playing (not paused, not stuck
                // on an error), so the Shield can sleep or start its screensaver otherwise.
                val keepOn = active && !playback.videoPaused && playback.error == null
                LaunchedEffect(keepOn) {
                    if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }

                // Idle mode: only on the dashboard (not full screen, not other screens).
                // With a scene playing it goes back to the video after a few seconds (Settings), but
                // not under an open dialog: those take the remote, so presses there don't count here.
                val onDashboard = state is UiState.Home && !watching && startupStatus == null
                val windowFocused = LocalWindowInfo.current.isWindowFocused
                LaunchedEffect(onDashboard, windowFocused, keepOn) { noteInput() } // each starts the wait afresh
                val quickReturn = uiPrefs.returnToVideo && keepOn && windowFocused
                val idleMs = if (quickReturn) UiPrefs.RETURN_TO_VIDEO_MS else uiPrefs.idleMinutes * 60_000L
                val canIdle = onDashboard && idleMs > 0
                LaunchedEffect(lastInputAt, canIdle, idleMs) {
                    if (!canIdle) {
                        idle = false
                        return@LaunchedEffect
                    }
                    delay((lastInputAt + idleMs - SystemClock.uptimeMillis()).coerceAtLeast(0))
                    Log.i("Underscore", "Idle: dashboard ${if (playback.isActive) "fades to the scene" else "dims"}")
                    DiagLog.log("idle", "idle mode on (${if (playback.isActive) "fades to the scene" else "dims"})")
                    idle = true
                }
                val idleOverScene = idle && active
                val dashboardAlpha by animateFloatAsState(
                    if (idleOverScene) 0f else 1f,
                    tween(if (idleOverScene) 1_500 else 400),
                    label = "idleFade",
                )
                val dimAlpha by animateFloatAsState(
                    if (idle && !active) 0.75f else 0f,
                    tween(if (idle) 1_500 else 400),
                    label = "idleDim",
                )

                Box(Modifier.fillMaxSize().background(if (active) Color.Black else MaterialTheme.colorScheme.background)) {
                    // Re-keyed if the video surface is lost (see AmbiencePlayback.surfaceGeneration).
                    if (active) key(playback.surfaceGeneration) {
                        LaunchedEffect(Unit) { playback.onVideoViewAttached(playback.surfaceGeneration) }
                        ContentFrame(player = playback.player, modifier = Modifier.fillMaxSize())
                    }

                    val sleepLabel = sleepTimer.label()
                    if (watching && active) {
                        PlaybackLayer(
                            playback,
                            nowPlaying,
                            spotifyAccess,
                            onLeaveFullScreen = viewModel::leaveFullScreen,
                            onSaveScene = viewModel::saveCurrentAsScene,
                            sleepLabel = sleepLabel,
                            sleepFading = sleepTimer.fading,
                            onSleepTimer = { sleepDialog = true },
                            sleepDialogOpen = sleepDialog,
                            fadesAfter = when {
                                uiPrefs.returnToVideo -> "${UiPrefs.RETURN_TO_VIDEO_MS / 1000} seconds"
                                uiPrefs.idleMinutes > 0 -> "${uiPrefs.idleMinutes} min"
                                else -> null
                            },
                        )
                    } else {
                        // Startup: the paced startup screen, cross-fading into the first real screen.
                        var lastStatus by remember { mutableStateOf("") }
                        if (startupStatus != null) lastStatus = startupStatus
                        Crossfade(targetState = startupStatus != null, animationSpec = tween(700), label = "startup") { starting ->
                            if (starting) {
                                StartupScreen(lastStatus)
                            } else {
                                val overVideo = active && state is UiState.Home
                                Surface(
                                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = dashboardAlpha },
                                    colors = SurfaceDefaults.colors(
                                        containerColor = if (overVideo) AmbiencePalette.Scrim.copy(alpha = 0.6f) else MaterialTheme.colorScheme.background,
                                    ),
                                ) {
                                    // Holiday shapes behind the screens, but not over a playing scene.
                                    if (!overVideo) HolidayBackdrop(Themes.active.decorations, Modifier.fillMaxSize(), captions = state is UiState.Home)
                                    CompositionLocalProvider(LocalUserActivity provides ::noteInput) {
                                        Screen(state, recent, scenes, weather, nowPlaying, spotifyAccess, stats, serverStatus, spotifyRecent)
                                    }
                                }
                            }
                        }
                    }

                    // Idle over a scene: just the video and a small now-playing caption. The quick return
                    // is an everyday thing, so there it follows the caption switch.
                    AnimatedVisibility(
                        visible = idleOverScene && (playback.spotifyCaption || !uiPrefs.returnToVideo),
                        enter = fadeIn(tween(1_500)),
                        exit = fadeOut(tween(300)),
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 40.dp),
                    ) {
                        IdleCaption(
                            sceneTitle = playback.request?.title.orEmpty(),
                            nowPlaying = nowPlaying.takeIf { spotifyAccess },
                            sleepLabel = sleepLabel,
                        )
                    }
                    // Idle with nothing playing: dim the dashboard.
                    if (dimAlpha > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))

                    if (themeDialog) {
                        CompositionLocalProvider(LocalUserActivity provides ::noteInput) {
                            ThemePickerDialog(
                                selectedId = uiPrefs.themeId,
                                seasonalOn = uiPrefs.seasonalThemes,
                                onPick = uiPrefs::setTheme,
                                onDismiss = { themeDialog = false },
                            )
                        }
                    }

                    if (signOutDialog) {
                        CompositionLocalProvider(LocalUserActivity provides ::noteInput) {
                            SignOutDialog(onSignOut = viewModel::signOut, onDismiss = { signOutDialog = false })
                        }
                    }

                    if (sleepDialog) {
                        CompositionLocalProvider(LocalUserActivity provides ::noteInput) {
                            SleepTimerDialog(
                                timer = sleepTimer,
                                spotifyTrack = spotifyAccess && nowPlaying?.hasTrack == true,
                                onDismiss = { sleepDialog = false },
                            )
                        }
                    }

                    // Debug builds: `am start -n …/.MainActivity --ez preview_startup true` holds the
                    // startup screen for 25 s, stepping through its messages (startup is too quick to look at).
                    if (BuildConfig.DEBUG && intent.getBooleanExtra("preview_startup", false)) {
                        var step by remember { mutableIntStateOf(0) }
                        LaunchedEffect(Unit) {
                            repeat(6) { delay(4_000); step++ }
                            intent.removeExtra("preview_startup")
                            step = -1
                        }
                        val previews = listOf(
                            "Waking up. Don't rush me.",
                            "Checking Plex still remembers you.",
                            "Looking for your Plex server. Probably under the couch.",
                            "Knocking on Home Server's door.",
                            "Asking Home Server what's on the shelves.",
                            "Asking Home Server what's on the shelves.",
                            "Asking Home Server what's on the shelves.",
                        )
                        if (step >= 0) StartupScreen(previews[step.coerceAtMost(previews.lastIndex)])
                    }

                    if (BuildConfig.DEBUG && Demo.preview == "signin") {
                        Surface(Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.background)) {
                            SignInScreen(Demo.signIn())
                        }
                    }

                    banner?.let {
                        BannerMessage(it.text, it.id, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp))
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Screen(
        state: UiState,
        recent: List<com.lankyjames.underscore.history.SceneUsage>,
        scenes: List<com.lankyjames.underscore.history.SavedScene>,
        weather: com.lankyjames.underscore.weather.WeatherNow?,
        nowPlaying: NowPlaying?,
        spotifyAccess: Boolean,
        stats: com.lankyjames.underscore.ui.DashboardStats?,
        serverStatus: com.lankyjames.underscore.ui.ServerStatus,
        spotifyRecent: List<com.lankyjames.underscore.history.SpotifyContext>,
    ) {
        when (state) {
            is UiState.Loading -> LoadingScreen(state)
            is UiState.SignIn -> SignInScreen(state)
            is UiState.Problem -> ProblemScreen(state) { action ->
                when (action) {
                    ProblemAction.RETRY -> viewModel.retry()
                    ProblemAction.CHANGE_SERVER -> viewModel.changeServer()
                    ProblemAction.SIGN_OUT -> signOutDialog = true
                }
            }
            is UiState.Home -> DashboardScreen(
                state = state,
                playback = playback,
                recent = recent,
                weather = weather,
                onWatch = viewModel::watch,
                onStop = viewModel::stopPlayback,
                onPlayScene = viewModel::playScene,
                onOpenLibrary = viewModel::openGrid,
                onSettings = viewModel::openSettings,
                onSleepTimer = { sleepDialog = true },
                nowPlaying = nowPlaying,
                spotifyAccess = spotifyAccess,
                scenes = scenes,
                onPlaySavedScene = viewModel::playSavedScene,
                onRenameScene = viewModel::renameScene,
                onDeleteScene = viewModel::deleteScene,
                onSaveRecent = viewModel::saveRecentAsScene,
                stats = stats,
                serverStatus = serverStatus,
                sleepLabel = sleepTimer.label(),
                spotifyRecent = spotifyRecent,
                onPlaySpotify = viewModel::playSpotifyContext,
                onSetSceneSpotify = viewModel::setSceneSpotify,
            )
            is UiState.Settings -> {
                BackHandler { viewModel.goHome() }
                SettingsScreen(
                    state = state,
                    onChangeServer = viewModel::changeServer,
                    onChangeLibrary = viewModel::changeLibrary,
                    onSearch = viewModel::searchPlaces,
                    onPickPlace = viewModel::pickPlace,
                    onClearPlace = viewModel::clearPlace,
                    spotifyAccess = spotifyAccess,
                    nowPlaying = nowPlaying,
                    captionOn = playback.spotifyCaption,
                    onToggleCaption = playback::toggleSpotifyCaption,
                    autoResume = playback.autoResume,
                    onToggleAutoResume = playback::toggleAutoResume,
                    idleMinutes = uiPrefs.idleMinutes,
                    onNextIdle = uiPrefs::nextIdleMinutes,
                    returnToVideo = uiPrefs.returnToVideo,
                    onToggleReturnToVideo = uiPrefs::toggleReturnToVideo,
                    themeName = Themes.active.name,
                    seasonalThemes = uiPrefs.seasonalThemes,
                    onOpenThemes = { themeDialog = true },
                    onToggleSeasonal = uiPrefs::toggleSeasonalThemes,
                    onSignOut = { signOutDialog = true },
                    onReportProblem = viewModel::reportProblem,
                )
            }
            is UiState.PickServer -> ServerPickerScreen(
                state = state,
                onPick = viewModel::pickServer,
                onRefresh = viewModel::refreshServers,
                onSignOut = { signOutDialog = true },
                onCancel = viewModel::cancelServerPicker,
            )
            is UiState.PickLibrary -> LibraryPickerScreen(
                state = state,
                onPick = viewModel::pickLibrary,
                onChangeServer = viewModel::changeServer,
                onCancel = viewModel::cancelLibraryPicker,
            )
            is UiState.Library -> {
                BackHandler { viewModel.goHome() }
                LibraryScreen(
                    state = state,
                    onSelect = viewModel::play,
                    onSave = viewModel::saveGridItemAsScene,
                    onChangeLibrary = viewModel::changeLibrary,
                    onPlayTest = viewModel::playTestVideo,
                )
            }
        }
    }

    /**
     * Every button press counts as activity for idle mode. While idle, the press that wakes
     * the dashboard is swallowed (down and up), so it doesn't also press whatever had focus.
     * Media and volume keys pass straight through (play/pause belongs to Spotify) and don't wake.
     */
    // Activity.dispatchKeyEvent is public platform API; AndroidX only marks its own compat
    // override restricted. Overriding it is the one hook that sees every key, focused or not.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isPassThroughKey(event.keyCode)) return super.dispatchKeyEvent(event)
        noteInput()
        if (event.action == KeyEvent.ACTION_DOWN && idle) {
            idle = false
            spentKey = event.keyCode
            Log.i("Underscore", "Idle: woken by a button press")
            DiagLog.log("idle", "idle mode off (button press)")
            return true
        }
        if (spentKey == event.keyCode) {
            // A fresh key-down means the old press's key-up never reached us: let it through.
            val newPress = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
            if (newPress || event.action == KeyEvent.ACTION_UP) spentKey = null
            if (!newPress) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun noteInput() {
        lastInputAt = SystemClock.uptimeMillis()
    }

    // An explicit list: KeyEvent.isMediaSessionKey() only exists from Android 12 (crashes on the Shield's 11).
    private fun isPassThroughKey(code: Int): Boolean = code in PASS_THROUGH_KEYS

    private companion object {
        val PASS_THROUGH_KEYS = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE,
        )
    }

    /**
     * Full-screen remote keys the overlay/error panel didn't handle (or when they're hidden):
     * Up/Down = quick ambience volume, OK = overlay. Media keys are never consumed, so
     * play/pause keeps controlling Spotify. Outside full screen, keys are left to the screens.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!viewModel.watching.value || !playback.isActive) return super.onKeyDown(keyCode, event)
        // Debug builds only: jump to 15 s before the end to test looping without waiting hours.
        if (BuildConfig.DEBUG && keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            playback.player?.takeIf { it.duration > 30_000 }?.let {
                Log.i("Underscore", "Debug: seeking to 15 s before the end (${it.duration / 1000}s) to test looping")
                it.seekTo(it.duration - 15_000)
            }
            return true
        }
        val panelOpen = playback.overlayVisible || playback.error != null
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU -> {
                if (!panelOpen) {
                    playback.overlayVisible = true
                    spentKey = keyCode // held a little long, the rest would press play/pause
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> return true
        }
        // Up/Down: quick volume while nothing is open (fires again on auto-repeat while held).
        val step = volumeStepFor(keyCode) ?: return super.onKeyDown(keyCode, event)
        if (!panelOpen) playback.setVolume(playback.volumePercent + step)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        (viewModel.watching.value && volumeStepFor(keyCode) != null) || super.onKeyUp(keyCode, event)

    private fun volumeStepFor(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> VolumeCurve.STEP_PERCENT
        KeyEvent.KEYCODE_DPAD_DOWN -> -VolumeCurve.STEP_PERCENT
        else -> null
    }

    override fun onStart() {
        super.onStart()
        noteInput() // coming back counts as activity
        uiPrefs.applyTheme() // before the first frame: the date may have changed while away
        idle = false
        SpotifyNowPlaying.start(this) // picks up access granted while the app was away
        viewModel.onAppVisible()
        playback.onAppVisible(this)
        // A scene parked for Resume waits on the dashboard, not as a still full-screen frame.
        if (playback.parked) viewModel.leaveFullScreen()
    }

    override fun onStop() {
        playback.onAppHidden(this)
        viewModel.onAppHidden()
        super.onStop()
    }

    override fun onDestroy() {
        // Back out of the dashboard = done with the app: unload the scene (it would only resume).
        if (isFinishing) playback.onScreenFinished(this)
        super.onDestroy()
    }
}
