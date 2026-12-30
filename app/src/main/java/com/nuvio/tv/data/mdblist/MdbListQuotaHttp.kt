package com.nuvio.tv.data.mdblist

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Response

/** Shows every answer of an MDBList account to [quota], and asks for no ratings while it says stop. */
internal class MdbListQuotaEngine(
    private val engine: MdbListHttpEngine,
    private val quota: MdbListQuota,
) : MdbListHttpEngine {
    override suspend fun execute(request: MdbListHttpRequest): MdbListHttpResponse {
        val userId = request.limitKey.substringAfter("user:", "").toLongOrNull()
        val accounts = listOfNotNull(
            userId?.let(MdbListQuota::userAccount),
            request.accessToken?.let(MdbListQuota::tokenAccount),
        )
        if (ratingsPath.containsMatchIn(request.path)) quota.checkNotStopped(accounts)
        val askedIn = quota.generation
        val response = engine.execute(request)
        accounts.firstOrNull()?.let { quota.observe(it, response.status, askedIn, response::header) }
        return response
    }

    private companion object {
        val ratingsPath = Regex("^/(?:imdb|tmdb|tvdb|mal)/")
    }
}

/** The requests of [MdbListRatingsClient] with an API key; it sees the headers that name what is left of the day. */
internal class MdbListKeyHttp(
    private val quota: MdbListQuota,
    private val request: suspend (url: String, body: String) -> MdbListHttpResponse,
) {
    suspend fun post(url: String, body: String): MdbListHttpResponse {
        val account = MdbListQuota.keyAccount(requireNotNull(url.toHttpUrl().queryParameter("apikey")))
        quota.checkNotStopped(listOf(account))
        val askedIn = quota.generation
        val response = request(url, body)
        quota.observe(account, response.status, askedIn, response::header)
        if (response.status !in 200..299) throw MdbListApiException(response.status)
        return response
    }
}

internal enum class MdbListKeyCheck { VALID, INVALID, NOT_NOW }

/** Whether MDBList takes [apiKey]. The answer already names what is left of the day, before a poster asks with that key. */
internal suspend fun MdbListQuota.checkKey(apiKey: String, ask: suspend (String) -> Response<*>): MdbListKeyCheck =
    withContext(Dispatchers.IO) {
        val account = MdbListQuota.keyAccount(apiKey)
        if (stoppedUntil(listOf(account)) != null) return@withContext MdbListKeyCheck.NOT_NOW
        val askedIn = generation
        val response = try {
            ask(apiKey)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return@withContext MdbListKeyCheck.INVALID
        }
        observe(account, response.code(), askedIn) { response.headers()[it] }
        when {
            response.isSuccessful -> MdbListKeyCheck.VALID
            response.code() == 429 -> MdbListKeyCheck.NOT_NOW
            else -> MdbListKeyCheck.INVALID
        }
    }

private fun MdbListQuota.checkNotStopped(accounts: List<String>) {
    stoppedUntil(accounts)?.let { throw MdbListApiException(429, "rate_limited", it) }
}
