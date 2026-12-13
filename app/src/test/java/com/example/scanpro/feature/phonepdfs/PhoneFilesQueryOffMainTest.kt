package com.example.scanpro.feature.phonepdfs

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R102: a typed query is applied to the list only after it has been filtered off the main thread (see `setQuery`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneFilesQueryOffMainTest {
    private fun file(name: String) =
        PhoneFile(Uri.parse("content://media/external/file/$name"), name, PhoneFiles.kindOf(null, name)!!, PhoneFiles.mimeForName(name), 1, 1, "Download")

    private val all = listOf(file("bill.pdf"), file("alpha.pdf"), file("bill-2.pdf"))

    @Test
    fun theListKeepsItsOldQueryUntilTheNewOneIsApplied() {
        val typing = PhoneFilesState(all = all, query = "bill", appliedQuery = "")
        assertEquals("", typing.shownQuery)
        assertEquals(3, typing.shown!!.size)
        val applied = typing.copy(appliedQuery = null)
        assertEquals("bill", applied.shownQuery)
        assertEquals(setOf("bill.pdf", "bill-2.pdf"), applied.shown!!.map { it.name }.toSet())
    }

    @Test
    fun warmingFiltersOnceSoThePostedStateReadsTheRememberedList() {
        val state = PhoneFilesState(all = all)
        PhoneFilesState.warm(state, "alpha")
        val first = PhoneFilesState(all = all, query = "alpha").shown
        val second = PhoneFilesState(all = all, query = "alpha", filter = PhoneFileFilter.ALL).shown
        assertEquals(listOf("alpha.pdf"), first!!.map { it.name })
        assertSame("the same remembered list, not worked out again", first, second)
    }
}
