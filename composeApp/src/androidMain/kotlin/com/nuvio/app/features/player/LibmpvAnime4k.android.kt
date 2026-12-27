package com.nuvio.app.features.player

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.nuvio.app.features.playback.upscale.ActivePlaybackUpscale
import com.nuvio.app.features.playback.upscale.UpscaleStatus
import com.nuvio.app.features.playback.upscale.decideAnime4k
import `is`.xyz.mpv.MPV
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "NuvioPlayer"
private const val ANIME4K_STATS_INTERVAL_MS = 10_000L

/** NuvioDV: Anime4K for one libmpv player. [owner] is the key its status is published under. */
internal class LibmpvAnime4k(
    private val context: Context,
    private val owner: Any,
    private val mpv: MPV,
    private val enabled: Boolean,
    private val videoOutputName: String,
    private val released: AtomicBoolean,
    private val onMpvThread: (() -> Unit) -> Unit,
) {
    // Touched only on the mpv thread.
    private var requestedByTitle = false
    private var appliedShader: String? = null
    private var lastStatus: UpscaleStatus? = null
    // Shader the renderer disabled at runtime (compile/dispatch failure); never re-reported as Active.
    private var rejectedShader: String? = null

    /** mpv logged that the renderer disabled a user shader hook; report Failed instead of Active. */
    fun onUserShaderDisabled() {
        executeMpv {
            val shader = appliedShader ?: return@executeMpv
            if (rejectedShader == shader) return@executeMpv
            rejectedShader = shader
            reevaluateNow()
        }
    }

    fun setRequested(requested: Boolean) {
        executeMpv {
            requestedByTitle = requested
            reevaluateNow()
        }
    }

    fun reevaluate() {
        executeMpv { reevaluateNow() }
    }

    /** Picks the profile for the decoded source size and swaps `glsl-shaders` live when it changes. */
    private fun reevaluateNow() {
        val width = mpv.getPropertyInt("video-params/w")
        val height = mpv.getPropertyInt("video-params/h")
        val range = mpv.videoDynamicRange()
        val highDynamicRange = range != null && range != VideoDynamicRange.Sdr
        var status = decideAnime4k(requestedByTitle, enabled, libmpv = true, width, height, highDynamicRange)
        val shader = status.profile?.let { profile ->
            runCatching { Anime4kShaderFiles.pathFor(context, profile) }
                .onFailure { error ->
                    Log.w(TAG, "Anime4K shader install failed", error)
                    status = UpscaleStatus(
                        UpscaleStatus.Kind.Failed,
                        profile,
                        sourceWidth = width,
                        sourceHeight = height,
                        error = error.message ?: error.javaClass.simpleName,
                    )
                }
                .getOrNull()
        }
        if (shader != appliedShader) {
            // An empty list clears the shaders; mpv rebuilds the render chain without reloading the file.
            mpv.setPropertyString("glsl-shaders", shader.orEmpty())
            appliedShader = shader
        }
        if (shader != null && shader == rejectedShader && status.kind == UpscaleStatus.Kind.Active) {
            status = status.copy(kind = UpscaleStatus.Kind.Failed, error = "Renderer disabled the shader")
        }
        if (status != lastStatus) {
            lastStatus = status
            logAnime4k(
                "anime4k_status kind=${status.kind} profile=${status.profile} reason=${status.skipReason} " +
                    "src=${width}x$height vo=$videoOutputName",
            )
        }
        if (!released.get()) ActivePlaybackUpscale.publish(owner, status)
    }

    /** One logcat line with mpv's measured render cost while Anime4K is applied. */
    fun logStats() {
        executeMpv {
            val status = lastStatus ?: return@executeMpv
            if (appliedShader == null) return@executeMpv
            val passes = voPassTotalsMs(mpv.getPropertyNode("vo-passes"))
            logAnime4k(
                "anime4k_stats profile=${status.profile} src=${status.sourceWidth}x${status.sourceHeight} " +
                    "vo=$videoOutputName hwdec=${mpv.getPropertyString("hwdec-current")} " +
                    "renderAvgMs=${passes?.first?.let { "%.2f".format(it) }} " +
                    "renderPeakMs=${passes?.second?.let { "%.2f".format(it) }} " +
                    "voDrops=${mpv.getPropertyInt("frame-drop-count")} " +
                    "decoderDrops=${mpv.getPropertyInt("decoder-frame-drop-count")} " +
                    "delayed=${mpv.getPropertyInt("vo-delayed-frame-count")} " +
                    "mistimed=${mpv.getPropertyInt("mistimed-frame-count")} " +
                    "vfFps=${mpv.getPropertyDouble("estimated-vf-fps")?.let { "%.2f".format(it) }} " +
                    "containerFps=${mpv.getPropertyDouble("container-fps")?.let { "%.3f".format(it) }}",
            )
        }
    }

    private fun executeMpv(block: () -> Unit) = onMpvThread(block)
}

@Composable
internal fun LibmpvAnime4kEffects(upscale: LibmpvAnime4k?, animationUpscale: Boolean) {
    // A changed Animation choice applies to the playing stream without reloading it.
    LaunchedEffect(upscale, animationUpscale) {
        upscale?.setRequested(animationUpscale)
    }

    // Measured in-app cost while Anime4K runs (logcat only; nothing is sent anywhere).
    LaunchedEffect(upscale) {
        if (upscale == null) return@LaunchedEffect
        while (isActive) {
            delay(ANIME4K_STATS_INTERVAL_MS)
            upscale.logStats()
        }
    }
}

/** ExoPlayer has no shader stage: the panel says why an Animation title is not upscaled. */
@Composable
internal fun PublishExoPlayerUpscaleStatus(animationUpscale: Boolean, anime4kEnabled: Boolean) {
    val statusOwner = remember { Any() }
    LaunchedEffect(animationUpscale) {
        ActivePlaybackUpscale.publish(
            statusOwner,
            decideAnime4k(animationUpscale, anime4kEnabled, libmpv = false, null, null, false),
        )
    }
    DisposableEffect(statusOwner) { onDispose { ActivePlaybackUpscale.clear(statusOwner) } }
}
