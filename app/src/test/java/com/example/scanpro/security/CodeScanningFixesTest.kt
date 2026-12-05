package com.example.scanpro.security

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.ui.isForeignContentUri
import com.example.scanpro.imaging.OfficeConversionException
import com.example.scanpro.imaging.OfficeToHtml
import com.example.scanpro.imaging.PdfToolsEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The four code-scanning alerts that were real on the release branch (#7, #8, #5, #3); see F368. */
@RunWith(RobolectricTestRunner::class)
class CodeScanningFixesTest {

    private val own = "com.scanpro.android"

    @Test
    fun ownProvidersAreRefusedEvenWithAUserPrefixPortOrCapitals() {
        listOf(
            "content://0@com.scanpro.android.files/locked/a.pdf",
            "content://10@com.scanpro.android.fileprovider/x",
            "content://com.scanpro.android.files/x",
            "content://com.scanpro.android/x",
            "content://COM.ScanPro.Android.files/x",
            "content://com.scanpro.android.files:80/x",
            "content://user:pw@com.scanpro.android.files/x",
            "content://0%40com.scanpro.android.files/x",
            "file:///data/data/com.scanpro.android/files/a.pdf",
            "content:///x"
        ).forEach { assertFalse(it, isForeignContentUri(Uri.parse(it), own)) }
    }

    @Test
    fun otherAppsFilesAreStillAccepted() {
        listOf(
            "content://com.android.providers.media.documents/document/image%3A12",
            "content://com.google.android.apps.photos.contentprovider/0/1/x",
            "content://com.scanpro.application/x",
            "CONTENT://com.whatsapp.provider.media/item/1"
        ).forEach { assertTrue(it, isForeignContentUri(Uri.parse(it), own)) }
    }

    @Test
    fun toolCopyStopsAtTheLimitAndLeavesNothingBehind() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = File(context.filesDir, "big.bin").apply { writeBytes(ByteArray(5000)) }
        assertThrows(UserFacingException::class.java) {
            PdfToolsEngine.copyUriToTemp(context, Uri.fromFile(source), "copy.bin", maxBytes = 1000)
        }
        assertFalse(File(context.cacheDir, "copy.bin").exists())
        // Under the limit the copy is whole.
        val ok = PdfToolsEngine.copyUriToTemp(context, Uri.fromFile(source), "copy.bin", maxBytes = 5000)
        assertEquals(5000L, ok.length())
    }

    @Test
    fun theShareCapMessageNamesBothCounts() {
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        assertEquals(
            "Only the first 200 of 250 shared files will be imported",
            res.getQuantityString(com.example.scanpro.R.plurals.err_share_too_many_files, 200, 200, 250)
        )
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun skippedOfficePartsCountTowardsTheUnpackLimit() {
        val bytes = zip("junk1.bin" to ByteArray(600_000), "junk2.bin" to ByteArray(600_000), "word/document.xml" to ByteArray(10))
        val error = assertThrows(OfficeConversionException::class.java) {
            OfficeToHtml.readZip(ByteArrayInputStream(bytes), "Word", maxScanned = 1_000_000) { it == "word/document.xml" }
        }
        assertTrue(error.message!!.contains("too large"))
        // The same file within the limit reads the wanted part only.
        val parts = OfficeToHtml.readZip(ByteArrayInputStream(bytes), "Word", maxScanned = 2_000_000) { it == "word/document.xml" }
        assertEquals(setOf("word/document.xml"), parts.keys)
    }

    @Test
    fun tooManyOfficePartsAreRefused() {
        val bytes = zip(*Array(6) { "p$it.xml" to ByteArray(1) })
        val error = assertThrows(OfficeConversionException::class.java) {
            OfficeToHtml.readZip(ByteArrayInputStream(bytes), "Word", maxEntries = 5) { true }
        }
        assertTrue(error.message!!.contains("too many parts"))
        assertEquals(6, OfficeToHtml.readZip(ByteArrayInputStream(bytes), "Word", maxEntries = 6) { true }.size)
    }
}
