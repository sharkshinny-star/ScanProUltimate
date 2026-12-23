package com.example.scanpro.work

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The copies of the user's files that the Annotate, Bookmarks and Fill scanned form editors and the newer tools make are swept too. */
class CacheCleanerEditorCopiesTest {
    @get:Rule val temp = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val hour = 60L * 60 * 1000

    @Test
    fun `editor copies a killed process left behind are swept after an hour`() {
        val cache = temp.newFolder("cache")
        val leftovers = listOf(
            "annot_work_1.pdf", "annot_read_2.pdf", "annot_in_3.pdf", "bm_read_4.pdf", "bm_head_5.pdf", "bm_in_6.pdf",
            "fillscan_work_7.pdf", "fillscan_in_8.pdf",
            // The input copies of the tools added since F295.
            "wm_rm_9.pdf", "num_rm_10.pdf", "stamp_scan_11.pdf", "straighten_in_12.pdf", "straighten_scan_13.pdf",
            "sanitise_in_14.pdf", "sanitise_scan_15.pdf", "redact_find_16.pdf", "pdfa_in_17.pdf", "flatten_look_18.pdf",
            "compress_est_19.pdf", "compare_a_20.pdf", "compare_b_21.pdf", "add_image_in_22.pdf", "survey_23.pdf", "meta_24.jpg",
            "crop_marks_25.pdf", "add_scan_page_26.jpg"
        ).map { name -> File(cache, name).apply { writeText("x"); setLastModified(now - 2 * hour) } }
        val open = File(cache, "annot_work_open.pdf").apply { writeText("x"); setLastModified(now - 5 * 60 * 1000) }
        val unrelated = File(cache, "annotations.txt").apply { writeText("x"); setLastModified(now - 2 * hour) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        leftovers.forEach { assertFalse(it.name, it.exists()) }
        assertTrue("an editor still open keeps its copy", open.exists())
        assertTrue("files the editors did not make are left alone", unrelated.exists())
    }

    /** R138: the Images to PDF order screen stages the picked pictures in `img2pdf_order_<uuid>`; a killed process leaves it. */
    @Test
    fun `an Images to PDF staging folder a killed process left behind is swept at start-up, a live one is kept`() {
        val cache = temp.newFolder("cache2")
        fun staging(name: String, age: Long) = File(cache, name).apply {
            mkdirs()
            File(this, "1.jpg").writeText("picture")
            setLastModified(now - age)
        }
        val left = staging("img2pdf_order_5f2c", 2 * hour)
        val old = staging("img2pdf_order_9a11", 3 * 24 * hour)
        val live = staging("img2pdf_order_live", 5 * 60 * 1000)
        CacheCleaner.purgeFolders(cache, temp.newFolder("files2"), now)
        assertFalse("the leftover folder and its pictures are gone", left.exists())
        assertFalse(old.exists())
        assertTrue("an order screen still open keeps its pictures", live.exists() && File(live, "1.jpg").exists())
    }

    /** R288: an order screen whose app was killed keeps its pictures for a day, so it can be restored; only folders that say so. */
    @Test
    fun `a marked Images to PDF staging folder is kept a day, an unmarked one and an edit session are not`() {
        val cache = temp.newFolder("cache3")
        fun folder(name: String, age: Long, marked: Boolean) = File(cache, name).apply {
            mkdirs(); File(this, "1.jpg").writeText("picture")
            if (marked) File(this, CacheCleaner.RESTORABLE_MARKER).writeText("")
            setLastModified(now - age)
        }
        val keptHalfDay = folder("img2pdf_order_a", 12 * hour, marked = true)
        val oldMarked = folder("img2pdf_order_b", 30 * hour, marked = true)
        val unmarked = folder("img2pdf_order_c", 12 * hour, marked = false)
        // An Edit PDF session can hold an unlocked copy: a marker must never extend it past the hour.
        val editMarked = folder("pdfedit_session_d", 12 * hour, marked = true)
        CacheCleaner.purgeFolders(cache, temp.newFolder("files3"), now)
        assertTrue("marked, 12 h old: kept", keptHalfDay.exists())
        assertFalse("marked but over a day: swept", oldMarked.exists())
        assertFalse("unmarked leftover: swept (R138)", unmarked.exists())
        assertFalse("an edit session is never extended", editMarked.exists())
    }
}
