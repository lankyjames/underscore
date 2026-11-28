package com.lankyjames.underscore.plex

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException
import java.util.concurrent.TimeUnit

enum class ConnectionKind { LOCAL, REMOTE, RELAY }

/** A working route to a server. [accessToken] is kept in memory only. */
data class ServerConnection(
    val serverId: String,
    val serverName: String,
    val uri: String,
    val kind: ConnectionKind,
    val secure: Boolean,
    val accessToken: String,
)

/**
 * Picks the best reachable connection for a server, per Plex's guidance ("prefer local, relay
 * only as a last resort"). Order: local HTTPS (plex.direct), local plain HTTP by IP (for
 * routers that block plex.direct DNS), remote HTTPS, relay. Plain HTTP is never used for
 * non-local connections, so the token never crosses the internet unencrypted.
 */
class ServerConnector(baseClient: OkHttpClient, private val info: PlexClientInfo) {

    private val probeClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    private data class Candidate(val uri: String, val kind: ConnectionKind, val secure: Boolean, val rank: Int)

    /** Probes all candidates in parallel and returns the best-ranked one that works. */
    suspend fun connect(server: PlexResource, fallbackToken: String): ServerConnection? = coroutineScope {
        val token = server.accessToken ?: fallbackToken
        val candidates = candidates(server)
        Log.i(TAG, "Connecting to '${server.name}': ${candidates.size} candidate(s)")
        val probes = candidates.map { c -> c to async { probe(c, token, server.clientIdentifier) } }
        for ((candidate, result) in probes) {
            if (result.await()) {
                probes.forEach { it.second.cancel() }
                return@coroutineScope ServerConnection(
                    serverId = server.clientIdentifier,
                    serverName = server.name,
                    uri = candidate.uri,
                    kind = candidate.kind,
                    secure = candidate.secure,
                    accessToken = token,
                )
            }
        }
        null
    }

    private fun candidates(server: PlexResource): List<Candidate> {
        val out = LinkedHashMap<String, Candidate>()
        fun add(uri: String, kind: ConnectionKind, secure: Boolean, rank: Int) {
            val clean = uri.trimEnd('/')
            if (clean.isNotBlank() && clean !in out) out[clean] = Candidate(clean, kind, secure, rank)
        }
        // IPv4 before IPv6 within each rank: home routers often have flaky IPv6.
        for (c in server.connections.sortedBy { it.ipv6 }) {
            val secure = c.protocol.equals("https", ignoreCase = true)
            when {
                c.relay -> add(c.uri, ConnectionKind.RELAY, secure, 3)
                c.local -> {
                    if (secure) add(c.uri, ConnectionKind.LOCAL, true, 0)
                    else if (!server.httpsRequired) add(c.uri, ConnectionKind.LOCAL, false, 1)
                    if (secure && !server.httpsRequired && c.address.isNotBlank() && c.port > 0) {
                        val host = if (c.address.contains(':')) "[${c.address}]" else c.address
                        add("http://$host:${c.port}", ConnectionKind.LOCAL, false, 1)
                    }
                }
                secure -> add(c.uri, ConnectionKind.REMOTE, true, 2)
            }
        }
        return out.values.sortedBy { it.rank }
    }

    /**
     * Requests the server root with the token; success means reachable, authorised, and the
     * right server. Uses an async call so cancelling the coroutine aborts the socket at once.
     */
    private suspend fun probe(c: Candidate, token: String, expectedId: String): Boolean {
        val started = SystemClock.elapsedRealtime()
        val label = "${c.kind}/${if (c.secure) "https" else "http"} ${hostOf(c.uri)}"
        return try {
            val request = info.applyTo(Request.Builder().url("${c.uri}/"), token).build()
            val response = probeClient.newCall(request).await()
            withContext(Dispatchers.IO) { response.use { resp ->
                val ms = SystemClock.elapsedRealtime() - started
                if (!resp.isSuccessful) {
                    Log.i(TAG, "Probe $label -> HTTP ${resp.code} (${ms} ms)")
                    return@use false
                }
                val id = PlexJson.decodeFromString<ServerRoot>(resp.body.string()).container.machineIdentifier
                val ok = id == expectedId
                Log.i(TAG, "Probe $label -> ${if (ok) "OK" else "wrong server ($id)"} (${ms} ms)")
                ok
            } }
        } catch (e: IOException) {
            Log.i(TAG, "Probe $label -> ${e.javaClass.simpleName}: ${e.message} (${SystemClock.elapsedRealtime() - started} ms)")
            false
        } catch (e: IllegalArgumentException) {
            Log.i(TAG, "Probe $label -> bad response: ${e.message}")
            false
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, value, _ -> value.close() }
            }
        })
    }

    companion object {
        private const val TAG = "Underscore"

        fun hostOf(uri: String): String = runCatching {
            java.net.URI(uri).let { "${it.host}:${it.port}" }
        }.getOrDefault(uri)
    }
}
