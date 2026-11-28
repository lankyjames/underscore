package com.lankyjames.underscore.plex

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Lenient: plex.tv adds fields freely and sometimes sends null for documented ones. */
internal val PlexJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

/** `POST/GET clients.plex.tv/api/v2/pins` response. `authToken` stays null until the user links. */
@Serializable
data class PlexPin(
    val id: Long,
    val code: String,
    val expiresIn: Int? = null,
    val authToken: String? = null,
    /** PNG of a QR code that opens https://www.plex.tv/link/?pin=<code> (white on transparent). */
    val qr: String? = null,
)

/** `GET plex.tv/api/v2/user`. Only display fields are kept. */
@Serializable
data class PlexUser(
    val username: String? = null,
    val title: String? = null,
    val friendlyName: String? = null,
) {
    val displayName: String?
        get() = listOf(friendlyName, title, username).firstOrNull { !it.isNullOrBlank() }
}

/**
 * One entry from `GET clients.plex.tv/api/v2/resources`. The docs don't list the fields, so
 * every one has a default and unknown fields are ignored.
 */
@Serializable
data class PlexResource(
    val name: String = "",
    val clientIdentifier: String = "",
    val provides: String = "",
    val owned: Boolean = false,
    val presence: Boolean = false,
    val sourceTitle: String? = null,
    /** Token for talking to this server. Never persisted or logged. */
    val accessToken: String? = null,
    val httpsRequired: Boolean = false,
    val connections: List<PlexConnection> = emptyList(),
) {
    val isServer: Boolean get() = provides.split(',').any { it.trim() == "server" }
}

@Serializable
data class PlexConnection(
    val protocol: String = "",
    val address: String = "",
    val port: Int = 0,
    val uri: String = "",
    val local: Boolean = false,
    val relay: Boolean = false,
    @SerialName("IPv6") val ipv6: Boolean = false,
)

@Serializable
internal data class NonceResponse(val nonce: String)

@Serializable
internal data class TokenResponse(@SerialName("auth_token") val authToken: String)

/** `GET {server}/` root, used to confirm we reached the right server with a working token. */
@Serializable
internal data class ServerRoot(@SerialName("MediaContainer") val container: Container = Container()) {
    @Serializable
    data class Container(val machineIdentifier: String? = null)
}
