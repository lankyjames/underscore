package com.example.ambience.plex

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Calls to one Plex Media Server over the connection chosen in [ServerConnector]. */
class PmsApi(
    private val http: OkHttpClient,
    private val info: PlexClientInfo,
    val connection: ServerConnection,
) {
    data class Page(val items: List<PlexMetadata>, val totalSize: Int?)

    /** `GET /library/sections/all`, filtered to movie and show libraries. */
    suspend fun videoLibraries(): List<LibrarySection> =
        get<SectionsResponse>("/library/sections/all").container.directories.filter { it.isVideo }

    /**
     * One page of `GET /library/sections/{key}/all?type=N`, paged with the
     * X-Plex-Container-Start/Size headers. The server may page differently than asked, so the
     * caller advances by the number of items actually returned.
     */
    suspend fun itemsPage(section: LibrarySection, start: Int, size: Int): Page {
        val sort = if (section.type == "show") "" else "&sort=titleSort"
        val body = get<MetadataResponse>(
            "/library/sections/${section.key}/all?type=${section.itemType}$sort",
            "X-Plex-Container-Start" to start.toString(),
            "X-Plex-Container-Size" to size.toString(),
        ).container
        return Page(body.metadata, body.totalSize)
    }

    /** `GET /library/metadata/{ratingKey}`: full item including Media → Part → Stream. */
    suspend fun metadata(ratingKey: String): PlexMetadata? =
        get<MetadataResponse>("/library/metadata/$ratingKey").container.metadata.firstOrNull()

    private suspend inline fun <reified T> get(path: String, vararg headers: Pair<String, String>): T =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url("${connection.uri}$path")
            info.applyTo(builder, connection.accessToken)
            headers.forEach { (name, value) -> builder.header(name, value) }
            val request = builder.build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body.string()
                if (!resp.isSuccessful) {
                    throw PlexHttpException(resp.code, "GET ${request.url.encodedPath} -> ${resp.code}")
                }
                PlexJson.decodeFromString<T>(text)
            }
        }
}
