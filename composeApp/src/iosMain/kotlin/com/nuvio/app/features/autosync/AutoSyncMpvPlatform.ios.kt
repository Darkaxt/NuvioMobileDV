package com.nuvio.app.features.autosync

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

/** Writes retimed subtitles to Caches/subtitles. */
internal object IosAutoSyncMpvPlatform : AutoSyncMpvPlatform {

    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    override suspend fun writeSubtitleFile(fileName: String, content: String): String? =
        withContext(Dispatchers.IO) {
            val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
                .firstOrNull() as? String ?: return@withContext null
            val directory = "$caches/subtitles"
            val fileManager = NSFileManager.defaultManager
            if (!fileManager.createDirectoryAtPath(directory, true, null, null)) return@withContext null
            val path = "$directory/$fileName"
            val oldest = NSDate().timeIntervalSince1970 * 1_000.0 - LIBMPV_AUTOSYNC_FILE_MAX_AGE_MS
            fileManager.contentsOfDirectoryAtPath(directory, null)
                ?.filterIsInstance<String>()
                ?.filter { it.startsWith(LIBMPV_AUTOSYNC_FILE_PREFIX) && it != fileName }
                ?.forEach { name ->
                    val stale = "$directory/$name"
                    val modified = fileManager.attributesOfItemAtPath(stale, null)?.get(NSFileModificationDate) as? NSDate
                    if (modified != null && modified.timeIntervalSince1970 * 1_000.0 < oldest) {
                        fileManager.removeItemAtPath(stale, null)
                    }
                }
            val written = NSString.create(string = content).writeToFile(path, true, NSUTF8StringEncoding, null)
            if (written) path else null
        }
}
