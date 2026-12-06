package com.example.scanpro.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner's 2026-11-16 clean-up of the Tools landing. */
class ToolCatalogueTest {
    private val tileIds = TOOL_SECTIONS.flatMap { it.tiles }.map { it.id }
    private val allIds = TOOL_SECTIONS.flatMap { it.tools }.map { it.id }

    @Test
    fun searchOnlyToolsHaveNoTileButStayInTheCatalogue() {
        SEARCH_ONLY_TOOL_IDS.forEach { id ->
            assertFalse("$id should have no tile", id in tileIds)
            assertTrue("$id should still be searchable", id in allIds)
        }
    }

    private val pdfTileIds = TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID }.flatMap { it.tiles }.map { it.id }
    private val imageTileIds = TOOL_SECTIONS.first { it.id == IMAGE_SECTION_ID }.tiles.map { it.id }

    @Test
    fun theImageToolsAreTilesOfTheImagesTabAndConvertHasNoImageToolsTile() {
        assertEquals(listOf("crop_img", "compress_img", "convert_img", "resize_img"), imageTileIds)
        assertFalse("image_tools" in tileIds)
        assertTrue(pdfTileIds.none { it in imageTileIds })
    }

    @Test
    fun mostUsedIsTheOwnersEightInOrderAndEachKeepsItsGroupTile() {
        assertEquals(listOf("merge", "compress", "img2pdf", "sign", "split", "ocr", "protect", "organize"), MOST_USED_TOOL_IDS)
        assertEquals(MOST_USED_TOOL_IDS, toolsById(MOST_USED_TOOL_IDS).map { it.id })
        MOST_USED_TOOL_IDS.forEach { assertTrue("$it should also be in its group", it in pdfTileIds) }
    }

    @Test
    fun advancedHoldsTheOwnersNineAndTheyLeaveTheirGroups() {
        assertEquals(listOf("compare", "bookmarks", "nup", "pdfa", "flatten", "repair", "sanitise", "invert_pdf", "batch"), ADVANCED_TOOL_IDS)
        assertEquals(ADVANCED_TOOL_IDS, toolsById(ADVANCED_TOOL_IDS).map { it.id })
        ADVANCED_TOOL_IDS.forEach { assertFalse("$it should only be in Advanced", it in pdfTileIds) }
        assertTrue("greyscale" in TOOL_SECTIONS.first { it.id == "optimise" }.tiles.map { it.id })
    }

    @Test
    fun choosersRouteToTheExistingTools() {
        assertEquals(listOf("redact", "redact_box"), chooserTools(REDACT_TILE.id).map { it.id })
        assertEquals(listOf("fill", "fill_scan"), chooserTools(FILL_TILE.id).map { it.id })
        assertTrue(chooserTools("merge").isEmpty())
        val edit = TOOL_SECTIONS.first { it.id == "edit" }.tiles.map { it.id }
        assertEquals(1, edit.count { it == REDACT_TILE.id })
        assertEquals(1, edit.count { it == FILL_TILE.id })
        listOf("redact", "redact_box", "fill", "fill_scan").forEach { assertFalse("$it has no tile of its own", it in tileIds) }
    }

    @Test
    fun everyToolIsReachableFromATabAdvancedAChooserOrSearch() {
        val byTile = pdfTileIds + imageTileIds + MOST_USED_TOOL_IDS + ADVANCED_TOOL_IDS + TOOL_CHOOSERS.values.flatten() + VIEWER_TOOL.id
        val searched = (TOOL_SECTIONS.flatMap { it.tools } + VIEWER_TOOL).map { it.id }
        ALL_TOOLS.forEach { tool ->
            assertTrue("${tool.id} is not searchable", tool.id in searched)
            assertTrue("${tool.id} has no tile and is not search-only", tool.id in byTile || tool.id in SEARCH_ONLY_TOOL_IDS)
        }
        assertEquals(ALL_TOOLS.size, ALL_TOOLS.map { it.id }.toSet().size)
        assertEquals(setOf("rotate", "extract", "pdf2excel"), SEARCH_ONLY_TOOL_IDS)
    }

    @Test
    fun theOrderOfTheGroupsIsUnchanged() {
        assertEquals(listOf("organise", "edit", "optimise", "convert", "secure", "image"), TOOL_SECTIONS.map { it.id })
    }

    @Test
    fun powerPointIsGoneAndExcelIsBeta() {
        assertFalse("pdf2ppt" in allIds)
        assertTrue(TOOL_SECTIONS.flatMap { it.tools }.first { it.id == "pdf2excel" }.beta)
        assertTrue(TOOL_SECTIONS.flatMap { it.tools }.filter { it.id != "pdf2excel" }.none { it.beta })
    }

    @Test
    fun organiseIsStillATile() {
        assertTrue("organize" in tileIds)
    }
}
