package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.assertEquals

internal class MdbListTestScoresStorage : MdbListScoresStorage {
    val files = mutableMapOf<String, String>()
    override fun read(name: String): String? = files[name]
    var beforeWrite: (name: String) -> Unit = {}
    override fun write(name: String, value: String) {
        beforeWrite(name)
        files[name] = value
    }
    var beforeClear: (name: String) -> Unit = {}
    override fun clear(name: String) {
        beforeClear(name)
        files -= name
    }
}

/** MDBList for one account: every question costs one request of the day, whatever device sent it. */
internal class MdbListTestServer(var now: () -> Long) {
    class Question(val kind: String, val ids: List<String>, val key: String)

    val questions = mutableListOf<Question>()
    var remaining = 1_000L
    var sendsHeaders = true
    var status = 200
    var extraHeaders = emptyMap<String, String>()
    var beforeAnswer: suspend (Question) -> Unit = {}
    var score: (id: String) -> Int = { 80 }
    var body: ((Question) -> String)? = null

    fun resetSeconds(): Long = (now() / DAY + 1) * DAY / 1_000

    fun headers(): Map<String, String> = extraHeaders + if (!sendsHeaders) emptyMap() else mapOf(
        "x-ratelimit-limit" to "1000",
        "x-ratelimit-remaining" to "$remaining",
        "x-ratelimit-reset" to "${resetSeconds()}",
    )

    suspend fun answer(url: String, body: String): MdbListHttpResponse {
        val question = Question(
            url.substringAfter("mdblist.com/").substringBefore("/?"),
            Json.parseToJsonElement(body).jsonObject.getValue("ids").jsonArray.map { it.jsonPrimitive.content },
            url.substringAfter("apikey="),
        )
        questions += question
        if (remaining > 0) remaining--
        val scores = question.ids.associateWith(score)
        val headers = headers()
        beforeAnswer(question)
        val payload = this.body?.invoke(question) ?: scores.entries.joinToString(",", "[", "]") { (id, value) ->
            """{"ids":{"${question.kind.substringBefore('/')}":"$id"},"certification":"PG-13",
                "ratings":[{"source":"trakt","value":$value}]}"""
        }
        return MdbListHttpResponse(status, payload, headers)
    }

    companion object {
        const val DAY = 24 * 60 * 60_000L
    }
}

internal fun parseMdbListRatings(payload: String): List<MetaExternalRating> =
    parseMdbListTitleAnswers("[$payload]").single().ratings

internal fun parseMdbListRatingsBatch(payload: String): Map<String, List<MetaExternalRating>> =
    parseMdbListTitleAnswers(payload).mapNotNull { answer -> answer.ids["imdb"]?.let { it to answer.ratings } }.toMap()

/** The user's scores server: it answers [entry] for each title asked, or [answer] for the whole question. */
internal class MdbListTestScoresServer : MdbListServerHttp {
    class Question(val url: String, val key: String, val titles: List<String>, val opened: Boolean, val body: String)

    val questions = mutableListOf<Question>()
    var status = 200
    var upstream = "ok"
    var retryAfter: Long? = 0
    var beforeAnswer: suspend (Question) -> Unit = {}
    var entry: (title: String) -> String = { ok(it, 60) }
    var answer: ((Question) -> String)? = null

    override suspend fun post(url: String, key: String, body: String): MdbListHttpResponse {
        val content = Json.parseToJsonElement(body).jsonObject
        assertEquals(setOf("titles", "opened"), content.keys)
        val question = Question(
            url, key,
            content.getValue("titles").jsonArray.map { it.jsonPrimitive.content },
            content.getValue("opened").jsonPrimitive.boolean,
            body,
        )
        questions += question
        beforeAnswer(question)
        val payload = answer?.invoke(question)
            ?: """{"titles":[${question.titles.joinToString(transform = entry)}],"upstream":"$upstream","retry_after":$retryAfter}"""
        return MdbListHttpResponse(status, payload)
    }

    companion object {
        fun ok(title: String, score: Int, age: Long = 0, state: String = "ok", certification: String? = "PG") =
            """{"title":"$title","state":"$state","age":$age,"ratings":[{"source":"trakt","value":$score,"score":$score}],
                "certification":${certification?.let { "\"$it\"" }}}"""

        fun without(title: String, state: String) = """{"title":"$title","state":"$state"}"""
    }
}

