package com.nuvio.tv.core.network

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.data.repository.animereviews.AnimeReviewsHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.io.InterruptedIOException

internal fun normalizeByparrAddress(input: String): String? {
    val value = input.trim().trimEnd('/').removeSuffix("/v1").trimEnd('/')
    if (!value.startsWith("https://") && !value.startsWith("http://")) return null
    if (value.any { it.isWhitespace() || it.isISOControl() || it in "?#@\\" }) return null
    val parsed = value.toHttpUrlOrNull() ?: return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
    return value
}

internal object Byparr {
    private var prefs: SharedPreferences? = null
    fun initialize(context: Context) {
        prefs = context.getSharedPreferences("nuviodv_byparr", Context.MODE_PRIVATE)
    }
    val address: String? get() = prefs?.getString("address", null)?.let(::normalizeByparrAddress)
    fun setAddress(input: String): Boolean {
        val normalized = if (input.isBlank()) null else normalizeByparrAddress(input) ?: return false
        return runCatching {
            val editor = requireNotNull(prefs).edit()
            editor.putString("address", normalized).apply()
        }.isSuccess
    }

    private val relayHttp by lazy {
        AnimeReviewsHttpClient(OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(115, TimeUnit.SECONDS)
            .callTimeout(115, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build())
    }
    val client = ByparrClient({ address }) { url, payload ->
        val response = try {
            relayHttp.request(
                method = if (payload == null) "GET" else "POST",
                url = url,
                headers = mapOf("Accept" to "application/json", "Content-Type" to "application/json"),
                body = payload.orEmpty(),
                followRedirects = false,
                maxResponseBodyBytes = 16 * 1024 * 1024,
            )
        } catch (_: InterruptedIOException) {
            throw ByparrNetworkTimeout()
        }
        PublicMetadataResponse(response.status, url, response.body)
    }
}
