package com.example.ambience.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ambience.AmbienceApp
import com.example.ambience.BuildConfig
import com.example.ambience.data.AppStore
import com.example.ambience.plex.DeviceKey
import com.example.ambience.plex.LibrarySection
import com.example.ambience.plex.PlexApi
import com.example.ambience.plex.PlexClientInfo
import com.example.ambience.plex.PlexHttpException
import com.example.ambience.plex.PlexMetadata
import com.example.ambience.plex.PlexResource
import com.example.ambience.plex.PlexMedia
import com.example.ambience.plex.PmsApi
import com.example.ambience.plex.DecisionResponse
import com.example.ambience.playback.DeviceCodecs
import com.example.ambience.playback.PlaybackAttempt
import com.example.ambience.playback.PlaybackHolder
import com.example.ambience.playback.PlaybackRequest
import com.example.ambience.playback.StreamPlan
import com.example.ambience.playback.StreamPlanner
import com.example.ambience.plex.ServerConnection
import com.example.ambience.plex.ServerConnector
import com.example.ambience.plex.deviceClaims
import com.example.ambience.plex.jwtExpiry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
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

sealed interface UiEvent {
    data object OpenPlayer : UiEvent
}

sealed interface UiState {
    data class Loading(val message: String) : UiState

    data class SignIn(
        val code: String? = null,
        val qr: ImageBitmap? = null,
        val expiresAtMs: Long = 0,
        val status: String? = null,
    ) : UiState

