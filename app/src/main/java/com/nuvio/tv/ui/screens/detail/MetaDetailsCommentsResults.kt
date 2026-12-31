package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.TraktCommentReview

/** Publish available reviews without advancing pagination or completing the request. */
internal fun MetaDetailsUiState.withPartialComments(
    items: List<TraktCommentReview>,
    append: Boolean
): MetaDetailsUiState = copy(comments = (if (append) comments + items else items).distinctBy { it.uniqueKey })

/** Finalize a review page after any partial provider results have already arrived. */
internal fun MetaDetailsUiState.withInitialCommentsPage(page: TraktCommentsPage): MetaDetailsUiState =
    copy(
        comments = page.items.distinctBy { it.uniqueKey },
        commentsCurrentPage = page.currentPage,
        commentsPageCount = page.pageCount,
        isCommentsLoading = false,
        isCommentsLoadingMore = false,
        commentsError = null,
        shouldShowCommentsSection = true,
        selectedComment = selectedComment?.let { s -> page.items.firstOrNull { it.uniqueKey == s.uniqueKey } }
    )

/** Merge by provider-scoped key and advance only if the original selection has not changed. */
internal fun MetaDetailsUiState.withMoreCommentsPage(
    page: TraktCommentsPage,
    selectNextAfterLoad: Boolean,
    selectedCommentKey: String?,
    currentLastCommentKey: String?
): MetaDetailsUiState {
    val merged = (comments + page.items).distinctBy { it.uniqueKey }
    val next = merged.getOrNull(merged.indexOfFirst { it.uniqueKey == currentLastCommentKey }.takeIf { it >= 0 }?.plus(1) ?: merged.size)
    val shouldAdvance = selectNextAfterLoad &&
        selectedComment?.uniqueKey == selectedCommentKey &&
        selectedComment?.uniqueKey == currentLastCommentKey &&
        next != null
    return copy(
        comments = merged,
        commentsCurrentPage = maxOf(commentsCurrentPage, page.currentPage),
        commentsPageCount = maxOf(commentsPageCount, page.pageCount),
        isCommentsLoadingMore = false,
        commentsError = null,
        selectedComment = if (shouldAdvance) next else selectedComment
    )
}
