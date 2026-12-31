package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.TraktCommentReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaDetailsCommentsResultsTest {
    private val first = review(1, CommentSource.TRAKT)
    private val second = review(1, CommentSource.ANILIST)
    private val third = review(1, CommentSource.MYANIMELIST)

    @Test
    fun finalPageDeduplicatesByProviderAndRefreshesTheSelectedReview() {
        val updated = first.copy(comment = "updated")
        val state = MetaDetailsUiState(
            comments = listOf(first),
            selectedComment = first,
            isCommentsLoading = true,
            isCommentsLoadingMore = true,
            commentsError = "old error"
        ).withInitialCommentsPage(page(listOf(updated, updated, second), 1))
        assertEquals(listOf(updated, second), state.comments)
        assertEquals(updated, state.selectedComment)
        assertEquals(1, state.commentsCurrentPage)
        assertEquals(3, state.commentsPageCount)
        assertFalse(state.isCommentsLoading)
        assertFalse(state.isCommentsLoadingMore)
        assertTrue(state.shouldShowCommentsSection)
        assertNull(state.commentsError)
    }

    @Test
    fun finalLoadMoreDoesNotDuplicatePartialResultsAndAdvancesFromOriginalLastReview() {
        val partial = MetaDetailsUiState(
            comments = listOf(first, second),
            selectedComment = second,
            commentsCurrentPage = 1,
            commentsPageCount = 3,
            isCommentsLoadingMore = true
        ).withPartialComments(listOf(third, third), append = true)
        assertEquals(listOf(first, second, third), partial.comments)
        assertEquals(1, partial.commentsCurrentPage)
        assertEquals(second, partial.selectedComment)
        assertTrue(partial.isCommentsLoadingMore)
        val state = partial.withMoreCommentsPage(page(listOf(third), 2), true, second.uniqueKey, second.uniqueKey)
        assertEquals(listOf(first, second, third), state.comments)
        assertEquals(third, state.selectedComment)
        assertEquals(2, state.commentsCurrentPage)
        assertEquals(3, state.commentsPageCount)
        assertFalse(state.isCommentsLoadingMore)
    }

    @Test
    fun finalLoadMoreDoesNotOverrideSelectionChangedDuringRequest() {
        val state = MetaDetailsUiState(
            comments = listOf(first, second),
            selectedComment = first,
            commentsCurrentPage = 1,
            commentsPageCount = 3
        ).withMoreCommentsPage(page(listOf(third), 2), true, second.uniqueKey, second.uniqueKey)
        assertEquals(first, state.selectedComment)
        assertEquals(listOf(first, second, third), state.comments)
    }

    private fun review(id: Long, source: CommentSource) =
        TraktCommentReview(id = id, authorDisplayName = "reviewer", comment = "review", source = source)

    private fun page(items: List<TraktCommentReview>, currentPage: Int) =
        TraktCommentsPage(items, currentPage, 3, items.size)
}
