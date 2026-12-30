package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.poster.withCustomPosterUrl
import com.nuvio.tv.data.mdblist.testMeta
import com.nuvio.tv.data.mdblist.testPreview
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.ui.screens.detail.MetaDetailsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the actions of Home and the title page save as the picture of a title. */
class SavedPosterTest {
    private val address = "https://api.ratingposterdb.com/made-up/imdb/poster-default/{imdb_id}.jpg"
    private val generated = "https://api.ratingposterdb.com/made-up/imdb/poster-default/tt1.jpg"
    private val own = "https://pictures.example/own.jpg"
    private val preprinted = "https://api.ratingposterdb.com/of-the-addon/imdb/poster-default/tt1.jpg"

    private fun fromHome(poster: String?) = testPreview("tt1", "movie", poster = poster).withCustomPosterUrl(address)
        .also { assertEquals(generated, it.poster) }

    @Test
    fun `an action on Home saves the title's own picture or none`() {
        fun saved(poster: String?) = fromHome(poster).toLibraryEntryInput(null).poster
        assertEquals(own, saved(own))
        assertEquals(preprinted, saved(preprinted))
        assertNull(saved(null))
        // A picture found later is a real one.
        assertEquals(own, fromHome(null).copy(poster = own).toLibraryEntryInput(null).poster)
    }

    @Test
    fun `the title page saves the title's own picture or none`() {
        fun saved(poster: String?) = saveFromTitlePage(testMeta("tt1", "movie").copy(poster = poster).withCustomPosterUrl(address))
        assertEquals(own, saved(own))
        assertEquals(preprinted, saved(preprinted))
        assertNull(saved(null))
    }

    /** The view model needs most of the app; what it saves needs none of that, so it is taken without its constructor. */
    private fun saveFromTitlePage(meta: Meta): String? {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val page = unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, MetaDetailsViewModel::class.java)
        val save = MetaDetailsViewModel::class.java.getDeclaredMethod("toLibraryEntryInput", Meta::class.java).apply { isAccessible = true }
        return (save.invoke(page, meta) as LibraryEntryInput).poster
    }
}
