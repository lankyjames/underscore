package com.lankyjames.underscore.plex

import android.os.Build
import okhttp3.Request

/**
 * The X-Plex-* headers sent on every request. The client identifier is a UUID generated once
 * per install and reused, as Plex requires; it ties this device to its Authorized Devices entry.
 */
class PlexClientInfo(val clientIdentifier: String, private val version: String) {

    fun applyTo(builder: Request.Builder, token: String? = null): Request.Builder = builder.apply {
        header("Accept", "application/json")
        header("X-Plex-Client-Identifier", clientIdentifier)
        header("X-Plex-Product", PRODUCT)
        header("X-Plex-Version", version)
        header("X-Plex-Platform", "Android")
        header("X-Plex-Platform-Version", ascii(Build.VERSION.RELEASE))
        header("X-Plex-Device", ascii(Build.MODEL))
        header("X-Plex-Model", ascii(Build.DEVICE))
        header("X-Plex-Device-Vendor", ascii(Build.MANUFACTURER))
        header("X-Plex-Device-Name", ascii("$PRODUCT (${Build.MODEL})"))
        if (token != null) header("X-Plex-Token", token)
    }

    /** OkHttp rejects non-ASCII header values; device strings are normally ASCII anyway. */
    private fun ascii(value: String): String =
        value.filter { it in ' '..'~' }.ifBlank { "unknown" }

    companion object {
        /** Shown in the user's Plex "Authorized Devices" list. Must differ from Plex's own products. */
        const val PRODUCT = "Underscore"
    }
}
