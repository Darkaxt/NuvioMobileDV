package com.nuvio.tv.data.repository.animereviews

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val DEFAULT_MAX_RESPONSE_BYTES = 1024 * 1024

internal data class RawHttpResponse(
    val status: Int,
    val headers: Map<String, String>,
    val body: String,
    val url: String = ""
)

internal class AnimeReviewsHttpClient(
    private val okHttpClient: OkHttpClient
) {
    private val noRedirectClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String = "",
        followRedirects: Boolean = true,
        maxResponseBodyBytes: Int = DEFAULT_MAX_RESPONSE_BYTES
    ): RawHttpResponse {
        val client = if (followRedirects) okHttpClient else noRedirectClient
        val requestBuilder = Request.Builder().url(url)
        for ((name, value) in headers) {
            requestBuilder.header(name, value)
        }
        if (method.equals("POST", ignoreCase = true)) {
            val contentType = headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                ?.toMediaTypeOrNull()
            requestBuilder.post(body.toRequestBody(contentType))
        } else {
            requestBuilder.get()
        }

        val call = client.newCall(requestBuilder.build())
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { res ->
                            val headerMap = linkedMapOf<String, String>()
                            for (i in 0 until res.headers.size) {
                                headerMap[res.headers.name(i)] = res.headers.value(i)
                            }
                            val text = readBoundedBody(res, maxResponseBodyBytes)
                            if (cont.isActive) {
                                cont.resume(
                                    RawHttpResponse(
                                        status = res.code,
                                        headers = headerMap,
                                        body = text,
                                        url = res.request.url.toString()
                                    )
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) {
                            cont.resumeWithException(t)
                        }
                    }
                }
            })
        }
    }

    private fun readBoundedBody(response: Response, maxBytes: Int): String {
        val stream = response.body?.byteStream() ?: return ""
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        var truncated = false
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val remaining = maxBytes - total
                if (remaining <= 0) {
                    truncated = true
                    break
                }
                if (read > remaining) {
                    out.write(buffer, 0, remaining)
                    total += remaining
                    truncated = true
                    break
                }
                out.write(buffer, 0, read)
                total += read
            }
        }
        val text = out.toString(StandardCharsets.UTF_8.name())
        return if (truncated) text + CUT_BODY_MARK else text
    }
}
