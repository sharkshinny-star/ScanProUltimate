package com.example.scanpro.data

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** T55-05: Settings' "Enhance photos automatically" is the starting switch of gallery and share imports, replaced and reset pages. */
class EnhanceSettingReachesEveryPageTest : RepositoryTestBase() {
    @Before fun fakePdf() { repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") } }

    private fun setting(on: Boolean) = runBlocking { SettingsStore(context).setEnhanceNewPages(on) }
    private fun photo(name: String) = Uri.fromFile(File(context.cacheDir, name).apply { writeText("raw $name") })

    @Test fun galleryAndShareImportsTakeTheSetting() = runBlocking {
        setting(false)
        val off = repository.importImages(listOf(photo("a.jpg"), photo("b.jpg")), PdfQuality.BALANCED, autoTitle = false)
        assertTrue(off.pages.all { !it.adjustments.enhance })
        setting(true)
        val on = repository.importImages(listOf(photo("c.jpg")), PdfQuality.BALANCED, autoTitle = false)
        assertTrue(on.pages.single().adjustments.enhance)
    }

    @Test fun aReplacedPageTakesTheSetting() = runBlocking {
        val doc = newDocument(1)
        setting(false)
        repository.replacePage(doc.id, doc.pages.single().id, photo("d.jpg"), CropQuad.DEFAULT, PageFilter.AUTO)
        assertFalse(load(doc.id)!!.pages.single().adjustments.enhance)
        setting(true)
        repository.replacePage(doc.id, load(doc.id)!!.pages.single().id, photo("e.jpg"), CropQuad.DEFAULT, PageFilter.AUTO)
        assertTrue(load(doc.id)!!.pages.single().adjustments.enhance)
    }

    @Test fun aResetPageStartsLikeANewOne() = runBlocking {
        val doc = newDocument(1)
        val page = doc.pages.single()
        // The page was tuned by hand and has enhance on; the setting is off.
        repository.applyAdjustments(doc.id, page.id, PageAdjustments(brightness = 0.3f, enhance = true))
        setting(false)
        repository.resetPage(doc.id, page.id)
        val reset = load(doc.id)!!.pages.single()
        assertFalse("reset follows the setting", reset.adjustments.enhance)
        assertEquals("and nothing else is left tuned", 0f, reset.adjustments.brightness, 0f)
    }
}
