package com.nuvio.app.features.player

import android.content.Context
import android.util.Log
import com.nuvio.app.features.addons.httpGetSubtitleBytes
import com.nuvio.app.features.streams.StreamSubtitle
import `is`.xyz.mpv.MPV
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "NuvioPlayer"

/**
 * NuvioDV: the add-on subtitles of one libmpv player: which one was asked for, when it may be added,
 * and local copies of those that need their own request headers. Functions ending in `Now` run on the
 * mpv thread.
 */
internal class LibmpvAddonSubtitles(
    private val context: Context,
    private val mpv: MPV,
    private val released: AtomicBoolean,
    /** The add-on subtitles of the current file. */
    private val subtitles: () -> List<StreamSubtitle>,
    private val toMpvSource: (String) -> String,
    private val onMpvThread: (() -> Unit) -> Unit,
) {
    // The vars are touched on the mpv thread.
    private var startupAttached = false
    /** Selected before mpv opened the file (or reopened it); added after the file's startup tracks. */
    private var pendingUrl: String? = null
    private var selectedUrl: String? = null
    private var requestId = 0L
    private val downloads = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir by lazy { File(context.cacheDir, "mpv-subtitles/${System.identityHashCode(this)}") }
    /** Bumped when the files of the previous source are dropped; older downloads are discarded. */
    @Volatile
    private var currentGeneration = 0L
    /** One download per subtitle URL, shared by startup and explicit selection. */
    private val fetches = ConcurrentHashMap<String, Deferred<String?>>()
    /** Finished local copies of subtitles that need their own request headers, by original URL. */
    private val fetchedPaths = ConcurrentHashMap<String, String>()

    /** Selects the subtitle at [url] now, or once mpv has opened the file and added its own tracks. */
    fun request(url: String) {
        executeMpv {
            val request = ++requestId
            selectedUrl = url
            if (startupAttached) addRequestedNow(url, request) else pendingUrl = url
        }
    }

    /** Drops a requested subtitle: another track (or none) was chosen. */
    fun cancelRequested() {
        executeMpv {
            requestId++
            pendingUrl = null
            selectedUrl = null
        }
    }

    /**
     * While the file is (re)loading, a synced copy at [path] waits in the place of the requested
     * subtitle from [replacedUrl] and is added after the startup tracks; returns true then, and the
     * caller must not add it now.
     */
    fun queueReplacementNow(replacedUrl: String?, path: String): Boolean =
        !startupAttached && supersedeNow(replacedUrl, path)

    /**
     * mpv took the synced copy at [path] for the subtitle loaded from [replacedUrl]: a request for the
     * original that is still queued or downloading must not select it over the copy, and a reload
     * opens the copy. Not called for a copy mpv refused, so the working subtitle stays selected.
     * False when neither subtitle was requested.
     */
    fun supersedeNow(replacedUrl: String?, path: String): Boolean {
        fun String.isReplacedBy(path: String) = this == replacedUrl || isEarlierCopyOf(path)
        val selected = selectedUrl?.isReplacedBy(path) == true
        if (!selected && pendingUrl?.isReplacedBy(path) != true) return false
        requestId++
        selectedUrl = path
        pendingUrl = if (startupAttached) null else path
        return true
    }

    /**
     * True when this local file is an earlier synced copy of the same subtitle as [path]: copies are
     * named `<per-subtitle prefix>_<content hash>.<ext>` in one directory, and a selection still
     * naming an earlier one must follow the new copy.
     */
    private fun String.isEarlierCopyOf(path: String): Boolean =
        this != path && startsWith('/') &&
            substringBeforeLast('_', missingDelimiterValue = "").let { prefix ->
                prefix.isNotEmpty() && prefix == path.substringBeforeLast('_', missingDelimiterValue = "")
            }

    private fun addRequestedNow(url: String, request: Long) {
        val subtitle = subtitles().firstOrNull { it.url == url }
        addNow(url, "select", subtitle?.let { it.name ?: it.language }, subtitle?.language) {
            request == requestId
        }
    }

    /**
     * Adds [url] as an mpv subtitle. One that needs its own request headers (mpv sends only the
     * video's) is downloaded with them to a local file first, then added if [isCurrent] still holds.
     */
    private fun addNow(
        url: String,
        flag: String,
        title: String?,
        language: String?,
        isCurrent: () -> Boolean,
    ) {
        val headers = subtitles().firstOrNull { it.url == url }?.headers.orEmpty()
        val fetched = fetchedPaths[url]
        if (headers.isEmpty() || fetched != null) {
            addTrackNow(fetched ?: toMpvSource(url), flag, title, language)
            return
        }
        val generation = currentGeneration
        val fetch = fetches.getOrPut(url) {
            downloads.async { downloadSubtitle(url, headers, generation) }
        }
        downloads.launch {
            val path = fetch.await()
            executeMpv {
                if (path == null) {
                    fetches.remove(url, fetch)
                    return@executeMpv
                }
                if (generation != currentGeneration) return@executeMpv
                fetchedPaths[url] = path
                if (released.get() || !isCurrent()) return@executeMpv
                if (flag == "select") {
                    addTrackNow(path, flag, title, language)
                } else {
                    // A startup track that arrives late must not take over the selection made since.
                    val selected = mpv.getPropertyString("sid")
                    addTrackNow(path, "auto", title, language)
                    if (selected != null) mpv.setPropertyString("sid", selected)
                }
            }
        }
    }

    fun addTrackNow(source: String, flag: String, title: String?, language: String?) {
        when {
            title != null && language != null -> mpv.command("sub-add", source, flag, title, language)
            title != null -> mpv.command("sub-add", source, flag, title)
            else -> mpv.command("sub-add", source, flag)
        }
    }

    /**
     * Downloads [url] with [headers] to a uniquely named file: raw bytes (mpv detects the encoding
     * itself) unless the server declared a legacy charset, which is converted to UTF-8.
     * Null when the download failed or the files of [generation] were dropped meanwhile.
     */
    private suspend fun downloadSubtitle(url: String, headers: Map<String, String>, generation: Long): String? {
        val bytes = try {
            httpGetSubtitleBytes(url = url, headers = headers).let { download ->
                download.declaredText()?.encodeToByteArray() ?: download.bytes
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "mpv subtitle download failed: ${error.message}")
            return null
        }
        val extension = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
            .lowercase(Locale.ROOT).takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: "sub"
        var file: File? = null
        return runCatching {
            dir.mkdirs()
            // Published only after this returns, so the file is complete before mpv sees it.
            createSubtitleFile(dir, generation, extension).also { file = it }.writeBytes(bytes)
        }.fold(
            onSuccess = {
                if (generation == currentGeneration) {
                    file?.absolutePath
                } else {
                    file?.delete()
                    null
                }
            },
            onFailure = { error ->
                Log.w(TAG, "mpv subtitle file write failed: ${error.message}")
                file?.delete()
                null
            },
        )
    }

    /** The source mpv loaded [url] from: its local copy when it needed its own headers. */
    fun sourceOf(url: String): String = fetchedPaths[url] ?: toMpvSource(url)

    fun forgetNow() {
        requestId++
        pendingUrl = null
        selectedUrl = null
        dropFiles()
    }

    /** Cancels subtitle downloads and deletes their files when the player goes away. */
    fun release() = dropFiles()

    private fun dropFiles() {
        currentGeneration++
        downloads.coroutineContext.cancelChildren()
        fetches.clear()
        fetchedPaths.clear()
        runCatching { dir.deleteRecursively() }
    }

    /** The file is opened (again): loadfile drops external tracks, so the selected one is added after it. */
    fun onReloadNow() {
        startupAttached = false
        if (pendingUrl == null) pendingUrl = selectedUrl
    }

    /** mpv has opened the file: adds its own subtitles, then the one asked for meanwhile. */
    fun attachStartupNow(isCurrent: () -> Boolean) {
        subtitles().forEachIndexed { index, subtitle ->
            val flag = if (index == 0) "auto" else "cached"
            addNow(subtitle.url, flag, subtitle.name ?: subtitle.language, subtitle.language) {
                isCurrent()
            }
        }
        startupAttached = true
        pendingUrl?.let { url ->
            pendingUrl = null
            addRequestedNow(url, requestId)
        }
    }

    /** The original at [url] took its synced copy's place again. */
    fun onOriginalRestoredNow(url: String) {
        if (selectedUrl != null) selectedUrl = url
    }

    private fun executeMpv(block: () -> Unit) = onMpvThread(block)
}

/**
 * A new, uniquely named file in [dir] for a downloaded subtitle of [generation]; the prefix keeps
 * the three characters File.createTempFile requires even for generation 0.
 */
internal fun createSubtitleFile(dir: File, generation: Long, extension: String): File =
    File.createTempFile("sub-$generation-", ".$extension", dir)
