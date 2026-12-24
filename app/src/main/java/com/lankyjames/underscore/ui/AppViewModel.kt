package com.lankyjames.underscore.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lankyjames.underscore.AmbienceApp
import com.lankyjames.underscore.BuildConfig
import com.lankyjames.underscore.data.AppStore
import com.lankyjames.underscore.history.SceneRef
import com.lankyjames.underscore.plex.DeviceKey
import com.lankyjames.underscore.plex.LibrarySection
import com.lankyjames.underscore.plex.PlexApi
import com.lankyjames.underscore.plex.PlexClientInfo
import com.lankyjames.underscore.plex.PlexHttpException
import com.lankyjames.underscore.plex.PlexMetadata
import com.lankyjames.underscore.plex.PlexResource
import com.lankyjames.underscore.plex.PlexMedia
import com.lankyjames.underscore.plex.PmsApi
import com.lankyjames.underscore.plex.DecisionResponse
import com.lankyjames.underscore.playback.DeviceCodecs
import com.lankyjames.underscore.playback.FailureKind
import com.lankyjames.underscore.playback.PlaybackAttempt
import com.lankyjames.underscore.playback.PrepareResult
import com.lankyjames.underscore.history.SceneUsage
import com.lankyjames.underscore.history.SavedScene
import com.lankyjames.underscore.history.SpotifyContext
import com.lankyjames.underscore.spotify.SpotifyNowPlaying
import com.lankyjames.underscore.history.Daypart
import com.lankyjames.underscore.playback.VolumeCurve
import com.lankyjames.underscore.weather.OpenMeteo
import com.lankyjames.underscore.weather.WeatherNow
import com.lankyjames.underscore.weather.WeatherPlace
import java.util.Locale
import com.lankyjames.underscore.playback.PlaybackRequest
import com.lankyjames.underscore.playback.StreamPlan
import com.lankyjames.underscore.playback.StreamPlanner
import com.lankyjames.underscore.plex.ServerConnection
import com.lankyjames.underscore.plex.ServerConnector
import com.lankyjames.underscore.plex.deviceClaims
import com.lankyjames.underscore.plex.jwtExpiry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.time.Instant
import java.util.UUID

/** A short message shown over any screen; [id] changes each time so repeats show again. */
data class Banner(val text: String, val id: Int)

sealed interface UiState {
    data class Loading(val message: String) : UiState

    data class SignIn(
        val code: String? = null,
        val qr: ImageBitmap? = null,
        val expiresAtMs: Long = 0,
        val status: String? = null,
        /** Why sign-in is needed again, e.g. the saved sign-in expired. */
        val notice: String? = null,
    ) : UiState

    data class Problem(
        val title: String,
        val detail: String,
        val actions: List<ProblemAction> = listOf(ProblemAction.RETRY, ProblemAction.SIGN_OUT),
    ) : UiState

    /** The dashboard: where the app opens. Live parts (clock, playback, weather, recent) come from elsewhere. */
    data class Home(
        val serverName: String,
        val userName: String?,
        val libraries: List<LibrarySection>,
        val thumbs: Thumbnails,
    ) : UiState

    data class Settings(
        val serverName: String,
        val userName: String?,
        val libraryTitle: String?,
        val weatherPlace: WeatherPlace?,
        val query: String = "",
        val results: List<WeatherPlace> = emptyList(),
        val searching: Boolean = false,
        val searchMessage: String? = null,
    ) : UiState

    data class PickServer(
        val servers: List<PlexResource>,
        val connectingId: String? = null,
        val error: String? = null,
        val canCancel: Boolean = false,
    ) : UiState

    data class PickLibrary(
        val serverName: String,
        val libraries: List<LibrarySection>,
        val error: String? = null,
        val canCancel: Boolean = false,
    ) : UiState

    data class Library(
        val serverName: String,
        val userName: String?,
        val section: LibrarySection,
        val thumbs: Thumbnails,
        val items: List<PlexMetadata> = emptyList(),
        val totalSize: Int? = null,
        val loading: Boolean = true,
        val error: String? = null,
        /** ratingKey of the video last played from this library; the grid focuses it. */
        val lastPlayedKey: String? = null,
    ) : UiState
}

enum class ProblemAction(val label: String) {
    RETRY("Try again"),
    CHANGE_SERVER("Choose another server"),
    SIGN_OUT("Sign out"),
}

/**
 * Builds photo-transcoder URLs for one server. The token is sent as a header by the image
 * loader and the cache key excludes it, so it never ends up in a URL or on disk.
 */
data class Thumbnails(val serverUri: String, val serverId: String, val token: String) {
    fun url(thumbPath: String, width: Int, height: Int): String =
        "$serverUri/photo/:/transcode".toHttpUrl().newBuilder()
            .addQueryParameter("url", thumbPath)
            .addQueryParameter("width", width.toString())
            .addQueryParameter("height", height.toString())
            .addQueryParameter("minSize", "1")
            .addQueryParameter("upscale", "1")
            .build()
            .toString()

    fun cacheKey(thumbPath: String, width: Int, height: Int) = "plex:$serverId:$thumbPath:${width}x$height"
}

