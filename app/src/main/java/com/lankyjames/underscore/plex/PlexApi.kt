package com.lankyjames.underscore.plex

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Non-2xx response from Plex. The message holds only method, path and status: never the query
 * string (which can carry a signed device JWT) or any token.
 */
class PlexHttpException(
    val code: Int,
    message: String,
    /** Seconds from a `Retry-After` header, when Plex sends one (e.g. with 429). */
    val retryAfterSeconds: Long? = null,
) : IOException(message)

/**
 * plex.tv endpoints, as documented in the "Authenticating with Plex" section of
 * https://developer.plex.tv/pms/ (spec v1.2.3, checked 2026-11-27). JWT flavour:
 * the PIN carries this device's public key, and the token is a 7-day JWT refreshed with a
 * nonce signed by the device key.
 */
class PlexApi(private val http: OkHttpClient, private val info: PlexClientInfo) {

    /**
     * `x-ratelimit-remaining` from the latest plex.tv response (null if absent). plex.tv
     * allows 500 requests per window (length undocumented); polling uses this to slow down.
     */
    @Volatile
    var rateLimitRemaining: Int? = null
        private set

    /** Creates a short (4-character) PIN for plex.tv/link, registering [jwk] for this device. */
    suspend fun createPin(jwk: JsonObject): PlexPin {
        val body = buildJsonObject {
            put("jwk", jwk)
            put("strong", false)
        }
        return call(Request.Builder().url("$CLIENTS/api/v2/pins").post(body.toJsonBody()))
    }

    /** Polls a PIN. Once linked, `authToken` holds the user's Plex JWT. */
    suspend fun pollPin(id: Long, deviceJwt: String): PlexPin {
        val url = "$CLIENTS/api/v2/pins/$id".toHttpUrl().newBuilder()
            .addQueryParameter("deviceJWT", deviceJwt)
            .build()
        return call(Request.Builder().url(url).get())
    }

    suspend fun nonce(): String =
        call<NonceResponse>(Request.Builder().url("$CLIENTS/api/v2/auth/nonce").get()).nonce

    /** Exchanges a nonce-bearing device JWT for a fresh 7-day Plex JWT. */
    suspend fun exchangeToken(deviceJwt: String): String {
        val body = buildJsonObject { put("jwt", deviceJwt) }
        return call<TokenResponse>(
            Request.Builder().url("$CLIENTS/api/v2/auth/token").post(body.toJsonBody()),
        ).authToken
    }

    /** 200 = token valid, 401 = invalid (discard it), 498 = JWT expired (refresh it). */
    suspend fun user(token: String): PlexUser =
        call(Request.Builder().url("$PLEX_TV/api/v2/user").get(), token)

    suspend fun resources(token: String): List<PlexResource> = call(
        Request.Builder()
            .url("$CLIENTS/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1")
            .get(),
        token,
    )

    suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) {
        http.newCall(info.applyTo(Request.Builder().url(url)).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw PlexHttpException(resp.code, "GET ${resp.request.url.encodedPath} -> ${resp.code}")
            resp.body.bytes()
        }
    }

    private suspend inline fun <reified T> call(builder: Request.Builder, token: String? = null): T =
        withContext(Dispatchers.IO) {
            val request = info.applyTo(builder, token).build()
            http.newCall(request).execute().use { resp ->
                resp.header("x-ratelimit-remaining")?.trim()?.toIntOrNull()?.let { rateLimitRemaining = it }
                val text = resp.body.string()
                if (!resp.isSuccessful) {
                    throw PlexHttpException(
                        code = resp.code,
                        message = "${request.method} ${request.url.encodedPath} -> ${resp.code}",
                        retryAfterSeconds = resp.header("Retry-After")?.trim()?.toLongOrNull(),
                    )
                }
                PlexJson.decodeFromString<T>(text)
            }
        }

    private fun JsonObject.toJsonBody() = toString().toRequestBody(JSON_MEDIA_TYPE)

    private companion object {
        const val PLEX_TV = "https://plex.tv"
        const val CLIENTS = "https://clients.plex.tv"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
