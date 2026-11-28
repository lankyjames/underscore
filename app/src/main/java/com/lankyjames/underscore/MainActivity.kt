package com.lankyjames.underscore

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.lankyjames.underscore.ui.UiState

/**
 * The app's one screen. Bottom to top: the shared ambience video (when a scene is loaded),
 * then either the current screen (dashboard, grid, settings, sign-in…) or, when watching,
 * the full-screen playback layer, then the banner.
 *
 * The dashboard is drawn over the scene with a dark wash, so the scene keeps playing behind
 * it; other screens are opaque Pine (the scene's sound carries on). Back from full screen
 * returns to whichever screen started playback; Back on the dashboard leaves the app.
 */
@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()
    private val playback by lazy { (application as AmbienceApp).playback }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AmbienceTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val watching by viewModel.watching.collectAsStateWithLifecycle()
                val banner by viewModel.banner.collectAsStateWithLifecycle()
                val recent by viewModel.recent.collectAsStateWithLifecycle()
                val weather by viewModel.weather.collectAsStateWithLifecycle()
                val scenes by viewModel.scenes.collectAsStateWithLifecycle()
                val stats by viewModel.stats.collectAsStateWithLifecycle()
                val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
                val nowPlaying by SpotifyNowPlaying.state.collectAsStateWithLifecycle()
                val spotifyAccess by SpotifyNowPlaying.access.collectAsStateWithLifecycle()
                val active = playback.isActive

                // Each screen starts with clean focus: otherwise the button that had focus on the
                // previous screen lingers as stale focus, which swallows a Back press and can
                // defeat the new screen's own initial focus (e.g. the grid's last-played card).
                val focusManager = LocalFocusManager.current
                LaunchedEffect(state::class, watching) { focusManager.clearFocus(force = true) }

                // Keep the screen on only while a scene is loaded, so the Shield can sleep otherwise.
                LaunchedEffect(active) {
                    if (active) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }

                Box(Modifier.fillMaxSize().background(if (active) Color.Black else MaterialTheme.colorScheme.background)) {
                    if (active) ContentFrame(player = playback.player, modifier = Modifier.fillMaxSize())

                    if (watching && active) {
                        PlaybackLayer(
                            playback,
                            nowPlaying,
                            spotifyAccess,
                            onLeaveFullScreen = viewModel::leaveFullScreen,
                            onSaveScene = viewModel::saveCurrentAsScene,
                        )
                    } else {
                        val overVideo = active && state is UiState.Home
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            colors = SurfaceDefaults.colors(
                                containerColor = if (overVideo) AmbiencePalette.Scrim.copy(alpha = 0.6f) else MaterialTheme.colorScheme.background,
                            ),
                        ) {
                            Screen(state, recent, scenes, weather, nowPlaying, spotifyAccess, stats, serverStatus)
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
    ) {
        when (state) {
            is UiState.Loading -> LoadingScreen(state)
            is UiState.SignIn -> SignInScreen(state)
            is UiState.Problem -> ProblemScreen(state) { action ->
                when (action) {
                    ProblemAction.RETRY -> viewModel.retry()
                    ProblemAction.CHANGE_SERVER -> viewModel.changeServer()
                    ProblemAction.SIGN_OUT -> viewModel.signOut()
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
                onSleepTimer = { viewModel.showComingLater("The sleep timer") },
                nowPlaying = nowPlaying,
                spotifyAccess = spotifyAccess,
                scenes = scenes,
                onPlaySavedScene = viewModel::playSavedScene,
                onRenameScene = viewModel::renameScene,
                onDeleteScene = viewModel::deleteScene,
                onSaveRecent = viewModel::saveRecentAsScene,
                stats = stats,
                serverStatus = serverStatus,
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
                    onSignOut = viewModel::signOut,
                )
            }
            is UiState.PickServer -> ServerPickerScreen(
                state = state,
                onPick = viewModel::pickServer,
                onRefresh = viewModel::refreshServers,
                onSignOut = viewModel::signOut,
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
                if (!panelOpen) playback.overlayVisible = true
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
        SpotifyNowPlaying.start(this) // picks up access granted while the app was away
        viewModel.onAppVisible()
        playback.onAppVisible()
    }

    override fun onStop() {
        playback.onAppHidden()
        viewModel.onAppHidden()
        super.onStop()
    }

    override fun onDestroy() {
        // Back out of the dashboard = done with the app: unload the scene (it would only resume).
        if (isFinishing) playback.stop()
        super.onDestroy()
    }
}
