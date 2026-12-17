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
        assertEquals(listOf("crop_img", IMAGE_SIZE_TILE.id, "resize_img", "enhance_img", "img2text"), imageTileIds)
        assertFalse("image_tools" in tileIds)
        assertTrue(pdfTileIds.none { it in imageTileIds })
    }

    @Test
    fun noToolHasTwoTilesAndTheEverydayToolsKeepTheirGroupTile() {
        // U18: the fixed "Most used" row is gone, so no tile appears twice on the PDF tab.
        assertEquals(pdfTileIds.size, pdfTileIds.toSet().size)
        listOf("merge", "compress", CONVERT_TO_PDF_ID, "sign", "split", "ocr").forEach { assertTrue("$it has its group tile", it in pdfTileIds) }
    }

    @Test
    fun noTwoToolsShareAnIcon() {
        // U18: six icons were each used for two tools. A chooser tile may wear the icon of the tools it stands for.
        val clashes = ALL_TOOLS.groupBy { it.icon }.filterValues { it.size > 1 }.values.map { group -> group.map { it.id } }
        assertTrue("tools sharing an icon: $clashes", clashes.isEmpty())
        CHOOSER_TILES.forEach { tile ->
            val members = TOOL_CHOOSERS.getValue(tile.id)
            val others = ALL_TOOLS.filter { it.icon == tile.icon && it.id !in members }.map { it.id }
            assertTrue("${tile.id} shares its icon with $others", others.isEmpty())
        }
        val tiles = CHOOSER_TILES.map { it.icon }
        assertEquals("chooser tiles are distinct from each other", tiles.size, tiles.toSet().size)
    }

    @Test
    fun advancedHoldsTheOwnersListAndTheyLeaveTheirGroups() {
        // Remove hidden data and Invert colours left Advanced for the "File info and privacy" and "Change colours" tiles.
        assertEquals(listOf("compare", "bookmarks", "nup", "pdfa", "flatten", "repair", "batch"), ADVANCED_TOOL_IDS)
        assertEquals(ADVANCED_TOOL_IDS, toolsById(ADVANCED_TOOL_IDS).map { it.id })
        ADVANCED_TOOL_IDS.forEach { assertFalse("$it should only be in Advanced", it in pdfTileIds) }
        assertTrue(COLOURS_TILE.id in TOOL_SECTIONS.first { it.id == "optimise" }.tiles.map { it.id })
    }

    @Test
    fun choosersRouteToTheExistingTools() {
        assertEquals(listOf("redact", "redact_box"), chooserTools(REDACT_TILE.id).map { it.id })
        assertEquals(listOf("fill", "fill_scan"), chooserTools(FILL_TILE.id).map { it.id })
        assertTrue(chooserTools("merge").isEmpty())
        val edit = TOOL_SECTIONS.first { it.id == "edit" }.tiles.map { it.id }
        assertEquals(1, edit.count { it == REDACT_TILE.id })
        assertEquals(1, edit.count { it == FILL_TILE.id })
        assertEquals(listOf("pdf2img", "extract_images"), chooserTools(PDF_TO_IMAGES_TILE.id).map { it.id })
        assertEquals(listOf("page_numbers", "header_footer"), chooserTools(HEADERS_TILE.id).map { it.id })
        assertEquals(listOf("greyscale", "invert_pdf"), chooserTools(COLOURS_TILE.id).map { it.id })
        assertEquals(listOf("pdf_info", "sanitise"), chooserTools(INFO_TILE.id).map { it.id })
        assertEquals(listOf("compress_img", "convert_img"), chooserTools(IMAGE_SIZE_TILE.id).map { it.id })
        assertEquals(CHOOSER_TILES.map { it.id }.toSet(), TOOL_CHOOSERS.keys)
        // Each chooser has exactly one tile, and none of its tools keeps a tile of its own.
        CHOOSER_TILES.forEach { tile -> assertEquals(tile.id, 1, tileIds.count { it == tile.id }) }
        TOOL_CHOOSERS.values.flatten().forEach { assertFalse("$it has no tile of its own", it in tileIds) }
        assertEquals(TOOL_CHOOSERS.values.flatten().size, TOOL_CHOOSERS.values.flatten().toSet().size)
    }

    @Test
    fun everyToolIsReachableFromATabAdvancedAChooserOrSearch() {
        val byTile = pdfTileIds + imageTileIds + ADVANCED_TOOL_IDS + TOOL_CHOOSERS.values.flatten() + VIEWER_TOOL.id
        val searched = (TOOL_SECTIONS.flatMap { it.tools } + VIEWER_TOOL).map { it.id }
        ALL_TOOLS.forEach { tool ->
            assertTrue("${tool.id} is not searchable", tool.id in searched)
            assertTrue("${tool.id} has no tile and is not search-only", tool.id in byTile || tool.id in SEARCH_ONLY_TOOL_IDS)
        }
        assertEquals(ALL_TOOLS.size, ALL_TOOLS.map { it.id }.toSet().size)
        assertEquals(setOf("rotate", "extract", "pdf2excel", "img2pdf", "office"), SEARCH_ONLY_TOOL_IDS)
    }

    @Test
    fun convertToPdfIsOneTileThatRoutesByFileType() {
        val convert = TOOL_SECTIONS.first { it.id == "convert" }
        assertEquals(CONVERT_TO_PDF_ID, convert.tiles.first().id)
        assertFalse("img2pdf" in tileIds)
        assertFalse("office" in tileIds)
        assertTrue("img2pdf" in allIds && "office" in allIds)
        assertEquals(ConvertToPdfRoute.IMAGES, convertToPdfRoute(listOf("image/jpeg", "image/png", "IMAGE/HEIC")))
        assertEquals(ConvertToPdfRoute.OFFICE, convertToPdfRoute(listOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document")))
        assertEquals(ConvertToPdfRoute.OFFICE, convertToPdfRoute(listOf("text/csv")))
        assertEquals(ConvertToPdfRoute.OFFICE, convertToPdfRoute(listOf(null)))
        assertEquals(ConvertToPdfRoute.MIXED, convertToPdfRoute(listOf("image/jpeg", "application/msword")))
        assertEquals(ConvertToPdfRoute.MANY_OFFICE, convertToPdfRoute(listOf("application/msword", "application/vnd.ms-excel")))
        assertEquals(ConvertToPdfRoute.MANY_OFFICE, convertToPdfRoute(listOf("text/csv", null)))
        assertEquals(ConvertToPdfRoute.MIXED, convertToPdfRoute(listOf("image/jpeg", null)))
        assertEquals(null, convertToPdfRoute(emptyList()))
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

    @Test
    fun deletePagesIsATileThatOpensItsOwnMode() {
        assertTrue(DELETE_PAGES_ID in TOOL_SECTIONS.first { it.id == "organise" }.tiles.map { it.id })
        assertEquals("delete", organiserModeFor(DELETE_PAGES_ID))
        assertEquals("extract", organiserModeFor("extract"))
        assertEquals("rotate", organiserModeFor("rotate"))
        assertEquals(null, organiserModeFor("split"))
        assertTrue(DELETE_PAGES_ID in TOOL_DESCRIPTIONS)
        assertTrue(toolIntro(DELETE_PAGES_ID) != null)
    }

    @Test
    fun addScanIsAnOrganiseTileWithADescriptionAndIntroduction() {
        assertTrue(ADD_SCAN_ID in TOOL_SECTIONS.first { it.id == "organise" }.tiles.map { it.id })
        assertTrue(ADD_SCAN_ID in TOOL_DESCRIPTIONS)
        assertTrue(toolIntro(ADD_SCAN_ID) != null)
        assertEquals(null, organiserModeFor(ADD_SCAN_ID))
    }
}
