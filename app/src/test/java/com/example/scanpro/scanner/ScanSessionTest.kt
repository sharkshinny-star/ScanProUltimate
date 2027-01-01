package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScanSessionTest {
    @get:Rule val temp = TemporaryFolder()

    private fun photo(dir: File, name: String, modified: Long) =
        File(dir, name).apply { writeText(name); setLastModified(modified) }

    @Test
    fun `the order file wins after a photo's modified time changes`() {
        val dir = temp.newFolder("s")
        photo(dir, "a.jpg", 1_000); photo(dir, "b.jpg", 2_000); photo(dir, "c.jpg", 3_000)
        assertTrue(writeSessionPageOrder(dir, listOf("a.jpg", "b.jpg", "c.jpg")))
        // Rotate or retake rewrites a photo: a is now the newest file.
        File(dir, "a.jpg").setLastModified(9_000)
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), sessionPhotos(dir).map { it.name })
        writeSessionPageOrder(dir, listOf("c.jpg", "a.jpg", "b.jpg"))
        assertEquals(listOf("c.jpg", "a.jpg", "b.jpg"), sessionPhotos(dir).map { it.name })
    }

    @Test
    fun `photos not in the order file come after, by modified time, and missing names are skipped`() {
        val dir = temp.newFolder("s")
        photo(dir, "late.jpg", 8_000); photo(dir, "early.jpg", 1_000); photo(dir, "b.jpg", 5_000); photo(dir, "a.jpg", 4_000)
        writeSessionPageOrder(dir, listOf("b.jpg", "gone.jpg", "a.jpg"))
        assertEquals(listOf("b.jpg", "a.jpg", "early.jpg", "late.jpg"), sessionPhotos(dir).map { it.name })
    }

    @Test
    fun `a name that leads outside the session folder is ignored`() {
        val dir = temp.newFolder("s")
        photo(dir, "a.jpg", 1_000)
        File(temp.root, "x.jpg").writeText("outside")
        File(dir, SESSION_PAGE_ORDER).writeText("../x.jpg\n..\\x.jpg\n/x.jpg\na.jpg\n")
        assertEquals(listOf("a.jpg"), sessionPhotos(dir).map { it.name })
        // Names containing a separator are not written either.
        writeSessionPageOrder(dir, listOf("../x.jpg", "a.jpg"))
        assertEquals("a.jpg\n", File(dir, SESSION_PAGE_ORDER).readText())
    }

    @Test
    fun `without an order file photos come in the order they were taken`() {
        val dir = temp.newFolder("s")
        photo(dir, "z.jpg", 1_000); photo(dir, "a.jpg", 2_000)
        assertEquals(listOf("z.jpg", "a.jpg"), sessionPhotos(dir).map { it.name })
    }

    @Test
    fun `writing is atomic, leaves no temporary file, and an empty list removes the file`() {
        val dir = temp.newFolder("s")
        photo(dir, "a.jpg", 1_000)
        writeSessionPageOrder(dir, listOf("a.jpg"))
        assertEquals(setOf("a.jpg", SESSION_PAGE_ORDER), dir.list().orEmpty().toSet())
        writeSessionPageOrder(dir, emptyList())
        assertFalse(File(dir, SESSION_PAGE_ORDER).exists())
    }

    /** F886: a removed page's file waits for its Undo, and a photo the order file does not name counts as just taken. */
    @Test
    fun `a page taken out of the scan does not come back, and Undo brings it back`() {
        val dir = temp.newFolder("s")
        listOf("a.jpg", "b.jpg", "c.jpg").forEachIndexed { i, name -> photo(dir, name, 1_000L * (i + 1)) }
        writeSessionPageOrder(dir, listOf("a.jpg", "c.jpg"))
        assertTrue(writeSessionRemovedPhotos(dir, listOf("b.jpg", "../x.jpg")))
        assertEquals(listOf("b.jpg"), sessionRemovedPhotos(dir))
        assertEquals(listOf("a.jpg", "c.jpg"), sessionPhotos(dir).map { it.name })
        // One taken a moment ago is not in the order file yet, but it is a page.
        photo(dir, "d.jpg", 9_000)
        assertEquals(listOf("a.jpg", "c.jpg", "d.jpg"), sessionPhotos(dir).map { it.name })
        writeSessionPageOrder(dir, listOf("a.jpg", "b.jpg", "c.jpg"))
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg"), sessionPhotos(dir).map { it.name })
        // Closed half-way through a change: every photo rather than none.
        writeSessionPageOrder(dir, emptyList())
        writeSessionRemovedPhotos(dir, listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg"))
        assertEquals(4, sessionPhotos(dir).size)
    }

    @Test
    fun `a gone session folder is not brought back by a late write`() {
        val dir = File(temp.root, "deleted")
        assertFalse(writeSessionPageOrder(dir, listOf("a.jpg")))
        assertFalse(dir.exists())
    }

    @Test
    fun `after stashing the ID card sides a resumed session lists only the composed page`() {
        val dir = temp.newFolder("s")
        val front = photo(dir, "raw_front.jpg", 1_000)
        val back = photo(dir, "raw_back.jpg", 2_000)
        photo(dir, "id_composed.jpg", 3_000)
        assertEquals(3, sessionPhotos(dir).size)
        assertTrue(stashIdSides(dir, front, back))
        assertEquals(listOf("id_composed.jpg"), sessionPhotos(dir).map { it.name })
        // Kept, not deleted.
        assertTrue(File(File(dir, SESSION_ID_SIDES), "raw_front.jpg").isFile)
        assertTrue(File(File(dir, SESSION_ID_SIDES), "raw_back.jpg").isFile)
    }

    @Test fun idSidesComeBackFrontFirstSoEitherCanBeShotAgain() {
        val dir = temp.newFolder("sides1")
        // Names that would sort the wrong way round: the order comes from the order file, not from the names.
        val front = photo(dir, "z_front.jpg", 1_000)
        val back = photo(dir, "a_back.jpg", 2_000)
        photo(dir, "id_composed.jpg", 3_000)
        assertFalse(idSidesOnFile(dir))
        assertTrue(stashIdSides(dir, front, back))
        assertTrue(idSidesOnFile(dir))
        assertEquals(listOf("id_composed.jpg"), sessionPhotos(dir).map { it.name })

        val restored = restoreIdSides(dir)
        assertEquals(listOf("z_front.jpg", "a_back.jpg"), restored?.map { it.name })
        assertTrue(restored!!.all { it.isFile && it.parentFile == dir })
        assertFalse(idSidesOnFile(dir))
        assertFalse(File(dir, SESSION_ID_SIDES).exists())
    }

    @Test fun theSidesCropsAreKeptBesideThemAndGoWithThem() {
        val dir = temp.newFolder("sides5")
        val front = photo(dir, "f.jpg", 1_000)
        val back = photo(dir, "b.jpg", 2_000)
        writeIdSideCrops(dir, listOf(null, null))
        assertFalse("nothing without the sides", File(dir, SESSION_ID_SIDES).exists())
        assertTrue(stashIdSides(dir, front, back))
        assertEquals(listOf(null, null), idSideCrops(dir))
        val crop = com.example.scanpro.model.CropQuad.DEFAULT.copy(topLeft = com.example.scanpro.model.NormalizedPoint(0.25f, 0.125f))
        writeIdSideCrops(dir, listOf(null, crop))
        assertEquals(listOf(null, crop), idSideCrops(dir))
        assertEquals(listOf("f.jpg", "b.jpg"), idSidePhotos(dir)?.map { it.name })
        // A side already moved there is found; one still in its place is used as it is.
        assertEquals(File(File(dir, SESSION_ID_SIDES), "f.jpg"), idSidePhotoNow(dir, front))
        restoreIdSides(dir)
        assertFalse("the folder goes, crops and all", File(dir, SESSION_ID_SIDES).exists())
        assertEquals(front, idSidePhotoNow(dir, front))
    }

    @Test fun aMoveOfTheSidesThatWasCutShortIsFinishedTheNextTime() {
        val dir = temp.newFolder("sides6")
        val front = photo(dir, "f.jpg", 1_000)
        val back = photo(dir, "b.jpg", 2_000)
        val folder = File(dir, SESSION_ID_SIDES).apply { mkdirs() }
        assertTrue(front.renameTo(File(folder, "f.jpg")))
        assertFalse("only one side is there", idSidesOnFile(dir))
        assertTrue(stashIdSides(dir, front, back))
        assertEquals(listOf("f.jpg", "b.jpg"), idSidePhotos(dir)?.map { it.name })
        assertFalse("a side that is nowhere is not reported as kept", stashIdSides(dir, front, File(dir, "gone.jpg")))
    }

    @Test fun idSidesAreNotRestoredWhenOneIsMissingOrNothingWasStashed() {
        val dir = temp.newFolder("sides2")
        assertNull(restoreIdSides(dir))
        val front = photo(dir, "f.jpg", 1_000)
        val back = photo(dir, "b.jpg", 2_000)
        assertTrue(stashIdSides(dir, front, back))
        File(File(dir, SESSION_ID_SIDES), "b.jpg").delete()
        assertFalse(idSidesOnFile(dir))
        assertNull(restoreIdSides(dir))
        // Nothing was moved.
        assertTrue(File(File(dir, SESSION_ID_SIDES), "f.jpg").isFile)
    }

    @Test fun theComposedPageGoesInTheSameStepAsTheSidesComingBack() {
        // I1: no moment where the sides are listed pages and the composite is still a photo beside them.
        val dir = temp.newFolder("sides3")
        val front = photo(dir, "f.jpg", 1_000)
        val back = photo(dir, "b.jpg", 2_000)
        val composite = photo(dir, "id_composed.jpg", 3_000)
        assertTrue(stashIdSides(dir, front, back))
        val restored = restoreIdSidesDroppingComposite(dir, composite)
        assertEquals(listOf("f.jpg", "b.jpg"), restored?.map { it.name })
        assertFalse(composite.exists())
        assertEquals(listOf("b.jpg", "f.jpg"), sessionPhotos(dir).map { it.name }.sorted())
    }

    @Test fun theComposedPageStaysWhenTheSidesCannotComeBack() {
        val dir = temp.newFolder("sides4")
        val composite = photo(dir, "id_composed.jpg", 3_000)
        assertNull(restoreIdSidesDroppingComposite(dir, composite))
        assertTrue(composite.exists())
    }
}