/**
 * Sign-in, server and library selection, and the library grid. One flow runs at a time in
 * [flowJob]; user actions replace it. Tokens are never logged: only their type and expiry.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = AppStore(app)
    private val deviceKey = DeviceKey()
    private val http = (app as AmbienceApp).http

    private val _state = MutableStateFlow<UiState>(UiState.Loading("Waking up. Don't rush me."))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val ready = CompletableDeferred<Unit>()
    private lateinit var clientId: String
    private lateinit var api: PlexApi
    private lateinit var connector: ServerConnector
    private lateinit var clientInfo: PlexClientInfo

    private var flowJob: Job? = null
    private var signInPaused = false
    private var authToken: String? = null
    private var userName: String? = null
    private var servers: List<PlexResource> = emptyList()
    private var current: ServerConnection? = null
    private var pms: PmsApi? = null
    private var libraries: List<LibrarySection> = emptyList()
    /** The selected library's grid, loaded in the background so the dashboard opens at once. */
    private var library: UiState.Library? = null
    private var libraryJob: Job? = null
    private var playJob: Job? = null
    private var weatherJob: Job? = null
    private var searchJob: Job? = null

    private val playback = (app as AmbienceApp).playback
    private val history = (app as AmbienceApp).history
    private val openMeteo = OpenMeteo(http)

    private val _watching = MutableStateFlow(false)

    /** Full-screen video is showing (over whichever screen started playback). */
    val watching: StateFlow<Boolean> = _watching.asStateFlow()

    private val _banner = MutableStateFlow<Banner?>(null)
    val banner: StateFlow<Banner?> = _banner.asStateFlow()

    private val _recent = MutableStateFlow<List<SceneUsage>>(emptyList())

    /** Recently played scenes on the current server, newest first (from play history). */
    val recent: StateFlow<List<SceneUsage>> = _recent.asStateFlow()

    private val _scenes = MutableStateFlow<List<SavedScene>>(emptyList())

    /** Saved scenes on the current server, in the order they were saved. */
    val scenes: StateFlow<List<SavedScene>> = _scenes.asStateFlow()

    private val _spotifyRecent = MutableStateFlow<List<SpotifyContext>>(emptyList())

    /** Spotify playlists/albums seen playing on the Shield, newest first ("Level 1.5"). */
    val spotifyRecent: StateFlow<List<SpotifyContext>> = _spotifyRecent.asStateFlow()

    private val spotifyLibrary = (app as AmbienceApp).spotifyLibrary

    private val _stats = MutableStateFlow<DashboardStats?>(null)

    /** The dashboard's stats line (week total, most played, time-of-day suggestion). */
    val stats: StateFlow<DashboardStats?> = _stats.asStateFlow()

    private val _serverStatus = MutableStateFlow(ServerStatus.CHECKING)

    /** Whether the Plex server answered the last light check. */
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    private var serverCheckJob: Job? = null
    private var appVisible = true

    private val _weather = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = _weather.asStateFlow()

    init {
        // Setup runs outside flowJob so a user action can never cancel it half-way.
        viewModelScope.launch {
            clientId = store.clientIdentifier()
            val info = PlexClientInfo(clientId, BuildConfig.VERSION_NAME)
            clientInfo = info
            api = PlexApi(http, info)
            connector = ServerConnector(http, info)
            ready.complete(Unit)
        }
        runFlow { startup() }
        viewModelScope.launch { playback.problems.collect { handlePlayerExit(it) } }
        viewModelScope.launch { playback.historyChanged.collect { refreshRecent() } }
        viewModelScope.launch { spotifyLibrary.changed.collect { refreshSpotifyRecent() } }
        // The sleep timer stopped the video: back to the dashboard (the Shield can now sleep).
        viewModelScope.launch { (app as AmbienceApp).sleepTimer.finished.collect { _watching.value = false } }
    }

    // ---- User actions -------------------------------------------------------------------

    fun retry() = runFlow { startup() }

    fun pickServer(id: String) {
        val picker = _state.value as? UiState.PickServer ?: return
        if (picker.connectingId != null) return
        val server = servers.firstOrNull { it.clientIdentifier == id } ?: return
        runFlow {
            _state.value = picker.copy(connectingId = id, error = null)
            val connection = connector.connect(server, authToken ?: return@runFlow)
            if (connection == null) {
                _state.value = picker.copy(connectingId = null, error = unreachableMessage(server))
            } else {
                if (server.clientIdentifier != current?.serverId) {
                    library = null
                    playback.stop()
                }
                store.setSelectedServerId(server.clientIdentifier)
                openServer(connection)
            }
        }
    }

    fun changeServer() {
        runFlow {
            _state.value = UiState.Loading("Looking for your Plex server. Probably under the couch.")
            val token = authToken ?: return@runFlow startup()
            if (loadServers(token)) showPicker()
        }
    }

    fun refreshServers() = changeServer()

    fun cancelServerPicker() = goHome()

    fun changeLibrary() {
        runFlow {
            val server = pms ?: return@runFlow startup()
            _state.value = UiState.Loading("Asking ${server.connection.serverName} what's on the shelves.")
            if (loadLibraries(server)) showLibraryPicker()
        }
    }

    fun cancelLibraryPicker() = goHome()

    /** Picker choice: remember it and open its grid. */
    fun pickLibrary(key: String) {
        val section = libraries.firstOrNull { it.key == key } ?: return
        viewModelScope.launch { store.setSelectedLibraryKey(key) }
        loadLibrary(section, show = true)
    }

    /** Dashboard "Browse" card: the grid for [key] (the cached one if it's already loaded). */
    fun openGrid(key: String) {
        val cached = library
        if (cached != null && cached.section.key == key) {
            _state.value = cached
            return
        }
        pickLibrary(key)
    }

    /** The dashboard. Safe to call from any screen once a server is connected. */
    fun goHome() {
        val server = pms ?: return
        val connection = server.connection
        _state.value = UiState.Home(
            serverName = connection.serverName,
            userName = userName,
            libraries = libraries,
            thumbs = Thumbnails(connection.uri, connection.serverId, connection.accessToken),
        )
        refreshRecent()
        startWeather()
        startServerChecks()
    }

    // ---- Full-screen playback ---------------------------------------------------------------

    /** Show the loaded scene full screen (starting it again if it was parked on return). */
    fun watch() {
        playback.resumeParked()
        if (playback.isActive) _watching.value = true
    }

    /** Back from full screen: the scene keeps playing behind whichever screen started it. */
    fun leaveFullScreen() {
        _watching.value = false
        playback.overlayVisible = false
    }

    fun stopPlayback() {
        playback.stop()
        _watching.value = false
    }

    /** Dashboard Resume / Recent card: prepare [usage]'s scene and play it full screen. */
    fun playScene(usage: SceneUsage) {
        val server = pms ?: return
        val scene = usage.scene
        if (scene.serverId != server.connection.serverId) return showBanner("${scene.title} is on another server.")
        val section = libraries.firstOrNull { it.key == scene.libraryKey } ?: library?.section
            ?: return showBanner("Couldn't find the library for ${scene.title}.")
        val item = PlexMetadata(ratingKey = scene.ratingKey, title = scene.title, thumb = scene.thumb)
        val items = library?.takeIf { it.section.key == section.key && it.items.isNotEmpty() }?.items ?: listOf(item)
        startPlaying(server, section, items, item)
    }

    // ---- Saved scenes ---------------------------------------------------------------------------

    /** Dashboard Scenes row: play [scene]'s video at its volume (just the volume if it's already on). */
    fun playSavedScene(scene: SavedScene) {
        val server = pms ?: return
        val video = scene.video
        startSceneSpotify(scene)
        if (playback.request?.scene?.let { it.serverId == video.serverId && it.ratingKey == video.ratingKey } == true) {
            playback.setVolume(scene.volumePercent)
            watch()
            return
        }
        if (video.serverId != server.connection.serverId) return showBanner("${scene.name} is on another server.")
        val section = libraries.firstOrNull { it.key == video.libraryKey } ?: library?.section
            ?: return showBanner("Couldn't find the library for ${scene.name}.")
        val item = PlexMetadata(ratingKey = video.ratingKey, title = video.title, thumb = video.thumb)
        val items = library?.takeIf { it.section.key == section.key && it.items.isNotEmpty() }?.items ?: listOf(item)
        startPlaying(server, section, items, item, volumePercent = scene.volumePercent)
    }

    /** A scene's playlist (see [startSpotifyContext]). */
    private fun startSceneSpotify(scene: SavedScene) {
        val uri = scene.spotifyUri ?: return
        viewModelScope.launch { startSpotifyContext(uri, scene.spotifyName) }
    }

    /** Dashboard "Recently on Spotify" (see [startSpotifyContext]). */
    fun playSpotifyContext(context: SpotifyContext) {
        viewModelScope.launch { startSpotifyContext(context.uri, context.name) }
    }

    /**
     * Gets [uri] playing in the Shield's Spotify as far as Spotify allows: if it's what Spotify
     * already has loaded, resume it (that works); otherwise ask, check a few seconds later, and
     * if Spotify didn't switch (it ignores other apps today), say which playlist to start. Never
     * resumes a different playlist than the one asked for.
     */
    private suspend fun startSpotifyContext(uri: String, name: String?) {
        val label = name ?: "this playlist"
        val now = SpotifyNowPlaying.state.value
        if (now == null || !SpotifyNowPlaying.access.value) return showBanner("Open Spotify on the Shield to hear $label.")
        if (now.contextUri == uri) {
            if (!now.isPlaying) SpotifyNowPlaying.resume()
            return
        }
        if (!SpotifyNowPlaying.requestUri(uri)) return showBanner("Start $label in Spotify on the Shield or from your phone.")
        delay(4_000)
        if (SpotifyNowPlaying.state.value?.contextUri != uri) {
            Log.i(TAG, "Spotify didn't switch to $uri")
            showBanner("Spotify won't let other apps change the playlist. Start $label in Spotify or from your phone.")
        }
    }

    /** Scene options: give a scene the playlist playing now, or ([useCurrent] false) none. */
    fun setSceneSpotify(scene: SavedScene, useCurrent: Boolean) {
        viewModelScope.launch {
            val context = if (useCurrent) currentSpotifyContext() ?: return@launch showBanner("Spotify isn't playing a playlist right now.") else null
            runCatching { history.setSceneSpotify(scene.id, context) }
            Log.i(TAG, "Scenes: '${scene.name}' playlist ${context?.uri ?: "removed"}")
            showBanner(context?.let { "${scene.name} now plays ${it.name ?: "this playlist"}." } ?: "${scene.name} no longer starts a playlist.")
            refreshScenes()
        }
    }

    /** What Spotify is playing from right now (with name and cover), if it has a context. */
    private suspend fun currentSpotifyContext(): SpotifyContext? {
        val np = SpotifyNowPlaying.state.value?.takeIf { SpotifyNowPlaying.access.value && it.hasTrack } ?: return null
        val uri = np.contextUri ?: return null
        return runCatching { spotifyLibrary.info(uri) }.getOrNull()
    }

    /** Playback overlay "Save as scene": the playing video at the current volume. */
    fun saveCurrentAsScene() {
        val video = playback.request?.scene ?: return
        viewModelScope.launch { playback.notify(saveScene(video, playback.volumePercent)) }
    }

    /** Hold OK on a grid card: that video at the current ambience volume. */
    fun saveGridItemAsScene(item: PlexMetadata) {
        val connection = current ?: return
        val section = library?.section ?: return
        val video = SceneRef(connection.serverId, section.key, item.ratingKey, item.title, item.thumb)
        viewModelScope.launch { showBanner(saveScene(video, playback.volumePercent)) }
    }

    /** Hold OK on a Recent card. */
    fun saveRecentAsScene(usage: SceneUsage) {
        viewModelScope.launch { showBanner(saveScene(usage.scene, playback.volumePercent)) }
    }

    fun renameScene(scene: SavedScene, name: String) {
        val clean = name.trim().take(60)
        if (clean.isEmpty() || clean == scene.name) return
        viewModelScope.launch {
            runCatching { history.renameScene(scene.id, clean) }
            Log.i(TAG, "Scenes: renamed '${scene.name}' to '$clean'")
            refreshScenes()
        }
    }

    fun deleteScene(scene: SavedScene) {
        viewModelScope.launch {
            runCatching { history.deleteScene(scene.id) }
            Log.i(TAG, "Scenes: deleted '${scene.name}'")
            showBanner("Deleted ${scene.name}.")
            refreshScenes()
        }
    }

    /** Saves [video] at [volume] unless that exact pair is saved already; returns what to tell the user. */
    /**
     * Saves [video] at [volume], with the Spotify playlist playing now (if any), unless that
     * exact combination is saved already; returns what to tell the user.
     */
    private suspend fun saveScene(video: SceneRef, volume: Int): String {
        val existing = runCatching { history.savedScenes(video.serverId) }.getOrDefault(emptyList())
        val spotify = currentSpotifyContext()
        existing.firstOrNull { it.video.ratingKey == video.ratingKey && it.volumePercent == volume && it.spotifyUri == spotify?.uri }?.let {
            return "Already saved as ${it.name}."
        }
        val taken = existing.map { it.name }.toSet()
        val name = generateSequence(2) { it + 1 }.map { "${video.title} $it" }
            .let { numbered -> if (video.title !in taken) video.title else numbered.first { it !in taken } }
        return try {
            history.addScene(name, video, volume, spotify)
            Log.i(TAG, "Scenes: saved '$name' (${video.ratingKey}) at $volume%${spotify?.let { " with ${it.uri}" } ?: ""}")
            refreshScenes()
            "Saved scene: $name at ${VolumeCurve.label(volume)}" + (spotify?.let { " with ${it.name ?: "the Spotify playlist"}" } ?: "")
        } catch (e: Exception) {
            Log.w(TAG, "Scenes: save failed (${e.javaClass.simpleName})")
            "Couldn't save the scene."
        }
    }

    private suspend fun refreshScenes() {
        val serverId = current?.serverId ?: return
        _scenes.value = runCatching { history.savedScenes(serverId) }.getOrDefault(emptyList())
    }

    // ---- Settings -----------------------------------------------------------------------------

    fun openSettings() {
        val server = pms ?: return
        viewModelScope.launch {
            _state.value = UiState.Settings(
                serverName = server.connection.serverName,
                userName = userName,
                libraryTitle = library?.section?.title,
                weatherPlace = store.weatherPlace(),
            )
        }
    }

    fun searchPlaces(query: String) {
        val settings = _state.value as? UiState.Settings ?: return
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _state.value = settings.copy(query = query, results = emptyList(), searching = false, searchMessage = "Type at least two letters.")
            return
        }
        _state.value = settings.copy(query = query, searching = true, searchMessage = null)
        searchJob = viewModelScope.launch {
            val outcome = try {
                openMeteo.search(query).let { if (it.isEmpty()) emptyList<WeatherPlace>() to "No places match \"$query\"." else it to null }
            } catch (e: IOException) {
                Log.w(TAG, "Place search failed: ${e.message}")
                emptyList<WeatherPlace>() to "Couldn't reach Open-Meteo. Check the connection and try again."
            }
            _state.update {
                if (it is UiState.Settings) it.copy(results = outcome.first, searching = false, searchMessage = outcome.second) else it
            }
        }
    }

    fun pickPlace(place: WeatherPlace) {
        viewModelScope.launch {
            store.setWeatherPlace(place)
            Log.i(TAG, "Weather location set (${place.countryCode ?: "?"})")
            _state.update { if (it is UiState.Settings) it.copy(weatherPlace = place, results = emptyList(), query = "", searchMessage = null) else it }
            weatherJob?.cancel()
            weatherJob = null
            startWeather()
        }
    }

    fun clearPlace() {
        viewModelScope.launch {
            store.setWeatherPlace(null)
            weatherJob?.cancel()
            weatherJob = null
            _weather.value = null
            _state.update { if (it is UiState.Settings) it.copy(weatherPlace = null) else it }
        }
    }


    /** Plays [item] from the grid. */
    fun play(item: PlexMetadata) {
        val server = pms ?: return
        val grid = library ?: return
        startPlaying(server, grid.section, grid.items, item)
    }

    /** Prepares [item] ([prepare]) and plays it full screen; "next" walks [items]. */
    private fun startPlaying(
        server: PmsApi,
        section: LibrarySection,
        items: List<PlexMetadata>,
        item: PlexMetadata,
        volumePercent: Int? = null,
    ) {
        if (playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            showBanner("Opening ${item.title}…")
            when (val result = prepare(server, section, items, item)) {
                is PrepareResult.Ready -> {
                    volumePercent?.let(playback::setVolume) // a saved scene's level
                    openPlayer(result.request)
                }
                is PrepareResult.Failed -> when (result.kind) {
                    FailureKind.SERVER_UNREACHABLE -> serverLost()
                    FailureKind.AUTH -> authLost()
                    FailureKind.OTHER -> showBanner(result.message)
                }
            }
        }
    }

    /** Called when the player closed because of a problem this screen has to deal with. */
    private fun handlePlayerExit(problem: FailureKind) {
        _watching.value = false
        when (problem) {
            FailureKind.SERVER_UNREACHABLE -> serverLost()
            FailureKind.AUTH -> authLost()
            FailureKind.OTHER -> Unit
        }
    }

    /**
     * Gets [item] ready to play: loads its full metadata, decides direct play vs audio-only
     * transcode ([StreamPlanner]), checks the server's transcode decision when needed, and
     * remembers it as this library's last-played video. The request's "next" walks [items].
     */
    private suspend fun prepare(
        server: PmsApi,
        section: LibrarySection,
        items: List<PlexMetadata>,
        item: PlexMetadata,
    ): PrepareResult {
        val serverName = server.connection.serverName
        val full = try {
            server.metadata(item.ratingKey)
        } catch (e: PlexHttpException) {
            Log.w(TAG, "Fetching metadata for ${item.ratingKey} failed: ${e.message}")
            return httpFailure(e, "Couldn't load ${item.title}")
        } catch (e: IOException) {
            Log.w(TAG, "Fetching metadata for ${item.ratingKey} failed: ${e.message}")
            return PrepareResult.Failed("Can't reach $serverName.", FailureKind.SERVER_UNREACHABLE)
        } ?: return PrepareResult.Failed("${item.title} is no longer on $serverName.")

        logItem(full)
        val plan = withContext(Dispatchers.Default) { StreamPlanner.plan(full) }
        Log.i(TAG, "Plan for '${full.title}': ${plan::class.simpleName} — ${plan.reason}")
        val media = full.media.firstOrNull()
        val videoLabel = listOfNotNull(media?.videoCodec?.uppercase(), media?.videoResolution?.let { if (it.endsWith("k")) it.uppercase() else "${it}p" }).joinToString(" ")
        val next: suspend () -> PrepareResult = { prepareAfter(server, section, items, full.ratingKey) }
        val scene = SceneRef(server.connection.serverId, section.key, full.ratingKey, full.title, full.thumb ?: item.thumb)

        val request = when (plan) {
            is StreamPlan.Unplayable -> return PrepareResult.Failed("Can't play ${full.title}: ${plan.reason}.")
            is StreamPlan.DirectPlay -> {
                val url = server.directPlayUrl(plan.part)
                val headers = server.playbackHeaders()
                PlaybackRequest(full.title, "Direct play · $videoLabel · ${audioLabel(media)}", full.ratingKey, scene, next) {
                    PlaybackAttempt(url, headers, isHls = false)
                }
            }
            is StreamPlan.TranscodeAudio -> {
                val firstSession = UUID.randomUUID().toString()
                val decision = try {
                    server.transcodeDecision(full.ratingKey, firstSession)
                } catch (e: PlexHttpException) {
                    Log.w(TAG, "Transcode decision failed: ${e.message}")
                    return httpFailure(e, "$serverName couldn't prepare ${full.title}")
                } catch (e: IOException) {
                    Log.w(TAG, "Transcode decision failed: ${e.message}")
                    return PrepareResult.Failed("Can't reach $serverName.", FailureKind.SERVER_UNREACHABLE)
                }
                logDecision(decision)
                if ((decision.generalDecisionCode ?: 0) >= 2000) {
                    return PrepareResult.Failed("Plex can't convert ${full.title}: ${decision.generalDecisionText ?: "code ${decision.generalDecisionCode}"}")
                }
                var nextSession: String? = firstSession
                PlaybackRequest(full.title, "Audio converted to stereo AAC by Plex · $videoLabel", full.ratingKey, scene, next) {
                    // First attempt reuses the decision's session; retries start fresh ones.
                    val session = nextSession ?: UUID.randomUUID().toString()
                    nextSession = null
                    PlaybackAttempt(
                        url = server.transcodeStartUrl(full.ratingKey, session),
                        headers = server.playbackHeaders(session),
                        isHls = true,
                        onRelease = { server.stopTranscode(session) },
                    )
                }
            }
        }

        store.setLastPlayed(server.connection.serverId, section.key, full.ratingKey)
        updateLibrary(section.key) { it.copy(lastPlayedKey = full.ratingKey) }
        return PrepareResult.Ready(request)
    }

    /**
     * "Next video": the first playable item after [afterKey] in grid order, wrapping around.
     * Unplayable items are skipped (up to [MAX_NEXT_TRIES]); server or sign-in problems stop it.
     */
    private suspend fun prepareAfter(
        server: PmsApi,
        section: LibrarySection,
        items: List<PlexMetadata>,
        afterKey: String,
    ): PrepareResult {
        if (items.size < 2) return PrepareResult.Failed("This is the only video in ${section.title}.")
        val start = items.indexOfFirst { it.ratingKey == afterKey }
        var lastFailure: PrepareResult.Failed? = null
        for (step in 1..minOf(items.size - 1, MAX_NEXT_TRIES)) {
            val candidate = items[(start + step).mod(items.size)]
            if (candidate.ratingKey == afterKey) continue
            when (val result = prepare(server, section, items, candidate)) {
                is PrepareResult.Ready -> return result
                is PrepareResult.Failed -> {
                    if (result.kind != FailureKind.OTHER) return result
                    Log.i(TAG, "Next video: skipping '${candidate.title}': ${result.message}")
                    lastFailure = result
                }
            }
        }
        return lastFailure ?: PrepareResult.Failed("No other playable video in ${section.title}.")
    }

    private fun httpFailure(e: PlexHttpException, what: String): PrepareResult.Failed =
        if (e.code == 401) {
            PrepareResult.Failed("Your Plex sign-in has expired.", FailureKind.AUTH)
        } else {
            PrepareResult.Failed("$what (HTTP ${e.code}).")
        }

    /** The Phase 0 sample, kept for quick audio-mixing checks. */
    fun playTestVideo() {
        openPlayer(
            PlaybackRequest("Test video", "Sample clip · AAC stereo") {
                PlaybackAttempt(TEST_VIDEO_URL, emptyMap(), isHls = false)
            },
        )
    }

    fun signOut() = runFlow {
        Log.i(TAG, "Signing out: clearing token, server choice, and device key")
        store.setAuthToken(null)
        store.setSelectedServerId(null)
        deviceKey.delete()
        authToken = null
        userName = null
        current = null
        pms = null
        library = null
        playback.stop()
        _watching.value = false
        signIn()
    }

    /** Polling only runs while the app is on screen; a hidden app shouldn't churn PINs. */
    fun onAppHidden() {
        appVisible = false
        serverCheckJob?.cancel()
        if (_state.value is UiState.SignIn) {
            flowJob?.cancel()
            signInPaused = true
        }
    }

    fun onAppVisible() {
        appVisible = true
        if (signInPaused) {
            signInPaused = false
            runFlow { signIn() }
        }
        if (_state.value is UiState.Home) {
            refreshRecent()
            startWeather()
            startServerChecks()
        }
    }

    /** The server stopped answering: say so, and offer to reconnect or pick another server. */
    private fun serverLost() {
        runFlow { serverUnreachable(current?.serverName ?: "your Plex server", offline = false) }
    }

    /** A server or plex.tv call returned 401: refresh the sign-in, or re-link if that fails. */
    private fun authLost() {
        runFlow { reauthenticate() }
    }

    private suspend fun reauthenticate() {
        Log.i(TAG, "Plex rejected the sign-in (401); refreshing it")
        _state.value = UiState.Loading("Plex forgot who we are. Jogging its memory.")
        val token = refresh() ?: return
        afterSignIn(token)
    }

    // ---- Flows --------------------------------------------------------------------------

    private fun runFlow(block: suspend CoroutineScope.() -> Unit) {
        flowJob?.cancel()
        flowJob = viewModelScope.launch {
            ready.await()
            block()
        }
    }

    private suspend fun startup() {
        _state.value = UiState.Loading("Checking Plex still remembers you.")
        val stored = store.authToken() ?: return signIn()
        val token = validToken(stored) ?: return
        afterSignIn(token)
    }

    /**
     * Returns a working token, refreshing the JWT if it's close to expiry or expired.
     * On failure it has already moved the UI to sign-in or an error screen and returns null.
     */
    private suspend fun validToken(initial: String): String? {
        var token = initial
        jwtExpiry(token)?.let { exp ->
            if (exp - System.currentTimeMillis() / 1000 < REFRESH_AHEAD_SECONDS) {
                Log.i(TAG, "Plex JWT expires ${Instant.ofEpochSecond(exp)}; refreshing")
                token = refresh() ?: return null
            }
        }
        for (attempt in 0..1) {
            try {
                userName = api.user(token).displayName
                authToken = token
                return token
            } catch (e: PlexHttpException) {
                when {
                    e.code == 498 && attempt == 0 -> {
                        Log.i(TAG, "Plex says the token expired (498); refreshing")
                        token = refresh() ?: return null
                    }
                    e.code == 401 -> {
                        Log.i(TAG, "Plex rejected the stored token (401); signing in again")
                        discardAuth()
                        signIn(SIGN_IN_EXPIRED)
                        return null
                    }
                    else -> {
                        problem("Plex sign-in check failed", "plex.tv answered with HTTP ${e.code}. Try again in a moment.")
                        return null
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "plex.tv unreachable during token check: ${e.message}")
                problem("Can't reach plex.tv", "Check the Shield's internet connection, then try again.")
                return null
            }
        }
        return null
    }

    /** Nonce → device-signed JWT → fresh 7-day Plex JWT. Works even after expiry. */
    private suspend fun refresh(): String? = try {
        val nonce = api.nonce()
        val deviceJwt = deviceKey.signJwt(deviceClaims(clientId, nonce, scope = "username,friendly_name"))
        val fresh = api.exchangeToken(deviceJwt)
        store.setAuthToken(fresh)
        Log.i(TAG, "Plex JWT refreshed; ${describeToken(fresh)}")
        fresh
    } catch (e: PlexHttpException) {
        Log.w(TAG, "Plex token refresh failed: ${e.message}")
        if (e.code == 401 || e.code == 422) {
            discardAuth()
            signIn(SIGN_IN_EXPIRED)
        } else {
            problem("Plex sign-in refresh failed", "plex.tv answered with HTTP ${e.code}. Try again in a moment.")
        }
        null
    } catch (e: IOException) {
        Log.w(TAG, "plex.tv unreachable during refresh: ${e.message}")
        problem("Can't reach plex.tv", "Check the Shield's internet connection, then try again.")
        null
    }

    /** PIN loop: show a code, poll every few seconds, get a new PIN when it expires. */
    private suspend fun signIn(notice: String? = null) {
        while (true) {
            _state.value = UiState.SignIn(status = "Getting a code…", notice = notice)
            val pin = try {
                api.createPin(deviceKey.publicJwk())
            } catch (e: PlexHttpException) {
                Log.e(TAG, "Creating PIN failed: ${e.message}")
                if (e.code == 422) deviceKey.delete() // e.g. key already registered elsewhere; next try uses a new key
                problem("Couldn't start Plex sign-in", "plex.tv answered with HTTP ${e.code}.")
                return
            } catch (e: IOException) {
                Log.w(TAG, "plex.tv unreachable creating PIN: ${e.message}")
                problem("Can't reach plex.tv", "Check the Shield's internet connection, then try again.")
                return
            }
            val expiresAt = System.currentTimeMillis() + (pin.expiresIn ?: 900) * 1000L
            Log.i(TAG, "PIN ${pin.code} created (id ${pin.id}), expires in ${pin.expiresIn}s")
            _state.value = UiState.SignIn(code = pin.code, expiresAtMs = expiresAt, status = "Waiting for you to enter the code…", notice = notice)
            pin.qr?.let { loadQr(it, pin.code) }

            var pause = POLL_INTERVAL_MS
            var rateLimitBackoff = POLL_INTERVAL_MS
            var polls = 0
            while (System.currentTimeMillis() < expiresAt - 2_000) {
                delay(pause)
                pause = POLL_INTERVAL_MS
                val polled = try {
                    api.pollPin(pin.id, deviceKey.signJwt(deviceClaims(clientId)))
                } catch (e: PlexHttpException) {
                    when (e.code) {
                        404 -> break // PIN gone: make a new one
                        429 -> {
                            rateLimitBackoff = (rateLimitBackoff * 2).coerceAtMost(MAX_BACKOFF_MS)
                            pause = e.retryAfterSeconds?.let { it * 1000 } ?: rateLimitBackoff
                            Log.w(TAG, "PIN poll rate-limited by plex.tv (429); next try in ${pause / 1000}s")
                            setSignInStatus("Plex is busy, checking again in ${pause / 1000}s…")
                            continue
                        }
                        else -> {
                            Log.e(TAG, "PIN poll rejected: ${e.message}. If this is 422, plex.tv refused this device's RS256 signature.")
                            problem("Plex refused the sign-in", "plex.tv answered with HTTP ${e.code}. Details are in the app log.")
                            return
                        }
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "PIN poll failed: ${e.message}")
                    setSignInStatus("Connection problem, retrying…")
                    pause = 5_000
                    continue
                }
                rateLimitBackoff = POLL_INTERVAL_MS
                pause = pollInterval(api.rateLimitRemaining)
                polls++
                val token = polled.authToken
                if (token == null) {
                    if (polls % HEARTBEAT_EVERY == 0) {
                        Log.i(TAG, "PIN ${pin.code} still unlinked after $polls polls (rate limit remaining: ${api.rateLimitRemaining})")
                    }
                    setSignInStatus("Waiting for you to enter the code…")
                    continue
                }
                Log.i(TAG, "PIN linked; received ${describeToken(token)}")
                store.setAuthToken(token)
                val valid = validToken(token) ?: return
                afterSignIn(valid)
                return
            }
            Log.i(TAG, "PIN ${pin.code} expired; creating a new one")
        }
    }

    private suspend fun afterSignIn(token: String) {
        _state.value = UiState.Loading("Looking for your Plex server. Probably under the couch.")
        if (!loadServers(token)) return
        val saved = store.selectedServerId()?.let { id -> servers.firstOrNull { it.clientIdentifier == id } }
        if (saved == null) return showPicker()
        _state.value = UiState.Loading("Knocking on ${saved.name}'s door.")
        val connection = connector.connect(saved, token)
        if (connection != null) openServer(connection) else serverUnreachable(saved.name, offline = !saved.presence)
    }

    private fun serverUnreachable(name: String, offline: Boolean) {
        Log.w(TAG, "Server '$name' unreachable (plex.tv presence: ${if (offline) "offline" else "online/unknown"})")
        problem(
            title = "Can't reach $name",
            detail = (if (offline) "plex.tv reports the server as offline. " else "The Plex server isn't answering. ") +
                "Check that it's switched on and connected to the network, then try again.",
            actions = listOf(ProblemAction.RETRY, ProblemAction.CHANGE_SERVER, ProblemAction.SIGN_OUT),
        )
    }

    private suspend fun loadServers(token: String): Boolean = try {
        servers = api.resources(token).filter { it.isServer }
        logServers()
        true
    } catch (e: PlexHttpException) {
        Log.w(TAG, "Listing servers failed: ${e.message}")
        if (e.code == 401) {
            discardAuth()
            signIn(SIGN_IN_EXPIRED)
        } else {
            problem("Couldn't list your Plex servers", "plex.tv answered with HTTP ${e.code}.")
        }
        false
    } catch (e: IOException) {
        problem("Can't reach plex.tv", "Check the Shield's internet connection, then try again.")
        false
    }

    private fun showPicker(error: String? = null) {
        _state.value = UiState.PickServer(servers, error = error, canCancel = pms != null)
    }

    private suspend fun openServer(connection: ServerConnection) {
        current = connection
        Log.i(TAG, "Using '${connection.serverName}' via ${connection.kind} ${if (connection.secure) "https" else "http"} ${ServerConnector.hostOf(connection.uri)}")
        val server = PmsApi(http, clientInfo, connection)
        pms = server
        _state.value = UiState.Loading("Asking ${connection.serverName} what's on the shelves.")
        if (!loadLibraries(server)) return
        val saved = store.selectedLibraryKey()?.let { key -> libraries.firstOrNull { it.key == key } }
        if (saved != null) {
            loadLibrary(saved, show = false)
            goHome()
        } else {
            showLibraryPicker() // first run: pick one, then the grid; the dashboard opens from then on
        }
    }

    /** (Re)loads [section]'s items in the background; [show] = switch to its grid now. */
    private fun loadLibrary(section: LibrarySection, show: Boolean) {
        libraryJob?.cancel()
        libraryJob = viewModelScope.launch { openLibrary(section, show) }
    }

    /** Updates the cached grid (and the screen, if it's showing that grid). */
    private fun updateLibrary(sectionKey: String, change: (UiState.Library) -> UiState.Library) {
        val cached = library?.takeIf { it.section.key == sectionKey } ?: return
        val updated = change(cached)
        library = updated
        _state.update { if (it is UiState.Library && it.section.key == sectionKey) updated else it }
    }

    private suspend fun loadLibraries(server: PmsApi): Boolean = try {
        libraries = server.videoLibraries()
        Log.i(TAG, "Video libraries: " + libraries.joinToString { "'${it.title}' (key ${it.key}, ${it.type}, ${it.agent})" })
        true
    } catch (e: PlexHttpException) {
        Log.w(TAG, "Listing libraries failed: ${e.message}")
        if (e.code == 401) {
            reauthenticate()
        } else {
            problem("Couldn't load libraries", "${server.connection.serverName} answered with HTTP ${e.code}.")
        }
        false
    } catch (e: IOException) {
        Log.w(TAG, "Listing libraries failed: ${e.message}")
        serverUnreachable(server.connection.serverName, offline = false)
        false
    }

    private fun showLibraryPicker() {
        val server = pms ?: return
        _state.value = UiState.PickLibrary(
            serverName = server.connection.serverName,
            libraries = libraries,
            error = if (libraries.isEmpty()) "No movie or TV libraries were found on ${server.connection.serverName}." else null,
            canCancel = pms != null,
        )
    }

    /** Fills [section]'s grid page by page (shown at once when [show]). */
    private suspend fun openLibrary(section: LibrarySection, show: Boolean) {
        val server = pms ?: return
        val connection = server.connection
        val initial = UiState.Library(
            serverName = connection.serverName,
            userName = userName,
            section = section,
            thumbs = Thumbnails(connection.uri, connection.serverId, connection.accessToken),
            lastPlayedKey = store.lastPlayed(connection.serverId, section.key),
        )
        library = initial
        if (show) _state.value = initial
        val items = ArrayList<PlexMetadata>()
        var total: Int? = null
        var error: String? = null
        while (true) {
            val page = try {
                server.itemsPage(section, start = items.size, size = PAGE_SIZE)
            } catch (e: IOException) {
                Log.w(TAG, "Loading '${section.title}' failed at item ${items.size}: ${e.message}")
                if (e is PlexHttpException && e.code == 401) return reauthenticate()
                if (items.isEmpty() && e !is PlexHttpException) return serverUnreachable(connection.serverName, offline = false)
                error = "Couldn't load ${if (items.isEmpty()) "this library" else "all items"} from ${connection.serverName}."
                break
            }
            items += page.items
            total = page.totalSize ?: total
            updateLibrary(section.key) { it.copy(items = items.toList(), totalSize = total) }
            val done = page.items.isEmpty() || (total?.let { items.size >= it } ?: (page.items.size < PAGE_SIZE))
            if (done) break
        }
        Log.i(TAG, "Library '${section.title}': ${items.size} item(s)" + (total?.let { " of $it" } ?: ""))
        refreshStats() // the time-of-day fallback picks from the library's titles
        logAudioCensus(section, items)
        updateLibrary(section.key) { it.copy(loading = false, error = error) }
    }

    private fun openPlayer(request: PlaybackRequest) {
        _banner.value = null
        playback.play(request)
        _watching.value = true
    }

    /** Settings → Report a problem: drops a marker into the on-device diagnostic log. */
    fun reportProblem() {
        playback.reportProblem("Settings")
        showBanner("Marked in the diagnostic log. Thanks.")
    }

    private fun showBanner(text: String) {
        _banner.value = Banner(text, (_banner.value?.id ?: 0) + 1)
    }

    private fun refreshRecent() {
        val serverId = current?.serverId ?: return
        viewModelScope.launch {
            _recent.value = runCatching { history.recentScenes(12) }.getOrDefault(emptyList()).filter { it.scene.serverId == serverId }
            refreshScenes()
            refreshStats()
            refreshSpotifyRecent()
        }
    }

    private suspend fun refreshSpotifyRecent() {
        _spotifyRecent.value = runCatching { history.recentSpotifyContexts(12) }.getOrDefault(emptyList())
    }

    private suspend fun refreshStats() {
        val serverId = current?.serverId ?: return
        val now = System.currentTimeMillis()
        val daypart = Daypart.of(java.time.LocalTime.now().hour)
        _stats.value = runCatching {
            DashboardStats(
                weekSeconds = history.secondsThisWeek(),
                mostUsed = history.mostUsedScene(now - 30L * DAY_MS, serverId),
                suggestion = Suggestions.pick(
                    daypart,
                    habit = history.usageByDaypart(now - 60L * DAY_MS)[daypart].orEmpty().filter { it.scene.serverId == serverId },
                    library = library?.items.orEmpty(),
                ),
            )
        }.getOrNull()
    }

    /**
     * A light server check while the dashboard is on screen: `/identity` now and every
     * 5 minutes (not a constant poll), stopped when the app is hidden. The stats are
     * refreshed on the same tick, so the time-of-day suggestion follows the clock.
     */
    private fun startServerChecks() {
        if (serverCheckJob?.isActive == true || !appVisible) return
        serverCheckJob = viewModelScope.launch {
            while (true) {
                val server = pms ?: break
                if (_state.value is UiState.Home) {
                    val ok = server.ping()
                    if ((_serverStatus.value == ServerStatus.REACHABLE) != ok) {
                        Log.i(TAG, "Server check: '${server.connection.serverName}' ${if (ok) "reachable" else "not responding"}")
                    }
                    _serverStatus.value = if (ok) ServerStatus.REACHABLE else ServerStatus.UNREACHABLE
                    refreshStats()
                }
                delay(SERVER_CHECK_MS)
            }
        }
    }

    /** Loads the weather now and every 30 minutes while the app is open (no location = no calls). */
    private fun startWeather() {
        if (weatherJob?.isActive == true) return
        weatherJob = viewModelScope.launch {
            while (true) {
                val place = store.weatherPlace()
                if (place == null) {
                    _weather.value = null
                    return@launch
                }
                try {
                    _weather.value = openMeteo.current(place, fahrenheit = usesFahrenheit())
                } catch (e: IOException) {
                    Log.w(TAG, "Weather update failed: ${e.message}")
                } catch (e: kotlinx.serialization.SerializationException) {
                    Log.w(TAG, "Weather response unreadable: ${e.message}")
                }
                delay(WEATHER_REFRESH_MS)
            }
        }
    }

    private fun usesFahrenheit(): Boolean = Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")

    private fun audioLabel(media: PlexMedia?): String {
        val codec = media?.audioCodec?.uppercase() ?: return "no audio"
        return when (media.audioChannels) {
            1 -> "$codec mono"
            2 -> "$codec stereo"
            null -> codec
            else -> "$codec ${media.audioChannels}ch"
        }
    }

    private fun logDecision(d: DecisionResponse.Container) {
        Log.i(TAG, "Transcode decision: general=${d.generalDecisionCode} '${d.generalDecisionText}', directPlay=${d.directPlayDecisionCode} '${d.directPlayDecisionText}', transcode=${d.transcodeDecisionCode} '${d.transcodeDecisionText}'")
        d.metadata.firstOrNull()?.media?.firstOrNull()?.let { m ->
            Log.i(TAG, "  Output: container=${m.container} video=${m.videoCodec} ${m.videoResolution} audio=${m.audioCodec} ${m.audioChannels}ch")
            m.parts.firstOrNull()?.let { part ->
                Log.i(TAG, "  Part decision=${part.decision}")
                part.streams.filter { it.streamType == 1 || it.streamType == 2 }.forEach { s ->
                    Log.i(TAG, "    ${if (s.streamType == 1) "Video" else "Audio"} ${s.codec} ${s.channels?.let { "${it}ch " } ?: ""}-> ${s.decision}")
                }
            }
        }
    }

    /** Which audio codecs a library uses, and which need the transcoder on this device. */
    private suspend fun logAudioCensus(section: LibrarySection, items: List<PlexMetadata>) = withContext(Dispatchers.Default) {
        val counts = items.mapNotNull { it.media.firstOrNull() }
            .groupingBy { "${it.audioCodec ?: "none"} ${it.audioChannels ?: "?"}ch" }
            .eachCount().entries.sortedByDescending { it.value }
        Log.i(TAG, "Audio in '${section.title}': " + counts.joinToString { "${it.key} ×${it.value}" })
        val needTranscode = items.filter { item ->
            val codec = item.media.firstOrNull()?.audioCodec
            codec != null && !DeviceCodecs.canDecodeAudio(codec)
        }
        if (needTranscode.isNotEmpty()) {
            // Examples whose video plays here, i.e. the "copy video, convert only audio" case.
            val audioOnly = needTranscode.filter { item ->
                item.media.first().let { DeviceCodecs.canDecodeVideo(it.videoCodec, it.width, it.height) }
            }
            Log.i(TAG, "  ${needTranscode.size} need audio transcoding here (${audioOnly.size} with video that plays as-is), e.g. " +
                audioOnly.take(5).joinToString { item ->
                    val m = item.media.first()
                    val where = listOfNotNull(item.grandparentTitle, if (item.parentIndex != null && item.index != null) "S${item.parentIndex}E${item.index}" else null).joinToString(" ")
                    "'${item.title}'${if (where.isNotEmpty()) " [$where]" else ""} (${m.videoCodec} ${m.videoResolution}, ${m.audioCodec} ${m.audioChannels}ch)"
                })
        }
    }


    private fun logItem(item: PlexMetadata) {
        Log.i(TAG, "Selected '${item.title}' key=${item.key} ratingKey=${item.ratingKey} type=${item.type} duration=${formatDuration(item.duration)}")
        if (item.media.isEmpty()) Log.i(TAG, "  (no Media entries)")
        item.media.forEachIndexed { i, m ->
            Log.i(TAG, "  Media[$i] container=${m.container} video=${m.videoCodec} ${m.videoResolution} ${m.width}x${m.height} audio=${m.audioCodec} ${m.audioChannels}ch bitrate=${m.bitrate}kbps")
            m.parts.forEachIndexed { j, p ->
                Log.i(TAG, "    Part[$j] key=${p.key} container=${p.container} size=${p.size} file=${p.file}")
                p.streams.forEach { s ->
                    when (s.streamType) {
                        1 -> Log.i(TAG, "      Video: ${s.codec} ${s.profile} ${s.width}x${s.height} — ${s.displayTitle}")
                        2 -> Log.i(TAG, "      Audio: ${s.codec} ${s.channels}ch ${s.audioChannelLayout} ${s.samplingRate}Hz lang=${s.language} default=${s.default} selected=${s.selected} — ${s.displayTitle}")
                        3 -> Log.i(TAG, "      Subtitle: ${s.codec} lang=${s.language} — ${s.displayTitle}")
                    }
                }
            }
        }
    }

    private fun problem(
        title: String,
        detail: String,
        actions: List<ProblemAction> = listOf(ProblemAction.RETRY, ProblemAction.SIGN_OUT),
    ) {
        _state.value = UiState.Problem(title, detail, actions)
    }

    private fun setSignInStatus(status: String) {
        _state.update { if (it is UiState.SignIn) it.copy(status = status) else it }
    }

    private suspend fun discardAuth() {
        store.setAuthToken(null)
        authToken = null
    }

    private fun loadQr(url: String, code: String) {
        viewModelScope.launch {
            val bitmap = try {
                api.download(url).let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
            } catch (e: IOException) {
                Log.w(TAG, "QR image download failed: ${e.message}")
                null
            } ?: return@launch
            _state.update { if (it is UiState.SignIn && it.code == code) it.copy(qr = bitmap) else it }
        }
    }

    /** Normal pace, slowing as plex.tv's remaining request budget runs low. */
    private fun pollInterval(remaining: Int?): Long = when {
        remaining == null || remaining > 200 -> POLL_INTERVAL_MS
        remaining > 50 -> 10_000L
        else -> 30_000L
    }

    private fun unreachableMessage(server: PlexResource) =
        "Couldn't reach ${server.name} on any of its addresses. Is it running?"

    private fun logServers() {
        Log.i(TAG, "Found ${servers.size} server(s)")
        servers.forEach { s ->
            val routes = s.connections.joinToString { c ->
                val kind = when { c.relay -> "relay"; c.local -> "local"; else -> "remote" }
                "$kind/${c.protocol}/${ServerConnector.hostOf(c.uri)}"
            }
            Log.i(TAG, "  '${s.name}' owned=${s.owned} online=${s.presence} httpsRequired=${s.httpsRequired} hasToken=${s.accessToken != null} [$routes]")
        }
    }

    private fun describeToken(token: String): String =
        jwtExpiry(token)?.let { "JWT expiring ${Instant.ofEpochSecond(it)}" } ?: "non-JWT (legacy) token"

    private companion object {
        const val TAG = "Underscore"
        const val SERVER_CHECK_MS = 5 * 60_000L
        const val DAY_MS = 24 * 3600_000L
        const val PAGE_SIZE = 100
        const val TEST_VIDEO_URL = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
        /**
         * Plex's docs suggest 1 s, but that tripped plex.tv's rate limit (429, 500 requests per
         * undocumented window) within minutes, so the app missed the link. See [pollInterval].
         */
        const val POLL_INTERVAL_MS = 3_000L
        const val MAX_BACKOFF_MS = 60_000L
        /** Log a "still waiting" line every ~30 s of polling. */
        const val HEARTBEAT_EVERY = 10
        /** Refresh when less than 2 days of the 7-day JWT remain. */
        const val REFRESH_AHEAD_SECONDS = 2 * 24 * 3600L
        /** "Next video" gives up after skipping this many unplayable items in a row. */
        const val MAX_NEXT_TRIES = 10
        const val WEATHER_REFRESH_MS = 30 * 60 * 1000L
        const val SIGN_IN_EXPIRED = "Your Plex sign-in has expired or was revoked. Link this device again to keep watching."
    }
}

/** "12h 0m", "45m", or "?" when unknown. */
fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0) return "?"
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
}
