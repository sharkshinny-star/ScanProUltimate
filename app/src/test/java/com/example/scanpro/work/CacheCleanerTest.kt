package com.example.scanpro.work

import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.SESSION_ROOT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheCleanerTest {
    @get:Rule val temp = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun session(root: File, name: String, ageMs: Long, pendingImport: Boolean = false, photo: Boolean = true): File =
        File(File(root, SESSION_ROOT), name).apply {
            mkdirs()
            if (photo) File(this, "raw_1.jpg").writeText("photo")
            if (pendingImport) File(this, SESSION_PENDING_IMPORT).createNewFile()
            setLastModified(now - ageMs)
        }

    @Test
    fun `a session with no photo goes after a day`() {
        val files = temp.newFolder("files")
        val fresh = session(files, "fresh", ageMs = 2 * 60 * 60 * 1000, photo = false)
        val old = session(files, "old", ageMs = 2 * day, photo = false)
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertTrue(fresh.exists())
        assertFalse(old.exists())
    }

    @Test
    fun `a session waiting for its import is kept, up to a month`() {
        val files = temp.newFolder("files")
        val waiting = session(files, "waiting", ageMs = 10 * day, pendingImport = true)
        val forgotten = session(files, "forgotten", ageMs = 31 * day, pendingImport = true)
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertTrue(waiting.exists())
        assertFalse(forgotten.exists())
    }

    @Test
    fun `sessions left in the cache by older versions are still cleaned`() {
        val cache = temp.newFolder("cache")
        val legacy = session(cache, "legacy", ageMs = 2 * day, photo = false)
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        assertFalse(legacy.exists())
    }

    @Test
    fun `the copy of a replaced file left by a crash goes, one in use stays`() {
        val cache = temp.newFolder("cache")
        fun copy(id: String, ageMs: Long) = File(cache, com.example.scanpro.core.ui.REPLACED_FILE_PREFIX + id).apply {
            mkdirs()
            File(this, "contract.pdf").writeText("old")
            setLastModified(now - ageMs)
        }
        val left = copy("a", 2 * 60 * 60 * 1000)
        val inUse = copy("b", 60 * 1000)
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        assertFalse(left.exists())
        assertTrue(inUse.exists())
    }

    @Test
    fun `only known temporary copies are removed from the cache, and only once stale`() {
        val cache = temp.newFolder("cache")
        val staleCopy = File(cache, "view_unlocked_1.pdf").apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) }
        val freshCopy = File(cache, "view_unlocked_2.pdf").apply { writeText("x"); setLastModified(now - 60 * 1000) }
        val unrelated = File(cache, "keep_me.bin").apply { writeText("x"); setLastModified(now - 10 * day) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        assertFalse(staleCopy.exists())
        assertTrue(freshCopy.exists())
        assertTrue(unrelated.exists())
    }

    @Test
    fun `the unlocked copy a tool still has open is not swept from under it (F884)`() {
        val cache = temp.newFolder("cache")
        val folder = File(cache, "tool_input").apply { mkdirs() }
        val copy = File(folder, "contract.pdf").apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) }
        folder.setLastModified(now - 2 * 60 * 60 * 1000)
        CacheCleaner.hold(copy)
        try {
            CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
            assertTrue(copy.exists())
        } finally {
            CacheCleaner.release(copy)
        }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files2"), now)
        assertFalse(copy.exists())
    }

    @Test
    fun `temp files the tools leave after a cancel are swept after an hour`() {
        val cache = temp.newFolder("cache")
        val leftovers = listOf("wm_in_1.pdf", "num_in_2.pdf", "resize_in_3.jpg", "crop_staged_4.jpg", "repair_5", "pdf2ppt_6", "PDFBox7.tmp")
            .map { name -> File(cache, name).apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) } }
        val running = File(cache, "wm_in_running.pdf").apply { writeText("x"); setLastModified(now - 5 * 60 * 1000) }
        val unrelated = File(cache, "notes.txt").apply { writeText("x"); setLastModified(now - 2 * day) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        leftovers.forEach { assertFalse(it.name, it.exists()) }
        assertTrue("a run in progress keeps its file", running.exists())
        assertTrue("files the tools did not make are left alone", unrelated.exists())
    }

    @Test
    fun `Enhance, Image to text and Add scan copies left by a killed run are swept (F555)`() {
        val cache = temp.newFolder("cache")
        val leftovers = listOf("enhance_in_1.tmp", "img2text_in_2.tmp", "img2text_page_3.jpg", "add_scan_4.pdf", "add_scan_base_5.pdf")
            .map { name -> File(cache, name).apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) } }
        val pages = File(cache, "add_scan_pages_6").apply { mkdirs(); File(this, "p.jpg").writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) }
        val running = File(cache, "enhance_in_running.tmp").apply { writeText("x"); setLastModified(now - 5 * 60 * 1000) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        leftovers.forEach { assertFalse(it.name, it.exists()) }
        assertFalse(pages.exists())
        assertTrue("a run in progress keeps its file", running.exists())
    }

    @Test
    fun `rendered scan pages, header plan copies and page previews left by a killed run are swept (review m1)`() {
        val cache = temp.newFolder("cache")
        val old = now - 2 * 60 * 60 * 1000
        val files = listOf(
            "hf_plan_1.pdf", "signature_check.pdf", "edit_sign_in_2.pdf", "translate_3.txt", "review_4.pdf",
            "pn_preview_5.pdf", "nup_preview_6.pdf",
        ).map { name -> File(cache, name).apply { writeText("x"); setLastModified(old) } }
        val folders = listOf("scan_jpg_7", "ocr-preview", "name-preview").map { name ->
            File(cache, name).apply { mkdirs(); File(this, "p.jpg").writeText("x"); setLastModified(old) }
        }
        val restored = File(cache, "restored_8").apply { mkdirs(); File(this, "doc.pdf").writeText("x"); setLastModified(old) }
        val running = File(cache, "scan_jpg_running").apply { mkdirs(); setLastModified(now - 5 * 60 * 1000) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        (files + folders).forEach { assertFalse(it.name, it.exists()) }
        assertTrue("a Trash restore's staged copy is user data", restored.exists())
        assertTrue("a run in progress keeps its folder", running.exists())
    }

    @Test
    fun `extract image previews, sign stamps, and old shared zip parts are swept independently`() {
        val cache = temp.newFolder("cache")
        val oldStamps = File(cache, "sign_stamps").apply {
            mkdirs()
            File(this, "stamp.png").writeText("x")
            setLastModified(now - 2 * 60 * 60 * 1000)
        }
        val oldXimg = File(cache, "ximg_preview/old-run").apply {
            mkdirs()
            File(this, "img_1.png").writeText("x")
            setLastModified(now - 2 * 60 * 60 * 1000)
        }
        val freshXimg = File(cache, "ximg_preview/fresh-run").apply {
            mkdirs()
            File(this, "img_1.png").writeText("x")
            setLastModified(now - 5 * 60 * 1000)
        }
        val oldShared = File(cache, "exports/shared_parts/old_bundle").apply {
            mkdirs()
            File(this, "p1.jpg").writeText("x")
            setLastModified(now - 2 * day)
        }
        val freshShared = File(cache, "exports/shared_parts/fresh_bundle").apply {
            mkdirs()
            File(this, "p1.jpg").writeText("x")
            setLastModified(now - 60 * 1000)
        }
        // Touching the parent directory must not keep old_bundle alive.
        File(cache, "exports/shared_parts").setLastModified(now - 60 * 1000)

        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)

        assertFalse(oldStamps.exists())
        assertFalse(oldXimg.exists())
        assertTrue(freshXimg.exists())
        assertFalse(oldShared.exists())
        assertTrue(freshShared.exists())
    }

    @Test
    fun `unlocked working copies of protected PDFs go after an hour (audit E3)`() {
        // tool_input holds decrypted copies; after a crash they must not wait for the Tools screen to be opened.
        val cache = temp.newFolder("cache")
        val files = temp.newFolder("files")
        val stale = File(cache, "tool_input").apply { mkdirs(); File(this, "unlocked.pdf").writeText("x"); setLastModified(now - 3 * 60 * 60 * 1000) }
        val fresh = File(cache, "tool_input_fresh").apply { mkdirs(); setLastModified(now - 60 * 1000) }
        CacheCleaner.purgeFolders(cache, files, now)
        assertFalse(stale.exists())
        assertTrue(fresh.exists())
    }

    @Test
    fun `a scan never saved is kept 30 days, an empty session folder only a day (problem 8)`() {
        val files = temp.newFolder("files")
        val draft = session(files, "draft", ageMs = 10 * day)
        val forgotten = session(files, "forgotten", ageMs = 31 * day)
        val empty = session(files, "empty", ageMs = 2 * day, photo = false)
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertTrue(draft.exists())
        assertFalse(forgotten.exists())
        assertFalse(empty.exists())
    }

    @Test
    fun `a session a screen holds is never swept, and no count cap deletes never-saved scans silently`() {
        val files = temp.newFolder("files")
        val held = session(files, "held", ageMs = 40 * day)
        val many = (1..13).map { session(files, "d$it", ageMs = it * day) }
        val old = session(files, "old", ageMs = 31 * day)
        CacheCleaner.sweepSessions(File(files, SESSION_ROOT), now) { it == "held" }
        assertTrue(held.exists())
        // All 13 never-saved scans stay (the screen promises 30 days); only the 31-day-old one expires.
        assertEquals(13, many.count { it.exists() })
        assertFalse(old.exists())
    }

    @Test
    fun `a changed phone clock starts the 30 days of a never-saved scan again`() {
        val files = temp.newFolder("files")
        val root = File(files, SESSION_ROOT)
        val scan = session(files, "scan", ageMs = 60 * day)
        val empty = session(files, "empty", ageMs = 60 * day, photo = false)
        CacheCleaner.sweepSessions(root, now, clockJumped = true)
        assertTrue(scan.exists())
        assertFalse(empty.exists())
        // After a restart the jump can no longer be seen; the scan still has its 30 days, and no more than that.
        CacheCleaner.sweepSessions(root, now + 60 * 60 * 1000)
        assertTrue(File(scan, "raw_1.jpg").exists())
        CacheCleaner.sweepSessions(root, now + 31 * day)
        assertFalse(scan.exists())
    }

    @Test
    fun `write leftovers inside document folders go after a day, page and PDF files never`() {
        val files = temp.newFolder("files")
        val folder = File(files, "documents/doc1").apply { mkdirs() }
        File(folder, "rendered").mkdirs(); File(folder, "source").mkdirs()
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        fun file(path: String, ageMs: Long) = File(folder, path).apply { writeText("x"); setLastModified(now - ageMs) }
        val old = listOf(
            file(".Scan.pdf.$uuid.part", 2 * day), file("document.pdf.partial", 2 * day), file("document.pdf.staged", 2 * day),
            file("rendered/page_001_a.jpg.tmp_$uuid", 2 * day),
        )
        val scratch = File(folder, ".pdf_jpeg_$uuid").apply { mkdirs(); File(this, "1.jpg").writeText("x"); setLastModified(now - 2 * day) }
        val young = file(".Young.pdf.$uuid.part", day / 2)
        val keep = listOf(
            file("document.pdf", 40 * day), file("rendered/page_001_a.jpg", 40 * day), file("source/page_001_a.jpg", 40 * day),
            file(".importing", 40 * day), file("undo.json", 40 * day),
        )
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertTrue(old.none { it.exists() })
        assertFalse(scratch.exists())
        assertTrue(young.exists())
        assertTrue(keep.all { it.exists() })
    }

    @Test
    fun `stale restoring partials are swept from the tool results folder, nothing else there`() {
        val files = temp.newFolder("files")
        val dir = File(files, "tool_results").apply { mkdirs() }
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        val stale = File(dir, ".restoring_$uuid").apply { writeText("x"); setLastModified(now - 2 * day) }
        val fresh = File(dir, ".restoring_$uuid".replace("123e", "223e")).apply { writeText("x"); setLastModified(now - 60 * 1000) }
        val result = File(dir, "merged.pdf").apply { writeText("x"); setLastModified(now - 10 * day) }
        val hiddenOther = File(dir, ".restoring_notes.txt").apply { writeText("x"); setLastModified(now - 10 * day) }
        val otherHidden = File(dir, ".keep").apply { writeText("x"); setLastModified(now - 10 * day) }
        CacheCleaner.purgeFolders(temp.newFolder("cache"), files, now)
        assertFalse("stale partial goes", stale.exists())
        assertTrue("a restore running now keeps its partial", fresh.exists())
        assertTrue("a result is never swept", result.exists())
        assertTrue("only the exact pattern", hiddenOther.exists())
        assertTrue(otherHidden.exists())
    }

    @Test
    fun `the copy whose restrictions are read before sharing is swept`() {
        val cache = temp.newFolder("cache")
        val copy = File(cache, "share_limits_1.pdf").apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        assertFalse(copy.exists())
    }

    /** F928: every named copy a tool makes of the user's file must be swept once a killed run leaves it behind. */
    @Test
    fun `every working copy the tools make has a sweep`() {
        val name = Regex("""copyUriToTemp\([^"\n]*"([a-zA-Z0-9_-]+)""")
        val made = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .flatMap { file -> name.findAll(file.readText()).map { it.groupValues[1] } }.toSortedSet()
        assertTrue("found $made", "num_plan_" in made && "page_cover_" in made && made.size > 30)
        val cache = temp.newFolder("cache")
        val left = made.map { File(cache, it + "1.pdf").apply { writeText("x"); setLastModified(now - 2 * 60 * 60 * 1000) } }
        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)
        assertEquals(emptyList<String>(), left.filter { it.exists() }.map { it.name })
    }
}
