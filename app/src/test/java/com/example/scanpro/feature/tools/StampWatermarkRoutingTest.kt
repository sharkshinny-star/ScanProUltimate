package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.editModeForTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
/** Add image or stamp and Watermark PDF are one tool, "Stamp & watermark"; the old ids still lead to it. */
class StampWatermarkRoutingTest {
    @Test fun bothOldIdsResolveToTheMergedToolInTheirOwnHalf() {
        assertEquals(STAMP_WATERMARK_ID, canonicalToolId("add_image"))
        assertEquals(STAMP_WATERMARK_ID, canonicalToolId("watermark"))
        assertEquals("compress", canonicalToolId("compress"))
        assertEquals(StampMode.ON_PAGE, stampModeForLegacyId("add_image"))
        assertEquals(StampMode.EVERY_PAGE, stampModeForLegacyId("watermark"))
        assertNull(stampModeForLegacyId(STAMP_WATERMARK_ID))
    }

    @Test fun theToolsGridHasOneTileAndNoOldTool() {
        val tiles = TOOL_SECTIONS.flatMap { it.tiles }.map { it.id }
        assertEquals(1, tiles.count { it == STAMP_WATERMARK_ID })
        assertFalse("add_image" in tiles || "watermark" in tiles)
        assertTrue(ALL_TOOLS.none { it.id == "add_image" || it.id == "watermark" })
        assertTrue(usesToolPage(STAMP_WATERMARK_ID))
        assertFalse(usesToolPage("add_image") || usesToolPage("watermark"))
        assertNotNull(toolIntro(STAMP_WATERMARK_ID))
    }

    @Test fun searchingWatermarkOrStampFindsIt() {
        val words = TOOL_KEYWORDS.getValue(STAMP_WATERMARK_ID)
        listOf("watermark", "stamp", "logo", "confidential").forEach { assertTrue(it, toolSearchMatches(it, words)) }
    }

    @Test fun oldPinsRecentsAndUsageCountUnderTheNewId() {
        assertEquals(STAMP_WATERMARK_ID, MostUsed.ALIASES["add_image"])
        assertEquals(STAMP_WATERMARK_ID, MostUsed.ALIASES["watermark"])
        val now = 1_000_000L
        val once = MostUsed.record(emptyMap(), "watermark", now)
        val twice = MostUsed.record(once, "add_image", now)
        assertEquals(setOf(STAMP_WATERMARK_ID), twice.keys)
        assertEquals(2.0, twice.getValue(STAMP_WATERMARK_ID).score, 1e-9)
        // A pin made on an old id is shown as the merged tool, once.
        val shown = MostUsed.pick(listOf("add_image", "watermark"), emptyMap(), MostUsed.POPULAR_PDF, now, 6)
        assertEquals(1, shown.count { it == STAMP_WATERMARK_ID })
    }

    @Test fun theOnPageHalfOpensTheEditScreenInImageMode() {
        assertEquals(EditMode.IMAGE, editModeForTool(STAMP_WATERMARK_ID))
        assertEquals(EditMode.IMAGE, editModeForTool("add_image"))
    }

    @Test fun everyPageHalfOpensTheWatermarkPageAndOnPageLeavesItToTheScreen() {
        val file = android.net.Uri.EMPTY
        val every = PdfToolsUiState().apply { stampMode = StampMode.EVERY_PAGE }
        assertTrue(every.showOptionsFor(STAMP_WATERMARK_ID, file))
        assertTrue(every.showWatermarkDialog)
        val onPage = PdfToolsUiState()
        assertFalse(onPage.showOptionsFor(STAMP_WATERMARK_ID, file))
        assertFalse(onPage.showWatermarkDialog)
    }

    @Test fun theOutputNameStaysWatermarked() = assertEquals("watermarked", ToolOutputNames.forTool.getValue(STAMP_WATERMARK_ID))
}
