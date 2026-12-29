package com.nuvio.tv.data.repository.animereviews

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidAnimeListPlatform @Inject constructor(
    @ApplicationContext context: Context,
    private val okHttpClient: OkHttpClient
) : AnimeListPlatform {
    /** Not in the backup: the list is public and comes again by itself. */
    private val directory by lazy { File(context.noBackupFilesDir, "anime-list") }

    override fun read(name: String): ByteArray? =
        file(name).let { file -> if (file.baseFile.isFile) file.readFully() else null }

    override fun write(name: String, bytes: ByteArray) {
        val file = file(name)
        file.baseFile.parentFile?.mkdirs()
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
    }

    /** OkHttp unpacks the body and refuses one that ends too early. */
    override suspend fun download(
        url: String,
        etag: String?,
        onBytes: (ByteArray, Int) -> Unit
    ): AnimeListAnswer = withContext(Dispatchers.IO) {
        val client = okHttpClient.newBuilder().cache(null).callTimeout(5, TimeUnit.MINUTES).build()
        val request = Request.Builder().url(url).apply { etag?.let { header("If-None-Match", it) } }.build()
        client.newCall(request).execute().use { response ->
            if (response.code == 200) {
                val input = checkNotNull(response.body).byteStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    check(total <= MAX_LIST_BYTES) { "The anime list is too large" }
                    onBytes(buffer, read)
                }
            }
            AnimeListAnswer(response.code, response.header("ETag"))
        }
    }

    private fun file(name: String) = AtomicFile(File(directory, name))
}

// It has 6 MB.
private const val MAX_LIST_BYTES = 64L * 1024 * 1024
