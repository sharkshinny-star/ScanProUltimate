package com.example.scanpro.work

import androidx.work.Data
import com.example.scanpro.model.ScanMode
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
}
