package com.example.scanpro.feature.library

import androidx.compose.ui.unit.dp
import com.example.scanpro.data.DocumentFacet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules behind the folder tiles (W4-A). */
class FolderTilesTest {
    private fun facet(folder: String) = DocumentFacet(folder, false, emptyList())

    @Test fun namesAreMergedOncePerCaseInsensitiveNameAndSorted() {
        assertEquals(
            listOf("Home", "Receipts", "Work"),
            mergeFolderNames(listOf("Work", "Home"), listOf("Receipts", "work"), listOf("receipts", " ", "HOME"))
        )
        // The first spelling met wins, so a document's own spelling is kept over a stored one.
        assertEquals(listOf("Work"), mergeFolderNames(listOf("Work"), listOf("WORK")))
    }

    @Test fun tilesCountTheDocumentsOfEachFolderIgnoringCase() {
        val tiles = buildFolderTiles(
            names = listOf("Home", "Work", "Empty"),
            facets = listOf(facet("Work"), facet("work"), facet("Home"), facet(""), facet("Elsewhere")),
            locked = emptySet(), hidden = emptySet()
        )
        assertEquals(listOf(1, 2, 0), tiles.map { it.count })
    }

    @Test fun aLockedFolderShowsItsLockAndAClosedOneIsMarkedClosed() {
        val tiles = buildFolderTiles(listOf("Open", "Secret", "Plain"), listOf(facet("Secret")), locked = setOf("open", "secret"), hidden = setOf("secret"))
        assertEquals(listOf(true, true, false), tiles.map { it.locked })
        assertEquals(listOf(false, true, false), tiles.map { it.closed })
    }

    @Test fun everyFolderIsClosedWhileTheLockListIsStillLoading() {
        val tiles = buildFolderTiles(listOf("A"), emptyList(), locked = emptySet(), hidden = setOf("\u0000all"))
        assertTrue(tiles.single().closed)
    }

    @Test fun columnsFollowWidthAndTextSize() {
        assertEquals(2, folderTileColumns(328.dp, 1f))
        assertEquals(2, folderTileColumns(328.dp, 1.3f))
        assertEquals(1, folderTileColumns(328.dp, 2f))
        assertEquals(2, folderTileColumns(500.dp, 2f))
        assertEquals(3, folderTileColumns(808.dp, 1f))
    }

    @Test fun newFolderMakesOpensOrIgnoresTheTypedName() {
        assertEquals(NewFolderOutcome.Nothing, newFolderOutcome("   ", listOf("Home")))
        assertEquals(NewFolderOutcome.Create("Receipts"), newFolderOutcome("  Receipts ", listOf("Home")))
        // A name that exists in other capitals opens that folder, spelt as it is, instead of making a second one.
        assertEquals(NewFolderOutcome.OpenExisting("Home"), newFolderOutcome("home", listOf("Home", "Work")))
    }

    @Test fun aNewFolderNameIsTrimmedAndCut() {
        assertEquals("Receipts", cleanNewFolderName("  Receipts  "))
        assertEquals("", cleanNewFolderName("   "))
        assertEquals(80, cleanNewFolderName("x".repeat(200)).length)
        assertFalse(cleanNewFolderName("a ".repeat(60)).endsWith(" "))
        assertEquals("never half an emoji", "a".repeat(79), cleanNewFolderName("a".repeat(79) + "\uD83D\uDE00tail"))
    }
}
