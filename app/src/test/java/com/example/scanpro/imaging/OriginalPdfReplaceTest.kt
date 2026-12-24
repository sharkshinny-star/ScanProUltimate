package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Save to the original (PLAN-edit-3): the original is never lost. A write that fails part-way puts it back, a bad
 * edited file is refused before anything is written, a protected source stays protected, the version before the edits
 * is always kept, and PDFs ScanPro may not write to are offered Save a copy only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OriginalPdfReplaceTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "replace_test").apply { deleteRecursively(); mkdirs() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun pdf(name: String, pages: Int): File = File(dir, name).also { f -> PDDocument().use { d -> repeat(pages) { d.addPage(PDPage()) }; d.save(f) } }

    /** An "original" held in memory; [failAfter] bytes into the next write, that write throws. */
    private inner class Original(var bytes: ByteArray) {
        var failAfter: Int? = null
        fun read() = ByteArrayInputStream(bytes)
        fun write(): OutputStream {
            bytes = ByteArray(0) // "wt" truncates as soon as the stream opens
            val limit = failAfter.also { failAfter = null }
            return object : OutputStream() {
                val buffer = java.io.ByteArrayOutputStream()
                override fun write(b: Int) {
                    if (limit != null && buffer.size() >= limit) { bytes = buffer.toByteArray(); throw IOException("disk full") }
                    buffer.write(b)
                }
                override fun close() { bytes = buffer.toByteArray() }
            }
        }
    }

    @Test fun replacesTheOriginalAndKeepsTheVersionBefore() {
        val before = pdf("before.pdf", 1).readBytes()
        val edited = pdf("edited.pdf", 2)
        val original = Original(before)
        val safety = File(dir, "safety.pdf")
        val outcome = OriginalPdfReplace.replace(edited, null, false, safety, original::read, original::write)
        assertTrue(outcome is OriginalPdfReplace.Outcome.Replaced)
        assertArrayEquals(edited.readBytes(), original.bytes)
        assertArrayEquals(before, safety.readBytes())
    }

    @Test fun aWriteThatFailsHalfWayPutsTheOriginalBack() {
        val before = pdf("before.pdf", 1).readBytes()
        val edited = pdf("edited.pdf", 3)
        val original = Original(before).apply { failAfter = 100 }
        val safety = File(dir, "safety.pdf")
        val outcome = OriginalPdfReplace.replace(edited, null, false, safety, original::read, original::write)
        assertTrue(outcome.toString(), outcome is OriginalPdfReplace.Outcome.Restored)
        assertArrayEquals(before, original.bytes)
        assertArrayEquals(before, safety.readBytes())
    }

    /** keep-2: the app or phone can stop during the write, so the only good copy must already be where it is listed. */
    @Test fun aWriteCutShortByTheProcessEndingLeavesTheVersionBeforeInTheListedFolder() {
        val before = pdf("before.pdf", 1).readBytes()
        val edited = pdf("edited.pdf", 3)
        val listed = File(dir, "listed").apply { mkdirs() }
        val steps = mutableListOf<String>()
        var original = before
        try {
            OriginalPdfReplace.replace(
                edited, null, false, File(dir, "safety.pdf"),
                secure = { copy -> steps += "secure"; File(listed, "kept.pdf").also { assertTrue(copy.renameTo(it)) } },
                readOriginal = { ByteArrayInputStream(original) },
                writeOriginal = {
                    steps += "write"
                    original = ByteArray(0)
                    object : OutputStream() {
                        override fun write(b: Int) { original += b.toByte(); if (original.size == 10) throw ProcessEnded() }
                    }
                }
            )
            org.junit.Assert.fail("the write was not cut short")
        } catch (_: ProcessEnded) {
        }
        assertTrue("the original is cut off", original.size == 10)
        assertTrue(steps.toString(), steps == listOf("secure", "write"))
        assertArrayEquals(before, listed.listFiles()!!.single().readBytes())
    }

    /** Stands in for the process ending: not an Exception, so nothing in replace() can tidy up after it. */
    private class ProcessEnded : Error()

    @Test fun aFailedWriteIsPutBackFromTheSecuredCopy() {
        val before = pdf("before.pdf", 1).readBytes()
        val original = Original(before).apply { failAfter = 100 }
        val secured = File(dir, "secured.pdf")
        val outcome = OriginalPdfReplace.replace(
            pdf("edited.pdf", 3), null, false, File(dir, "safety.pdf"),
            original::read, original::write, secure = { copy -> assertTrue(copy.renameTo(secured)); secured }
        )
        assertTrue(outcome.toString(), outcome is OriginalPdfReplace.Outcome.Restored)
        assertTrue(outcome.safetyCopy == secured)
        assertArrayEquals(before, original.bytes)
        assertArrayEquals(before, secured.readBytes())
    }

    @Test fun nothingIsWrittenWhenTheCopyCannotBeSecured() {
        val before = pdf("before.pdf", 1).readBytes()
        val original = Original(before)
        var writes = 0
        val outcome = OriginalPdfReplace.replace(
            pdf("edited.pdf", 2), null, false, File(dir, "safety.pdf"),
            original::read, { writes++; original.write() }, secure = { throw IOException("disk full") }
        )
        assertTrue(outcome is OriginalPdfReplace.Outcome.Untouched)
        assertTrue(writes == 0)
        assertArrayEquals(before, original.bytes)
    }

    @Test fun aBrokenEditedFileIsRefusedBeforeAnythingIsWritten() {
        val before = pdf("before.pdf", 1).readBytes()
        val edited = File(dir, "broken.pdf").apply { writeText("not a pdf") }
        var writes = 0
        val original = Original(before)
        val outcome = OriginalPdfReplace.replace(edited, null, false, File(dir, "safety.pdf"), original::read, { writes++; original.write() })
        assertTrue(outcome is OriginalPdfReplace.Outcome.Untouched)
        assertTrue(writes == 0)
        assertArrayEquals(before, original.bytes)
    }

    @Test fun aProtectedSourceStaysProtected() {
        val before = pdf("before.pdf", 1)
        val locked = File(dir, "locked.pdf")
        PdfSecurity.protect(pdf("edited.pdf", 1), locked, "secret", enforceMinimum = false)
        val original = Original(before.readBytes())
        val ok = OriginalPdfReplace.replace(locked, "secret", true, File(dir, "s1.pdf"), original::read, original::write)
        assertTrue(ok is OriginalPdfReplace.Outcome.Replaced)
        assertArrayEquals(locked.readBytes(), original.bytes)

        // An open edited file must not replace a protected original.
        val second = Original(locked.readBytes())
        val refused = OriginalPdfReplace.replace(pdf("open.pdf", 1), null, true, File(dir, "s2.pdf"), second::read, second::write)
        assertTrue(refused is OriginalPdfReplace.Outcome.Untouched)
        assertArrayEquals(locked.readBytes(), second.bytes)
    }

    /** Review of PLAN-edit-3: a PDF with only an owner password opens freely, but must not be saved over without it. */
    @Test fun anOwnerPasswordOnlyPdfIsSeenAsEncrypted() {
        val plain = pdf("plain.pdf", 1)
        val restricted = File(dir, "restricted.pdf")
        PDDocument().use { d ->
            d.addPage(PDPage())
            val permissions = com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission().apply { setCanPrint(false); setCanExtractContent(false) }
            d.protect(com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner", "", permissions).apply { encryptionKeyLength = 128 })
            d.save(restricted)
        }
        assertFalse(isEncryptedOrUnreadable(context, Uri.fromFile(plain)))
        assertTrue(isEncryptedOrUnreadable(context, Uri.fromFile(restricted)))
        assertTrue(isEncryptedOrUnreadable(context, Uri.fromFile(File(dir, "missing.pdf"))))
    }

    @Test fun filesScanProMayNotWriteAreOfferedSaveACopyOnly() {
        assertFalse(canWriteOriginal(context, Uri.fromFile(pdf("plain.pdf", 1))))
        assertFalse(canWriteOriginal(context, Uri.parse("content://${context.packageName}.files/results/a.pdf")))
        // Robolectric grants every URI permission to the app itself, so a provider's missing write grant is a device check.
    }
}
