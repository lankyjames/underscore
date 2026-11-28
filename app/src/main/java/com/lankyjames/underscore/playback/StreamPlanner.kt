package com.lankyjames.underscore.playback

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import com.lankyjames.underscore.plex.PlexMetadata
import com.lankyjames.underscore.plex.PlexPart
import com.lankyjames.underscore.plex.PlexStream

/**
 * What this device can decode, from the live MediaCodecList (not a hard-coded table).
 * The Shield, for example, has no AC3/E-AC3/DTS/TrueHD decoders: it can only pass those
 * through to a receiver, which can't be mixed with Spotify.
 */
object DeviceCodecs {

    private val decoders: List<MediaCodecInfo> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    }

    fun audioMimes(): Set<String> =
        decoders.flatMap { it.supportedTypes.toList() }.filter { it.startsWith("audio/") }.toSortedSet()

    fun canDecodeAudio(plexCodec: String?): Boolean {
        val codec = plexCodec?.lowercase() ?: return false
        if (codec.startsWith("pcm") || codec == "lpcm") return true // raw PCM: ExoPlayer handles it directly
        val mime = AUDIO_MIMES[codec] ?: return false
        return decoders.any { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
    }

    fun canDecodeVideo(plexCodec: String?, width: Int?, height: Int?): Boolean {
        val mime = VIDEO_MIMES[plexCodec?.lowercase()] ?: return false
        return decoders.any { info ->
            val type = info.supportedTypes.firstOrNull { it.equals(mime, ignoreCase = true) } ?: return@any false
            val caps = runCatching { info.getCapabilitiesForType(type).videoCapabilities }.getOrNull() ?: return@any false
            width == null || height == null || width <= 0 || height <= 0 ||
                caps.isSizeSupported(width, height) || caps.isSizeSupported(height, width)
        }
    }

    /** Plex codec names → Android MIME types. */
    private val AUDIO_MIMES = mapOf(
        "aac" to "audio/mp4a-latm",
        "mp3" to "audio/mpeg",
        "mp2" to "audio/mpeg-L2",
        "opus" to "audio/opus",
        "vorbis" to "audio/vorbis",
        "flac" to "audio/flac",
        "ac3" to "audio/ac3",
        "eac3" to "audio/eac3",
        "dca" to "audio/vnd.dts",
        "dts" to "audio/vnd.dts",
        "dca-ma" to "audio/vnd.dts.hd",
        "truehd" to "audio/true-hd",
        "alac" to "audio/alac",
    )

    private val VIDEO_MIMES = mapOf(
        "h264" to "video/avc",
        "hevc" to "video/hevc",
        "h265" to "video/hevc",
        "vp9" to "video/x-vnd.on2.vp9",
        "vp8" to "video/x-vnd.on2.vp8",
        "av1" to "video/av01",
        "mpeg2video" to "video/mpeg2",
        "mpeg4" to "video/mp4v-es",
        "h263" to "video/3gpp",
    )
}

sealed interface StreamPlan {
    val reason: String

    /** Play the file as-is; its audio (or an alternative audio track) decodes to PCM here. */
    data class DirectPlay(val part: PlexPart, override val reason: String) : StreamPlan

    /** Ask Plex to copy the video and transcode only the audio to stereo AAC. */
    data class TranscodeAudio(override val reason: String) : StreamPlan

    data class Unplayable(override val reason: String) : StreamPlan
}

/**
 * Direct play when ExoPlayer can read the container, the video decodes here, and at least
 * one audio track decodes to PCM here (ExoPlayer only selects tracks the device can handle,
 * so with the PCM-only sink an undecodable AC3 track is skipped in favour of a decodable one).
 * Otherwise the Plex universal transcoder direct-streams the video and makes stereo AAC.
 */
object StreamPlanner {

    /** Containers Media3 has extractors for (Plex container names). */
    private val EXO_CONTAINERS = setOf("mkv", "webm", "mp4", "m4v", "mov", "mpegts", "ts", "avi", "flv", "ogg", "mpeg")

    fun plan(item: PlexMetadata): StreamPlan {
        val media = item.media.firstOrNull() ?: return StreamPlan.Unplayable("no media in this item")
        val part = media.parts.firstOrNull() ?: return StreamPlan.Unplayable("no file in this item")
        if (part.key.isNullOrBlank()) return StreamPlan.Unplayable("file has no stream key")

        val container = (part.container ?: media.container)?.lowercase()
        val video = part.streams.firstOrNull { it.streamType == 1 }
        val audio = part.streams.filter { it.streamType == 2 }
        val chosen = audio.firstOrNull { it.selected == true } ?: audio.firstOrNull { it.default == true } ?: audio.firstOrNull()
        val decodable = audio.filter { DeviceCodecs.canDecodeAudio(it.codec) }

        val videoCodec = video?.codec ?: media.videoCodec
        val videoOk = videoCodec == null ||
            DeviceCodecs.canDecodeVideo(videoCodec, video?.width ?: media.width, video?.height ?: media.height)

        return when {
            media.parts.size > 1 ->
                StreamPlan.TranscodeAudio("${media.parts.size}-part file; Plex joins the parts")
            container !in EXO_CONTAINERS ->
                StreamPlan.TranscodeAudio("container '$container' isn't playable here; Plex remuxes it")
            !videoOk ->
                StreamPlan.TranscodeAudio("video '$videoCodec' ${media.width}x${media.height} has no decoder here")
            audio.isEmpty() ->
                StreamPlan.DirectPlay(part, "no audio track")
            chosen != null && chosen in decodable ->
                StreamPlan.DirectPlay(part, "audio ${describe(chosen)} decodes to PCM here")
            decodable.isNotEmpty() ->
                StreamPlan.DirectPlay(
                    part,
                    "default audio ${chosen?.let { describe(it) }} can't decode here, using ${describe(decodable.first())}",
                )
            else ->
                StreamPlan.TranscodeAudio("audio ${chosen?.let { describe(it) }} can't decode to PCM here")
        }
    }

    fun describe(s: PlexStream): String =
        listOfNotNull(s.codec?.uppercase(), s.audioChannelLayout ?: s.channels?.let { "${it}ch" }).joinToString(" ")
}