/** One device; [restarted] is the same device after the app was closed. */
internal class MdbListTestDevice(
    private val scope: CoroutineScope,
    private val server: MdbListTestServer,
    private val clock: () -> Long,
    val storage: MdbListTestScoresStorage = MdbListTestScoresStorage(),
    var key: String? = "key-one",
    maxTitles: Int = 5_000,
    var ownServer: MdbListServer? = null,
    private val ownServerHttp: MdbListServerHttp = MdbListServerHttp { _, _, _ -> error("no scores server") },
) {
    private val harness = MdbListTestHarness()
    val quota = MdbListQuota(storage, clock)
    private val http = MdbListKeyHttp(quota) { url, body -> server.answer(url, body) }
    private val client = MdbListRatingsClient(harness.api, harness.store, http::post)
    val direct = MdbListDirectSource(client, quota, harness.store::quotaAccounts, clock)
    val serverSource = MdbListServerSource(ownServerHttp, clock)
    val store = store(listOf(serverSource, direct), maxTitles)

    fun store(sources: List<MdbListScoresSource>, maxTitles: Int = 5_000) = MdbListScoresStore(
        sources = sources,
        disk = MdbListScoresDisk(storage, maxTitles),
        scope = scope,
        access = {
            val access = MdbListScoresAccess(ownServer, key?.let { MdbListRatingsCredential.ApiKey(it) })
            access.takeIf { it.server != null || it.credential != null }
        },
        accountName = { it.accountName(harness.store::quotaAccounts) },
        nowEpochMs = clock,
    )

    /** The list of most tests; it stays open unless [showFilterBar] of it ends. */
    val bar = newBar()

    fun newBar() = MdbListScoresStore.FilterBar()

    fun request(titles: List<MdbListTitleRef>, bar: MdbListScoresStore.FilterBar = this.bar) = store.request(titles, bar)

    suspend fun showFilterBar(bar: MdbListScoresStore.FilterBar = this.bar): Nothing = store.showFilterBar(bar)

    suspend fun isRefused(server: MdbListServer) = server in serverSource.refused.first()

    fun restarted() =
        MdbListTestDevice(scope, server, clock, storage, key, ownServer = ownServer, ownServerHttp = ownServerHttp)
}

internal val MdbListScoresState.isLoading get() = lists.values.any { it.isLoading }
internal val MdbListScoresState.failed get() = lists.values.any { !it.isLoading }

/** Posters of [titles] are on the screen until the job is cancelled, or the test ends. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.showPosters(
    store: MdbListScoresStore,
    titles: List<MdbListTitleRef>,
    around: List<MdbListTitleRef> = emptyList(),
): Job = backgroundScope.launch { store.show(titles, around) }.also { runCurrent() }

internal fun imdbTitles(range: IntRange, type: String = "movie") = range.map { MdbListTitleRef("imdb", type, "tt$it") }
internal fun tmdbTitles(range: IntRange, type: String = "movie") = range.map { MdbListTitleRef("tmdb", type, "$it") }

internal fun testPreview(id: String, type: String, imdbId: String? = null, poster: String? = null, imdbRating: Float? = null) = MetaPreview(
    id = id, type = ContentType.fromString(type), rawType = type, name = "Film $id", poster = poster,
    posterShape = PosterShape.POSTER, background = null, logo = null, description = null, releaseInfo = null,
    imdbRating = imdbRating, genres = emptyList(), imdbId = imdbId,
)

internal fun testMeta(id: String, type: String, imdbId: String? = null, externalIds: TrackingExternalIds? = null) = Meta(
    id = id, type = ContentType.fromString(type), rawType = type, name = "Name", poster = null, posterShape = PosterShape.POSTER,
    background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList(),
    runtime = null, director = emptyList(), cast = emptyList(), videos = emptyList(), country = null, awards = null,
    language = null, links = emptyList(), imdbId = imdbId, externalIds = externalIds,
)

/** The app's repository with a fake MDBList, scores server, profiles and settings. */
internal class MdbListTestApp(
    scope: CoroutineScope,
    val mdbList: MdbListTestServer,
    clock: () -> Long,
    settings: MDBListSettings = MDBListSettings(enabled = true, apiKey = "key-one"),
) {
    val account = MdbListTestHarness()
    val storage = MdbListTestScoresStorage()
    val server = MdbListTestScoresServer()
    val settings = MutableStateFlow(settings)
    val profile = MutableStateFlow(1)
    val settingsDataStore = mockk<MDBListSettingsDataStore> { every { this@mockk.settings } returns this@MdbListTestApp.settings }
    private val quota = MdbListQuota(storage, clock)
    private val http = MdbListKeyHttp(quota) { url, body -> mdbList.answer(url, body) }
    val serverTitles = ServerTitleNumbers(storage, scope)
    val scores = MdbListScoresRepository(
        client = MdbListRatingsClient(account.api, account.store, http::post),
        authStore = account.store,
        quota = quota,
        settingsDataStore = settingsDataStore,
        profileManager = mockk { every { activeProfileId } returns profile },
        storage = storage,
        server = MdbListServerSource(server, clock),
        serverTitles = serverTitles,
        scope = scope,
        nowEpochMs = clock,
    )
}
