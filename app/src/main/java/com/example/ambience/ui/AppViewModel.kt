package com.example.ambience.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ambience.BuildConfig
import com.example.ambience.data.AppStore
import com.example.ambience.plex.DeviceKey
import com.example.ambience.plex.PlexApi
import com.example.ambience.plex.PlexClientInfo
import com.example.ambience.plex.PlexHttpException
import com.example.ambience.plex.PlexResource
import com.example.ambience.plex.ServerConnection
import com.example.ambience.plex.ServerConnector
import com.example.ambience.plex.deviceClaims
import com.example.ambience.plex.jwtExpiry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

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

    data class Home(val userName: String?, val connection: ServerConnection) : UiState
}

/**
 * Sign-in and server selection. One flow runs at a time in [flowJob]; user actions replace it.
 * Tokens are never logged: only their type and expiry.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = AppStore(app)
    private val deviceKey = DeviceKey()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<UiState>(UiState.Loading("Starting…"))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val ready = CompletableDeferred<Unit>()
    private lateinit var clientId: String
    private lateinit var api: PlexApi
    private lateinit var connector: ServerConnector

    private var flowJob: Job? = null
    private var signInPaused = false
    private var authToken: String? = null
    private var userName: String? = null
    private var servers: List<PlexResource> = emptyList()
    private var current: ServerConnection? = null

    init {
        // Setup runs outside flowJob so a user action can never cancel it half-way.
        viewModelScope.launch {
            clientId = store.clientIdentifier()
            val info = PlexClientInfo(clientId, BuildConfig.VERSION_NAME)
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
                store.setSelectedServerId(server.clientIdentifier)
                goHome(connection)
            }
        }
    }

    fun changeServer() = runFlow {
        _state.value = UiState.Loading("Finding your Plex servers…")
        val token = authToken ?: return@runFlow startup()
        if (loadServers(token)) showPicker()
    }

    fun refreshServers() = changeServer()

    fun cancelServerPicker() {
        current?.let { _state.value = UiState.Home(userName, it) }
    }

    fun signOut() = runFlow {
        Log.i(TAG, "Signing out: clearing token, server choice and device key")
        store.setAuthToken(null)
        store.setSelectedServerId(null)
        deviceKey.delete()
        authToken = null
        userName = null
        current = null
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
        if (connection != null) goHome(connection) else showPicker(error = unreachableMessage(saved))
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
        _state.value = UiState.PickServer(servers, error = error, canCancel = current != null)
    }

    private fun goHome(connection: ServerConnection) {
        current = connection
        Log.i(TAG, "Using '${connection.serverName}' via ${connection.kind} ${if (connection.secure) "https" else "http"} ${ServerConnector.hostOf(connection.uri)}")
        _state.value = UiState.Home(userName, connection)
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
