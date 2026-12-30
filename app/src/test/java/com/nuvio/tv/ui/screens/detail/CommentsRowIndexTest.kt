package com.nuvio.tv.ui.screens.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class CommentsRowIndexTest {
    private fun index(tabs: Boolean, episodes: Boolean, people: Boolean, peopleTabs: Boolean, collection: Boolean) =
        commentsRowIndex(tabs, episodes, people, peopleTabs, collection)

    @Test
    fun `the comments come after the rows that are shown`() {
        assertEquals("film without people", 1, index(false, false, false, false, false))
        assertEquals("series", 5, index(true, true, true, true, false))
        assertEquals("one season without season tabs", 2, index(false, true, false, false, false))
        assertEquals("collection in a row of its own", 4, index(false, false, true, true, true))
        assertEquals("one group of people has no tabs", 2, index(false, false, true, false, false))
    }
}