    data class Problem(val title: String, val detail: String) : UiState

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
        /** Short-lived message after selecting an item; [bannerId] changes each time. */
        val banner: String? = null,
        val bannerId: Int = 0,
    ) : UiState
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

    private val _state = MutableStateFlow<UiState>(UiState.Loading("Starting…"))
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
    /** The grid as it was when a picker opened, so Back can return to it. */
    private var lastLibrary: UiState.Library? = null
    private var playJob: Job? = null

    private val _events = Channel<UiEvent>(Channel.BUFFERED)

    /** One-shot actions for the activity, such as opening the player. */
    val events: Flow<UiEvent> = _events.receiveAsFlow()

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
                if (server.clientIdentifier != current?.serverId) lastLibrary = null
                store.setSelectedServerId(server.clientIdentifier)
                openServer(connection)
            }
        }
    }

    fun changeServer() {
        rememberLibraryView()
        runFlow {
            _state.value = UiState.Loading("Finding your Plex servers…")
            val token = authToken ?: return@runFlow startup()
            if (loadServers(token)) showPicker()
        }
    }

    fun refreshServers() = changeServer()

    fun cancelServerPicker() {
        lastLibrary?.let { _state.value = it }
    }

    fun changeLibrary() {
        rememberLibraryView()
        runFlow {
            val server = pms ?: return@runFlow startup()
            _state.value = UiState.Loading("Loading libraries from ${server.connection.serverName}…")
            if (loadLibraries(server)) showLibraryPicker()
        }
    }

    fun cancelLibraryPicker() {
        lastLibrary?.let { _state.value = it }
    }

    fun pickLibrary(key: String) {
        val section = libraries.firstOrNull { it.key == key } ?: return
        runFlow {
            store.setSelectedLibraryKey(key)
            openLibrary(section)
        }
    }

    /**
     * Plays [item]: loads its full metadata, decides direct play vs audio-only transcode
     * ([StreamPlanner]), checks the server's transcode decision when needed, then opens the player.
     */
    fun play(item: PlexMetadata) {
        val server = pms ?: return
        if (playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            showBanner("Opening ${item.title}…")
            val full = try {
                server.metadata(item.ratingKey)
            } catch (e: IOException) {
                Log.w(TAG, "Fetching metadata for ${item.ratingKey} failed: ${e.message}")
                null
            }
            if (full == null) {
                showBanner("Couldn't load ${item.title} from ${server.connection.serverName}.")
                return@launch
            }
            logItem(full)
            val plan = withContext(Dispatchers.Default) { StreamPlanner.plan(full) }
            Log.i(TAG, "Plan for '${full.title}': ${plan::class.simpleName} — ${plan.reason}")
            val media = full.media.firstOrNull()
            val videoLabel = listOfNotNull(media?.videoCodec?.uppercase(), media?.videoResolution?.let { if (it.endsWith("k")) it.uppercase() else "${it}p" }).joinToString(" ")
            when (plan) {
                is StreamPlan.Unplayable -> showBanner("Can't play ${full.title}: ${plan.reason}.")
                is StreamPlan.DirectPlay -> {
                    val url = server.directPlayUrl(plan.part)
                    val headers = server.playbackHeaders()
                    openPlayer(
                        PlaybackRequest(full.title, "Direct play · $videoLabel · ${audioLabel(media)}") {
                            PlaybackAttempt(url, headers, isHls = false)
                        },
                    )
                }
                is StreamPlan.TranscodeAudio -> {
                    val firstSession = UUID.randomUUID().toString()
                    val decision = try {
                        server.transcodeDecision(full.ratingKey, firstSession)
                    } catch (e: IOException) {
                        Log.w(TAG, "Transcode decision failed: ${e.message}")
                        showBanner("${server.connection.serverName} couldn't prepare ${full.title} (${e.message}).")
                        return@launch
                    }
                    logDecision(decision)
                    if ((decision.generalDecisionCode ?: 0) >= 2000) {
                        showBanner("Plex can't convert ${full.title}: ${decision.generalDecisionText ?: "code ${decision.generalDecisionCode}"}")
                        return@launch
                    }
                    var nextSession: String? = firstSession
                    openPlayer(
                        PlaybackRequest(full.title, "Audio converted to stereo AAC by Plex · $videoLabel") {
                            // First attempt reuses the decision's session; retries start fresh ones.
                            val session = nextSession ?: UUID.randomUUID().toString()
                            nextSession = null
                            PlaybackAttempt(
                                url = server.transcodeStartUrl(full.ratingKey, session),
                                headers = server.playbackHeaders(session),
                                isHls = true,
                                onRelease = { server.stopTranscode(session) },
                            )
                        },
                    )
                }
            }
        }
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
        Log.i(TAG, "Signing out: clearing token, server choice and device key")
        store.setAuthToken(null)
        store.setSelectedServerId(null)
        deviceKey.delete()
        authToken = null
        userName = null
        current = null
        pms = null
        lastLibrary = null
        signIn()
    }

    /** Polling only runs while the app is on screen; a hidden app shouldn't churn PINs. */
    fun onAppHidden() {
        if (_state.value is UiState.SignIn) {
            flowJob?.cancel()
            signInPaused = true
        }
    }

    fun onAppVisible() {
        if (signInPaused) {
            signInPaused = false
            runFlow { signIn() }
        }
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
        _state.value = UiState.Loading("Checking your Plex sign-in…")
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
                        signIn()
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
            signIn()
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
    private suspend fun signIn() {
        while (true) {
            _state.value = UiState.SignIn(status = "Getting a code…")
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
            _state.value = UiState.SignIn(code = pin.code, expiresAtMs = expiresAt, status = "Waiting for you to enter the code…")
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
        _state.value = UiState.Loading("Finding your Plex servers…")
        if (!loadServers(token)) return
        val saved = store.selectedServerId()?.let { id -> servers.firstOrNull { it.clientIdentifier == id } }
        if (saved == null) return showPicker()
        _state.value = UiState.Loading("Connecting to ${saved.name}…")
        val connection = connector.connect(saved, token)
        if (connection != null) openServer(connection) else showPicker(error = unreachableMessage(saved))
    }

    private suspend fun loadServers(token: String): Boolean = try {
        servers = api.resources(token).filter { it.isServer }
        logServers()
        true
    } catch (e: PlexHttpException) {
        Log.w(TAG, "Listing servers failed: ${e.message}")
        if (e.code == 401) {
            discardAuth()
            signIn()
        } else {
            problem("Couldn't list your Plex servers", "plex.tv answered with HTTP ${e.code}.")
        }
        false
    } catch (e: IOException) {
        problem("Can't reach plex.tv", "Check the Shield's internet connection, then try again.")
        false
    }

    private fun showPicker(error: String? = null) {
        _state.value = UiState.PickServer(servers, error = error, canCancel = lastLibrary != null)
    }

    private suspend fun openServer(connection: ServerConnection) {
        current = connection
        Log.i(TAG, "Using '${connection.serverName}' via ${connection.kind} ${if (connection.secure) "https" else "http"} ${ServerConnector.hostOf(connection.uri)}")
        val server = PmsApi(http, clientInfo, connection)
        pms = server
        _state.value = UiState.Loading("Loading libraries from ${connection.serverName}…")
        if (!loadLibraries(server)) return
        val saved = store.selectedLibraryKey()?.let { key -> libraries.firstOrNull { it.key == key } }
        if (saved != null) openLibrary(saved) else showLibraryPicker()
    }

    private suspend fun loadLibraries(server: PmsApi): Boolean = try {
        libraries = server.videoLibraries()
        Log.i(TAG, "Video libraries: " + libraries.joinToString { "'${it.title}' (key ${it.key}, ${it.type}, ${it.agent})" })
        true
    } catch (e: PlexHttpException) {
        Log.w(TAG, "Listing libraries failed: ${e.message}")
        problem("Couldn't load libraries", "${server.connection.serverName} answered with HTTP ${e.code}.")
        false
    } catch (e: IOException) {
        Log.w(TAG, "Listing libraries failed: ${e.message}")
        problem("Can't reach ${server.connection.serverName}", "Check that the server is running, then try again.")
        false
    }

    private fun showLibraryPicker() {
        val server = pms ?: return
        _state.value = UiState.PickLibrary(
            serverName = server.connection.serverName,
            libraries = libraries,
            error = if (libraries.isEmpty()) "No movie or TV libraries were found on ${server.connection.serverName}." else null,
            canCancel = lastLibrary != null,
        )
    }

    /** Shows the grid at once and fills it page by page. */
    private suspend fun openLibrary(section: LibrarySection) {
        val server = pms ?: return
        val connection = server.connection
        val initial = UiState.Library(
            serverName = connection.serverName,
            userName = userName,
            section = section,
            thumbs = Thumbnails(connection.uri, connection.serverId, connection.accessToken),
        )
        _state.value = initial
        val items = ArrayList<PlexMetadata>()
        var total: Int? = null
        var error: String? = null
        while (true) {
            val page = try {
                server.itemsPage(section, start = items.size, size = PAGE_SIZE)
            } catch (e: IOException) {
                Log.w(TAG, "Loading '${section.title}' failed at item ${items.size}: ${e.message}")
                error = "Couldn't load ${if (items.isEmpty()) "this library" else "all items"} from ${connection.serverName}."
                break
            }
            items += page.items
            total = page.totalSize ?: total
            _state.update {
                if (it is UiState.Library && it.section.key == section.key) it.copy(items = items.toList(), totalSize = total) else it
            }
            val done = page.items.isEmpty() || (total?.let { items.size >= it } ?: (page.items.size < PAGE_SIZE))
            if (done) break
        }
        Log.i(TAG, "Library '${section.title}': ${items.size} item(s)" + (total?.let { " of $it" } ?: ""))
        logAudioCensus(section, items)
        _state.update {
            if (it is UiState.Library && it.section.key == section.key) it.copy(loading = false, error = error) else it
        }
    }

    private fun openPlayer(request: PlaybackRequest) {
        PlaybackHolder.request = request
        _state.update { if (it is UiState.Library) it.copy(banner = null) else it }
        _events.trySend(UiEvent.OpenPlayer)
    }

    private fun showBanner(text: String) {
        _state.update { if (it is UiState.Library) it.copy(banner = text, bannerId = it.bannerId + 1) else it }
    }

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

    private fun rememberLibraryView() {
        (_state.value as? UiState.Library)?.let { lastLibrary = it.copy(banner = null) }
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

    private fun problem(title: String, detail: String) {
        _state.value = UiState.Problem(title, detail)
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
        const val TAG = "Ambience"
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
    }
}

/** "12h 0m", "45m", or "?" when unknown. */
fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0) return "?"
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
}
