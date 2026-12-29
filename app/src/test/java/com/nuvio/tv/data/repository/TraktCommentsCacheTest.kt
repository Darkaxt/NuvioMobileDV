package com.nuvio.tv.data.repository

import com.nuvio.tv.data.remote.api.TraktApi
import com.nuvio.tv.data.remote.dto.trakt.TraktCommentDto
import com.nuvio.tv.data.repository.animereviews.testMeta
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class TraktCommentsCacheTest {
    @Test
    fun pagesOfOneTitleExpireTogether() = runTest {
        val asked = mutableListOf<Int>()
        val api = mockk<TraktApi> {
            coEvery { getShowComments(any(), any(), any(), any(), any()) } answers {
                asked += arg<Int>(3)
                Response.success(emptyList())
            }
        }
        val auth = mockk<TraktAuthService> {
            coEvery { executeAuthorizedRequest<List<TraktCommentDto>>(any()) } coAnswers {
                firstArg<suspend (String) -> Response<List<TraktCommentDto>>>().invoke("token")
            }
        }
        var now = 100 * 60_000L
        val service = TraktCommentsService(mockk(), api, auth)
        service.nowMs = { now }
        suspend fun load(vararg pages: Int): List<Int> {
            asked.clear()
            pages.forEach { service.getCommentsPage(testMeta(id = "tt0133093"), page = it) }
            return asked.toList()
        }
        assertEquals(listOf(1, 2), load(1, 2))
        now += 9 * 60_000L
        assertEquals(emptyList<Int>(), load(1, 2))
        // Page 3 does not make the first two younger.
        assertEquals(listOf(3), load(3))
        now += 60_000L + 1
        assertEquals(listOf(1, 2), load(1, 2))
        // The same when the clock is set back.
        now -= 60 * 60_000L
        assertEquals(listOf(1, 2), load(1, 2))
    }
}
