package com.nuvio.app.features.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import `is`.xyz.mpv.MPV
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

// NuvioDV: what the two engines report about the playing tracks.

internal fun MPV.videoDynamicRange(): VideoDynamicRange? {
    val dolbyVisionProfile = getPropertyInt("current-tracks/video/dolby-vision-profile")
    val colorMatrix = getPropertyString("video-params/colormatrix")?.lowercase()
    val gamma = getPropertyString("video-params/gamma")?.lowercase()
    return when {
        dolbyVisionProfile != null || colorMatrix == "dolbyvision" -> VideoDynamicRange.DolbyVision
        gamma == "hlg" -> VideoDynamicRange.Hlg
        gamma == "pq" -> VideoDynamicRange.Hdr
        !gamma.isNullOrBlank() && gamma != "auto" -> VideoDynamicRange.Sdr
        else -> null
    }
}

internal fun Format.videoDynamicRange(): VideoDynamicRange? = when {
    sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> VideoDynamicRange.DolbyVision
    colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> VideoDynamicRange.Hlg
    colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> VideoDynamicRange.Hdr
    colorInfo?.colorTransfer == C.COLOR_TRANSFER_SDR -> VideoDynamicRange.Sdr
    else -> null
}

internal fun Format.toAudioTrack(index: Int, names: CustomDefaultTrackNameProvider, isSelected: Boolean): AudioTrack =
    AudioTrack(
        index = index,
        id = id ?: index.toString(),
        label = names.getTrackName(this).takeIf { it.isNotBlank() }
            ?: runBlocking { getString(Res.string.compose_player_track_number, index + 1) },
        language = language,
        isSelected = isSelected,
    )
