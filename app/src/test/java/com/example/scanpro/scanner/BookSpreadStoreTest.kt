package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.work.CacheCleaner
import com.example.scanpro.work.KeptScanStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** S6 follow-up: a two-page Book spread is kept with its session until the scan is saved or discarded. */
class BookSpreadStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private val quad = CropQuad(NormalizedPoint(0.1f, 0.12f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.92f, 0.88f), NormalizedPoint(0.08f, 0.9f))

    /** A session with a split spread: the two half photos beside each other and the spread kept. */
    private fun splitSession(root: File, name: String = "s"): File {
        val session = File(root, name).apply { mkdirs() }
        val spread = File(session, "raw_a.jpg").apply { writeText("spread") }
        val left = File(session, "raw_a_left.jpg").apply { writeText("left") }
        val right = File(session, "raw_a_right.jpg").apply { writeText("right") }
        assertTrue(BookSpreadStore.keep(session, spread, left, right, 0.46f, quad))
        return session
    }

    @Test
    fun `the spread is moved into the spreads folder and both halves are recorded`() {
        val session = splitSession(temp.newFolder("sessions"))
        assertFalse(File(session, "raw_a.jpg").exists())
        val left = BookSpreadStore.sourceOf(session, "raw_a_left.jpg")
        val right = BookSpreadStore.sourceOf(session, "raw_a_right.jpg")
        assertNotNull(left); assertNotNull(right)
        assertTrue(left!!.left)
        assertFalse(right!!.left)
        assertEquals("raw_a.jpg", left.spread)
        assertEquals(0.46f, right.fraction, 1e-6f)
        assertEquals(quad, right.quad)
        assertEquals("spread", BookSpreadStore.spreadOf(session, left)!!.readText())
        assertNull(BookSpreadStore.sourceOf(session, "raw_b.jpg"))
    }

    @Test
    fun `a session already deleted is not brought back`() {
        val root = temp.newFolder("sessions")
        val gone = File(root, "closed")
        val spread = File(root, "raw_a.jpg").apply { writeText("spread") }
        assertFalse(BookSpreadStore.keep(gone, spread, File(gone, "l.jpg"), File(gone, "r.jpg"), 0.5f, quad))
        assertFalse("the closed session's folder stays gone", gone.exists())
    }

    @Test
    fun `an old session without the record still reads as having none`() {
        val session = File(temp.newFolder("sessions"), "old").apply { mkdirs() }
        File(session, "raw_a.jpg").writeText("page")
        assertNull(BookSpreadStore.sourceOf(session, "raw_a.jpg"))
    }

    @Test
    fun `broken lines and names leading out of the folder are skipped`() {
        val good = BookHalfSource("h.jpg", "s.jpg", true, 0.5f, quad)
        assertEquals(good, BookSpreadStore.decode(BookSpreadStore.encode(good)))
        assertNull(BookSpreadStore.decode(""))
        assertNull(BookSpreadStore.decode("h.jpg\ts.jpg\tX\t0.5\t0,0,1,0,1,1,0,1"))
        assertNull(BookSpreadStore.decode("h.jpg\t../s.jpg\tL\t0.5\t0,0,1,0,1,1,0,1"))
        assertNull(BookSpreadStore.decode("h.jpg\ts.jpg\tL\tNaN\t0,0,1,0,1,1,0,1"))
        assertNull(BookSpreadStore.decode("h.jpg\ts.jpg\tL\t0.5\t0,0,1,0,1,1"))
    }

    @Test
    fun `a kept scan without an import record lists the pages, not the kept spread`() {
        val root = temp.newFolder("sessions")
        val session = splitSession(root)
        File(session, SESSION_PENDING_IMPORT).createNewFile()
        val photos = KeptScanStore.collect(root, emptySet()).single().photos.map { it.name }.sorted()
        assertEquals(listOf("raw_a_left.jpg", "raw_a_right.jpg"), photos)
    }

    @Test
    fun `an abandoned session goes with its kept spreads`() {
        val files = temp.newFolder("files")
        val session = splitSession(File(files, SESSION_ROOT))
        val now = System.currentTimeMillis()
        // A session holding photos is kept 30 days as an unsaved scan; past that it goes, kept spreads and all.
        session.setLastModified(now - 31L * 24 * 60 * 60 * 1000)
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertFalse(session.exists())
    }
}
