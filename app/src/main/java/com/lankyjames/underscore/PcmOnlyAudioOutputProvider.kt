package com.lankyjames.underscore

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioOutputProvider.FormatConfig
import androidx.media3.exoplayer.audio.AudioOutputProvider.FormatSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider

/**
 * Wraps the default AudioTrack output so that only PCM is ever accepted.
 *
 * Encoded formats (AAC, AC-3, E-AC-3, DTS...) are reported as unsupported, which forces
 * ExoPlayer to decode them to PCM with MediaCodec instead of passing them through over HDMI.
 * Offload and tunneling are stripped from every request, so the result is always a plain
 * PCM AudioTrack that Android's mixer can blend with other apps such as Spotify.
 */
@OptIn(UnstableApi::class)
class PcmOnlyAudioOutputProvider(context: Context) :
    ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {

    override fun getFormatSupport(formatConfig: FormatConfig): FormatSupport {
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW) {
            return FormatSupport.UNSUPPORTED
        }
        val delegateSupport = super.getFormatSupport(formatConfig.pcmOnly())
        // Keep the support level, but never advertise offload support.
        return FormatSupport.Builder()
            .setFormatSupportLevel(delegateSupport.supportLevel)
            .build()
    }

    override fun getOutputConfig(formatConfig: FormatConfig): OutputConfig =
        super.getOutputConfig(formatConfig.pcmOnly())

    private fun FormatConfig.pcmOnly(): FormatConfig =
        buildUpon().setEnableOffload(false).setEnableTunneling(false).build()
}
