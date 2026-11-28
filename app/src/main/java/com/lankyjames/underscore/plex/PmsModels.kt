package com.lankyjames.underscore.plex

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Plex Media Server JSON (Accept: application/json), field names from the PMS API spec at
 * https://developer.plex.tv/pms/ (LibrarySection, Metadata, Media, Part, Stream schemas).
 * Everything is optional with defaults: servers omit fields freely.
 */

@Serializable
internal data class SectionsResponse(@SerialName("MediaContainer") val container: Container = Container()) {
    @Serializable
    data class Container(@SerialName("Directory") val directories: List<LibrarySection> = emptyList())
}

@Serializable
data class LibrarySection(
    val key: String = "",
    val title: String = "",
    /** "movie", "show", "artist", "photo"… Only movie and show are video libraries. */
    val type: String = "",
    val agent: String? = null,
) {
    val isVideo: Boolean get() = type == "movie" || type == "show"

    /** "Other videos" libraries are movie-type with no metadata agent; their thumbs are frames, not posters. */
    val isOtherVideos: Boolean get() = type == "movie" && agent == "tv.plex.agents.none"

    /** Movie libraries with an agent have 2:3 posters; everything else here is 16:9. */
    val usesPosters: Boolean get() = type == "movie" && !isOtherVideos

    /** Metadata type number to list: movies (1), or all episodes of a show library (4). */
    val itemType: Int get() = if (type == "show") 4 else 1

    val kindLabel: String
        get() = when {
            isOtherVideos -> "Other videos"
            type == "movie" -> "Movies"
            type == "show" -> "TV shows (all episodes)"
            else -> type
        }
}

@Serializable
internal data class MetadataResponse(@SerialName("MediaContainer") val container: Container = Container()) {
    @Serializable
    data class Container(
        val size: Int? = null,
        val totalSize: Int? = null,
        val offset: Int? = null,
        @SerialName("Metadata") val metadata: List<PlexMetadata> = emptyList(),
    )
}

@Serializable
data class PlexMetadata(
    val ratingKey: String = "",
    val key: String = "",
    val type: String = "",
    val title: String = "",
    val grandparentTitle: String? = null,
    val parentIndex: Int? = null,
    val index: Int? = null,
    val year: Int? = null,
    /** Milliseconds. */
    val duration: Long? = null,
    val thumb: String? = null,
    @SerialName("Media") val media: List<PlexMedia> = emptyList(),
)

@Serializable
data class PlexMedia(
    val id: Long? = null,
    val container: String? = null,
    val videoCodec: String? = null,
    val videoResolution: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    /** kbps. */
    val bitrate: Int? = null,
    @SerialName("Part") val parts: List<PlexPart> = emptyList(),
)

@Serializable
data class PlexPart(
    val id: Long? = null,
    val key: String? = null,
    val file: String? = null,
    val size: Long? = null,
    val container: String? = null,
    /** Only in transcode decisions: "directplay", "transcode"… */
    val decision: String? = null,
    @SerialName("Stream") val streams: List<PlexStream> = emptyList(),
)

@Serializable
data class PlexStream(
    /** 1 = video, 2 = audio, 3 = subtitle. */
    val streamType: Int? = null,
    val codec: String? = null,
    val profile: String? = null,
    val channels: Int? = null,
    val audioChannelLayout: String? = null,
    val samplingRate: Int? = null,
    val bitrate: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val language: String? = null,
    val displayTitle: String? = null,
    val default: Boolean? = null,
    val selected: Boolean? = null,
    /** Only in transcode decisions: "copy" or "transcode". */
    val decision: String? = null,
)

/** `GET /video/:/transcode/universal/decision`. Codes ≥ 2000 mean the server can't play it. */
@Serializable
internal data class DecisionResponse(@SerialName("MediaContainer") val container: Container = Container()) {
    @Serializable
    data class Container(
        val generalDecisionCode: Int? = null,
        val generalDecisionText: String? = null,
        val directPlayDecisionCode: Int? = null,
        val directPlayDecisionText: String? = null,
        val transcodeDecisionCode: Int? = null,
        val transcodeDecisionText: String? = null,
        @SerialName("Metadata") val metadata: List<PlexMetadata> = emptyList(),
    )
}

/** `GET /transcode/sessions`, used only to check a session really stopped. */
@Serializable
internal data class TranscodeSessionsResponse(@SerialName("MediaContainer") val container: Container = Container()) {
    @Serializable
    data class Container(
        val size: Int? = null,
        @SerialName("TranscodeSession") val sessions: List<Session> = emptyList(),
    )

    @Serializable
    data class Session(val key: String? = null)
}
