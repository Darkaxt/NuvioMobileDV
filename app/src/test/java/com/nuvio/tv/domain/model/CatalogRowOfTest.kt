package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogRowOfTest {
    private val shared = title("tt1")
    private val onlyB = title("tt2")
    private val a = row("a", "https://a.example", shared)
    private val b = row("b", "https://b.example", shared, onlyB)
    private val placeholder = row("c", "https://a.example", title("__placeholder_c_0"), title("tt3"))
    private val rows = listOf(a, b, placeholder)

    @Test
    fun `the focused row wins, then the add-on the poster was opened with`() {
        assertEquals(b, rows.rowOf(shared, "https://a.example", b.stableKey()))
        assertEquals(b, rows.rowOf(shared, "https://b.example", null))
        assertEquals(a, rows.rowOf(shared, "https://a.example", "a row without this title"))
    }

    @Test
    fun `a poster in a combined tab still finds the list it came from`() {
        assertEquals(b, rows.rowOf(onlyB, "https://a.example", a.stableKey()))
    }

    @Test
    fun `unknown titles and rows that are still loading have no list`() {
        assertNull(rows.rowOf(title("tt9"), "https://a.example", a.stableKey()))
        assertNull(rows.rowOf(title("tt3"), "https://a.example", null))
    }

    private fun row(id: String, url: String, vararg items: MetaPreview) = CatalogRow(
        addonId = "org.$id",
        addonName = id,
        addonBaseUrl = url,
        catalogId = id,
        catalogName = id,
        type = ContentType.SERIES,
        items = items.toList()
    )

    private fun title(id: String) = MetaPreview(
        id = id,
        type = ContentType.SERIES,
        name = id,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList()
    )
}
