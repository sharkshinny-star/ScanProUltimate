package com.example.scanpro.data

import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.model.PdfQuality
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** R170: an import that cannot fit is refused with the plain "not enough free space" message and leaves nothing behind. */
class ImportLowStorageTest : RepositoryTestBase() {
    private fun delivered(name: String): Uri = Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(ByteArray(4096) { 1 }) })

    @Test fun anImportThatCannotFitIsRefusedAndLeavesNoFiles() = runBlocking {
        StorageSpace.availableBytes = { 1024L }
        val dest = File(context.filesDir, "documents")
        try {
            repository.importScan(null, listOf(delivered("big.jpg")), PdfQuality.BALANCED, autoTitle = false)
            fail("the import should be refused")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_no_space, expected.messageRes)
        }
        assertTrue("no document folder is left", dest.listFiles().orEmpty().none { it.isDirectory && it.list().orEmpty().isNotEmpty() })
    }

    @Test fun aCopyThatFailsPartWayDoesNotLeaveAHalfCopiedFile() {
        StorageSpace.availableBytes = { 1024L }
        val target = File(context.cacheDir, "copied.bin")
        try {
            DocumentStore(context, db, ocr, SettingsStore(context)).copyUri(delivered("src.bin"), target)
            fail("the copy should be refused")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_no_space, expected.messageRes)
        }
        assertTrue(!target.exists())
    }
}
