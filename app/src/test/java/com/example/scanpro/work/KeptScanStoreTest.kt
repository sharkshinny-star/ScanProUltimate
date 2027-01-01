package com.example.scanpro.work

import androidx.work.Data
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SessionPageReview
import com.example.scanpro.scanner.SessionReviewState
import com.example.scanpro.scanner.sessionPhotos
import com.example.scanpro.scanner.writeSessionPageOrder
import com.example.scanpro.scanner.writeSessionReviewState
import com.example.scanpro.scanner.SESSION_IMPORT_FAILED
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KeptScanStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun session(root: File, name: String, photos: Int, pending: Boolean = true): File =
        File(root, name).apply {
            mkdirs()
            repeat(photos) { File(this, "raw_$it.jpg").writeText("photo $it") }
            if (pending) File(this, SESSION_PENDING_IMPORT).createNewFile()
        }

    private fun uri(file: File) = "file://${file.absolutePath}"

    private fun request(session: File, photos: List<File>, mode: ScanMode, crops: List<String>, filters: List<String>) {
        val data = Data.Builder()
            .putStringArray(ImportScanWorker.KEY_URIS, photos.map(::uri).toTypedArray())
            .putString(ImportScanWorker.KEY_MODE, mode.name)
            .putStringArray(ImportScanWorker.KEY_CROPS, crops.toTypedArray())
            .putStringArray(ImportScanWorker.KEY_FILTERS, filters.toTypedArray())
            .build()
        File(session, SESSION_IMPORT_REQUEST).writeBytes(data.toByteArray())
    }

    @Test
    fun `only sessions waiting for an import that is not running are listed`() {
        val root = temp.newFolder("sessions")
        session(root, "running", photos = 2)
        session(root, "kept", photos = 2)
        session(root, "empty", photos = 0)
        val kept = KeptScanStore.collect(root, activeSessions = setOf("running"))
        assertEquals(listOf("kept"), kept.map { it.id })
        assertEquals(2, kept.single().photos.size)
        assertEquals(ScanMode.DOCUMENT, kept.single().mode)
        assertNull(kept.single().failure)
    }

    @Test
    fun `a scan the camera let go of after Done is listed when its save failed, and not while it is held`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "failed", photos = 2)
        File(dir, SESSION_IMPORT_FAILED).writeText("Out of memory\n")
        // The camera's hold on it (the bug: never released after Done) hides it from the list.
        com.example.scanpro.scanner.ScanSessionClaims.clearForTests()
        com.example.scanpro.scanner.ScanSessionClaims.claim("failed", com.example.scanpro.scanner.ScanSessionClaims.SCREEN)
        assertTrue(KeptScanStore.collect(root, emptySet(), com.example.scanpro.scanner.ScanSessionClaims.sessions.value).isEmpty())
        com.example.scanpro.scanner.ScanSessionClaims.release("failed", com.example.scanpro.scanner.ScanSessionClaims.SCREEN)
        val listed = KeptScanStore.collect(root, emptySet(), com.example.scanpro.scanner.ScanSessionClaims.sessions.value)
        assertEquals(listOf("failed"), listed.map { it.id })
        assertEquals("Out of memory", listed.single().failure)
    }

    @Test
    fun `the recorded request gives the mode, photo order and last error`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 3)
        val photos = listOf(File(dir, "raw_2.jpg"), File(dir, "raw_0.jpg"), File(dir, "raw_1.jpg"))
        request(dir, photos, ScanMode.RECEIPT, listOf("c2", "c0", "c1"), listOf("f2", "f0", "f1"))
        File(dir, SESSION_IMPORT_FAILED).writeText("Out of memory\n")
        val scan = KeptScanStore.collect(root, emptySet()).single()
        assertEquals(ScanMode.RECEIPT, scan.mode)
        assertEquals(photos.map { it.name }, scan.photos.map { it.name })
        assertEquals("Out of memory", scan.failure)
        assertTrue(scan.expiresAt > scan.keptAt)
    }

    @Test
    fun `recorded photos outside the session folder are ignored`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 2)
        val outside = temp.newFile("private.jpg").also { it.writeText("not a scan photo") }
        val sibling = File(session(root, "other", photos = 1), "raw_0.jpg")
        request(dir, listOf(outside, sibling), ScanMode.DOCUMENT, emptyList(), emptyList())
        val scan = KeptScanStore.collect(root, emptySet()).first { it.id == "s" }
        // Nothing recorded is usable, so the session's own photos are listed instead.
        assertEquals(listOf("raw_0.jpg", "raw_1.jpg"), scan.photos.map { it.name }.sorted())
        assertTrue(scan.photos.all { it.parentFile == dir })
    }

    @Test
    fun `a retry never sends a recorded photo from outside the session folder`() {
        val dir = session(temp.newFolder("sessions"), "s", photos = 1)
        val inside = File(dir, "raw_0.jpg")
        val outside = temp.newFile("elsewhere.jpg").also { it.writeText("not a scan photo") }
        request(dir, listOf(outside, inside), ScanMode.DOCUMENT, listOf("c-out", "c0"), listOf("f-out", "f0"))
        val input = KeptScanStore.retryInput(dir, listOf(inside))
        assertArrayEquals(arrayOf(uri(inside)), input.getNullableStringArray(ImportScanWorker.KEY_URIS))
        assertArrayEquals(arrayOf("c0"), input.getNullableStringArray(ImportScanWorker.KEY_CROPS))
        assertArrayEquals(arrayOf("f0"), input.getNullableStringArray(ImportScanWorker.KEY_FILTERS))
    }

    @Test
    fun `a retry keeps each remaining photo's outline and filter`() {
        val dir = session(temp.newFolder("sessions"), "s", photos = 3)
        val photos = (0..2).map { File(dir, "raw_$it.jpg") }
        request(dir, photos, ScanMode.BOOK, listOf("c0", "c1", "c2"), listOf("f0", "f1", "f2"))
        photos[1].delete()
        val input = KeptScanStore.retryInput(dir, listOf(photos[0], photos[2]))
        assertArrayEquals(arrayOf(uri(photos[0]), uri(photos[2])), input.getNullableStringArray(ImportScanWorker.KEY_URIS))
        assertArrayEquals(arrayOf("c0", "c2"), input.getNullableStringArray(ImportScanWorker.KEY_CROPS))
        assertArrayEquals(arrayOf("f0", "f2"), input.getNullableStringArray(ImportScanWorker.KEY_FILTERS))
        assertEquals(ScanMode.BOOK.name, input.getString(ImportScanWorker.KEY_MODE))
    }

    @Test
    fun `without a recorded request every photo is sent for the importer to outline`() {
        val dir = session(temp.newFolder("sessions"), "s", photos = 2)
        val photos = (0..1).map { File(dir, "raw_$it.jpg") }
        val input = KeptScanStore.retryInput(dir, photos)
        assertArrayEquals(photos.map(::uri).toTypedArray(), input.getNullableStringArray(ImportScanWorker.KEY_URIS))
        assertNull(input.getNullableStringArray(ImportScanWorker.KEY_CROPS))
        assertEquals(ScanMode.DOCUMENT.name, input.getString(ImportScanWorker.KEY_MODE))
        // Save now of such a scan must outline the pages, not save whole photos.
        assertEquals("1", input.getString(ImportScanWorker.KEY_DETECT_CROPS))
    }

    @Test
    fun `with a recorded request the outlines are the recorded ones and nothing is detected`() {
        val dir = session(temp.newFolder("sessions"), "s", photos = 1)
        val photo = File(dir, "raw_0.jpg")
        request(dir, listOf(photo), ScanMode.DOCUMENT, listOf("c0"), listOf("f0"))
        assertNull(KeptScanStore.retryInput(dir, listOf(photo)).getString(ImportScanWorker.KEY_DETECT_CROPS))
    }

    @Test
    fun `photos moved from the old cache folder are found by name`() {
        val legacy = temp.newFolder("cache_root")
        val root = temp.newFolder("files_root")
        val old = session(legacy, "s1", photos = 2)
        val photos = old.listFiles()!!.filter { it.name.endsWith(".jpg") }.sortedBy { it.name }
        request(old, photos, ScanMode.BOOK, listOf("c0", "c1"), listOf("f0", "f1"))

        KeptScanStore.adoptLegacySessions(legacy, root, activeSessions = emptySet())

        val moved = File(root, "s1")
        assertTrue(moved.isDirectory && !old.exists())
        val input = KeptScanStore.retryInput(moved, photos.map { File(moved, it.name) })
        assertArrayEquals(photos.map { uri(File(moved, it.name)) }.toTypedArray(), input.getStringArray(ImportScanWorker.KEY_URIS))
        assertArrayEquals(arrayOf("c0", "c1"), input.getStringArray(ImportScanWorker.KEY_CROPS))
    }

    @Test
    fun `a running import's old session is not moved`() {
        val legacy = temp.newFolder("cache_root")
        val root = temp.newFolder("files_root")
        session(legacy, "s1", photos = 1)
        KeptScanStore.adoptLegacySessions(legacy, root, activeSessions = setOf("s1"))
        assertTrue(File(legacy, "s1").isDirectory && !File(root, "s1").exists())
    }

    @Test
    fun `when no recorded photo is left the photos present are sent in the recorded mode`() {
        val dir = session(temp.root, "s1", photos = 1)
        val gone = File(temp.root, "elsewhere/gone.jpg")
        request(dir, listOf(gone), ScanMode.BOOK, listOf("c0"), listOf("f0"))
        val photos = dir.listFiles()!!.filter { it.name.endsWith(".jpg") }
        val input = KeptScanStore.retryInput(dir, photos)
        assertArrayEquals(photos.map(::uri).toTypedArray(), input.getStringArray(ImportScanWorker.KEY_URIS))
        assertEquals(0, input.getStringArray(ImportScanWorker.KEY_CROPS)!!.size)
        assertEquals(ScanMode.BOOK.name, input.getString(ImportScanWorker.KEY_MODE))
    }

    @Test
    fun `a scan never saved is listed as not finished unless a screen holds it`() {
        val root = temp.newFolder("sessions")
        session(root, "killed", photos = 2, pending = false)
        session(root, "open", photos = 3, pending = false)
        session(root, "failed", photos = 1)
        session(root, "no photos", photos = 0, pending = false)
        val listed = KeptScanStore.collect(root, emptySet(), heldSessions = setOf("open"))
        assertEquals(setOf("killed", "failed"), listed.map { it.id }.toSet())
        assertTrue(listed.first { it.id == "killed" }.notFinished)
        assertEquals("a failed import is not 'not finished'", false, listed.first { it.id == "failed" }.notFinished)
        assertEquals(2, listed.first { it.id == "killed" }.photos.size)
    }

    @Test
    fun `a restored screen that claims its session makes it vanish from the list, so it is never listed twice`() {
        val root = temp.newFolder("sessions")
        session(root, "s", photos = 2, pending = false)
        assertEquals(listOf("s"), KeptScanStore.collect(root, emptySet(), emptySet()).map { it.id })
        // Android restores the camera screen: it claims the session when composed.
        assertEquals(emptyList<String>(), KeptScanStore.collect(root, emptySet(), setOf("s")).map { it.id })
    }

    @Test
    fun `save now sends the photos of a never-saved scan as they are`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 2, pending = false)
        val scan = KeptScanStore.collect(root, emptySet()).single()
        val input = KeptScanStore.retryInput(dir, scan.photos)
        assertEquals(2, input.getNullableStringArray(ImportScanWorker.KEY_URIS)!!.size)
    }

    @Test
    fun `save now of a never-saved scan uses the review edits kept beside its photos`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 3, pending = false)
        val quad = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f))
        val inked = PageAdjustments(contrast = 1.2f, penInk = PenInk.BLUE)
        writeSessionPageOrder(dir, listOf("raw_2.jpg", "raw_0.jpg", "raw_1.jpg"))
        writeSessionReviewState(dir, SessionReviewState(
            pages = mapOf(
                "raw_2.jpg" to SessionPageReview(quad, PageFilter.ORIGINAL, inked),
                "raw_0.jpg" to SessionPageReview(filter = PageFilter.entries.last()),
                "raw_1.jpg" to SessionPageReview(),
            ),
            mode = ScanMode.BOOK, name = "Lease", folder = "Bills", fallbackFilter = PageFilter.ORIGINAL,
            fallbackAdjustments = PageAdjustments(contrast = 1.3f), bookHalves = listOf("raw_1.jpg"),
        ))
        val scan = KeptScanStore.collect(root, emptySet()).single()
        assertEquals(ScanMode.BOOK, scan.mode)
        val input = KeptScanStore.retryInput(dir, scan.photos)
        assertEquals(listOf("raw_2.jpg", "raw_0.jpg", "raw_1.jpg"), input.getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(it!!).name })
        assertEquals(ScanMode.BOOK.name, input.getString(ImportScanWorker.KEY_MODE))
        assertEquals("Lease", input.getString(ImportScanWorker.KEY_TITLE))
        assertEquals("Bills", input.getString(ImportScanWorker.KEY_FOLDER))
        val crops = input.getNullableStringArray(ImportScanWorker.KEY_CROPS)!!
        assertEquals(quad, JsonCodec.decodeCrop(crops[0]))
        // raw_0 has no outline: the importer finds it; raw_1 is a book half, cut out already.
        assertEquals("", crops[1])
        assertEquals(CropQuad.DEFAULT, JsonCodec.decodeCrop(crops[2]))
        assertEquals("1", input.getString(ImportScanWorker.KEY_DETECT_CROPS))
        assertEquals(listOf(PageFilter.ORIGINAL.name, PageFilter.entries.last().name, PageFilter.ORIGINAL.name), input.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.toList())
        val adjustments = input.getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)!!.map { JsonCodec.decodeAdjustments(it) }
        assertEquals(PenInk.BLUE, adjustments[0].penInk)
        assertEquals(PageAdjustments(contrast = 1.3f), adjustments[1])
        // What the worker reads: the blank entry keeps its place.
        val read = ImportScanWorker.cropsOf(crops, detectCrops = true)
        assertEquals(listOf(quad, null, CropQuad.DEFAULT), read)
    }

    @Test
    fun `save now with every page outlined detects nothing`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 1, pending = false)
        writeSessionReviewState(dir, SessionReviewState(pages = mapOf("raw_0.jpg" to SessionPageReview(quad = CropQuad.DEFAULT))))
        val input = KeptScanStore.retryInput(dir, sessionPhotos(dir))
        assertNull(input.getString(ImportScanWorker.KEY_DETECT_CROPS))
        assertEquals(ScanMode.DOCUMENT.name, input.getString(ImportScanWorker.KEY_MODE))
    }

    @Test
    fun `a recorded request wins over the review edits`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "s", photos = 1)
        val photo = File(dir, "raw_0.jpg")
        request(dir, listOf(photo), ScanMode.ID_CARD, listOf(""), listOf("ORIGINAL"))
        writeSessionReviewState(dir, SessionReviewState(pages = mapOf("raw_0.jpg" to SessionPageReview()), mode = ScanMode.BOOK, name = "x"))
        val input = KeptScanStore.retryInput(dir, listOf(photo))
        assertEquals(ScanMode.ID_CARD.name, input.getString(ImportScanWorker.KEY_MODE))
        assertNull(input.getString(ImportScanWorker.KEY_TITLE))
        assertEquals(ScanMode.ID_CARD, KeptScanStore.collect(root, emptySet()).single().mode)
    }

    /** F886: the import that waited knew only the photos copied at first, so Save now lost what was added after Continue. */
    @Test
    fun `save now after Continue saves the pages as they are now, not the import that waited`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, "gallery_1", photos = 2, pending = false)
        val inked = PageAdjustments(contrast = 1.2f, penInk = PenInk.BLUE)
        val waiting = ImportRequest.Builder()
            .putStringArray(ImportScanWorker.KEY_URIS, arrayOf(uri(File(dir, "raw_0.jpg")), uri(File(dir, "raw_1.jpg"))))
            .putString(ImportScanWorker.KEY_MODE, ScanMode.DOCUMENT.name)
            .putString(ImportScanWorker.KEY_FOLDER, "Bills")
            .putStringArray(ImportScanWorker.KEY_FILTERS, arrayOf(PageFilter.ORIGINAL.name, PageFilter.entries.last().name))
            .putStringArray(ImportScanWorker.KEY_ADJUSTMENTS, arrayOf(JsonCodec.encodeAdjustments(inked), ""))
            .build()
        File(dir, SESSION_IMPORT_REQUEST).writeText(waiting.toJson())

        // Continue: the camera starts from what that import would have made.
        val review = KeptScanStore.reviewToResume(dir)!!
        assertEquals("Bills", review.folder)
        assertEquals(listOf(PageFilter.ORIGINAL, PageFilter.entries.last()), review.pages.values.map { it.filter })
        assertEquals(PenInk.BLUE, review.pages.getValue("raw_0.jpg").adjustments?.penInk)
        assertEquals("the review outlines a gallery photo", listOf(null, null), review.pages.values.map { it.quad })
        assertEquals(emptyList<String>(), review.googlePages)
        KeptScanStore.takeOver(dir, review)
        assertTrue(!File(dir, SESSION_IMPORT_REQUEST).exists())
        assertEquals(review, KeptScanStore.reviewToResume(dir))

        // A page more, one taken again, and the app is closed.
        File(dir, "raw_1.jpg").delete()
        File(dir, "raw_1b.jpg").writeText("again")
        File(dir, "raw_2.jpg").writeText("added")
        writeSessionPageOrder(dir, listOf("raw_0.jpg", "raw_1b.jpg", "raw_2.jpg"))
        val scan = KeptScanStore.collect(root, emptySet()).single()
        assertEquals(3, scan.photos.size)
        val input = KeptScanStore.retryInput(dir, scan.photos)
        assertEquals(listOf("raw_0.jpg", "raw_1b.jpg", "raw_2.jpg"), input.getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(it!!).name })
        assertEquals("Bills", input.getString(ImportScanWorker.KEY_FOLDER))
        assertEquals(PageFilter.ORIGINAL.name, input.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.first())
    }

    @Test
    fun `pages of the Google scanner are picked up whole, and a failed save keeps its request`() {
        val root = temp.newFolder("sessions")
        val dir = session(root, GoogleScanStaging.GOOGLE_PREFIX + "1", photos = 2, pending = false)
        request(dir, listOf(File(dir, "raw_0.jpg"), File(dir, "raw_1.jpg")), ScanMode.DOCUMENT, emptyList(), listOf("ORIGINAL", "ORIGINAL"))
        val review = KeptScanStore.reviewToResume(dir)!!
        assertEquals(listOf(CropQuad.DEFAULT, CropQuad.DEFAULT), review.pages.values.map { it.quad })
        assertEquals(listOf("raw_0.jpg", "raw_1.jpg"), review.googlePages)
        File(dir, SESSION_PENDING_IMPORT).createNewFile()
        KeptScanStore.takeOver(dir, review)
        assertTrue("the saving work's own request", File(dir, SESSION_IMPORT_REQUEST).exists())
    }

    @Test
    fun `without detection the worker reads outlines as before`() {
        assertEquals(listOf(CropQuad.DEFAULT), ImportScanWorker.cropsOf(arrayOf(null, ""), detectCrops = false))
        assertEquals(emptyList<CropQuad?>(), ImportScanWorker.cropsOf(null, detectCrops = true))
    }
}
