package com.example.scanpro.core.ui

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.feature.document.savePdfToPicked
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Save to device: a failed copy removes the empty file the save dialog made, and a file being replaced is there again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CopyFileToPickedUriTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val destination = Uri.parse("content://test.saved.docs/contract.pdf")
    private val deleted = mutableListOf<Uri>()
    private lateinit var saved: File

    @Before
    fun setUp() {
        Robolectric.setupContentProvider(SavedDocsProvider::class.java, "test.saved.docs")
        saved = folder.newFile("contract.pdf")
        SavedDocsProvider.file = saved
        SavedDocsProvider.knowsSize = true
        SavedDocsProvider.failWritesAfter = null
        SavedDocsProvider.failEveryWrite = false
        SavedDocsProvider.writes = 0
        SavedDocsProvider.onWriteOpened = {}
    }

    private val madeWithTools by lazy { folder.newFolder("made") }
    private val keep: (File) -> File = { from -> File(madeWithTools, from.name).also { from.copyTo(it); from.delete() } }

    @After
    fun roomAsBefore() {
        StorageSpace.availableBytes = measuredRoom
    }

    private val measuredRoom = StorageSpace.availableBytes

    private fun copy(source: File) = copyFileToPickedUri(ctx, source.absolutePath, destination, keep) { deleted += it }

    private fun newFile(text: String = "new") = folder.newFile("new.pdf").apply { writeText(text) }

    /** A PDF bigger than one step of the copy, so a save can end after its first bytes were written. */
    private fun bigFile() = folder.newFile("big.pdf").apply { writeBytes(ByteArray(400_000) { 7 }) }

    private fun leftInCache() = ctx.cacheDir.list().orEmpty().filter { it.startsWith(REPLACED_FILE_PREFIX) }

    @Test
    fun aMissingSourceLeavesTheFileBeingReplacedAsItWas() {
        saved.writeText("the old contract")
        assertEquals(PickedSave.Failed, copy(File(folder.root, "gone.pdf")))
        assertEquals("the old contract", saved.readText())
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun aMissingSourceDeletesTheEmptyFileTheDialogMade() {
        assertEquals(PickedSave.Failed, copy(File(folder.root, "gone.pdf")))
        assertEquals(listOf(destination), deleted)
    }

    @Test
    fun aFileOfUnknownSizeIsNeverDeleted() {
        SavedDocsProvider.knowsSize = false
        saved.writeText("the old contract")
        assertEquals(PickedSave.Failed, copy(File(folder.root, "gone.pdf")))
        SavedDocsProvider.failWritesAfter = 10
        assertEquals(PickedSave.Failed, copy(newFile()))
        assertEquals("the old contract", saved.readText())
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun aFailurePartWayPutsTheReplacedFileBack() {
        saved.writeText("the old contract")
        SavedDocsProvider.failWritesAfter = 10
        assertEquals(PickedSave.Failed, copy(newFile()))
        assertEquals("the write really began", 2, SavedDocsProvider.writes)
        assertEquals("the old contract", saved.readText())
        assertTrue(deleted.isEmpty())
        assertEquals(emptyList<String>(), leftInCache())
        assertEquals(emptyList<String>(), madeWithTools.list().orEmpty().toList())
    }

    @Test
    fun aFailurePartWayDeletesTheFileTheDialogMade() {
        SavedDocsProvider.failWritesAfter = 10
        assertEquals(PickedSave.Failed, copy(newFile()))
        assertEquals(listOf(destination), deleted)
    }

    @Test
    fun aStopPartWayPutsTheReplacedFileBack() {
        saved.writeText("the old contract")
        // Stop comes once the first step of the new PDF is in the file.
        val stopped = { saved.length() in 60_000L..399_999L }
        assertEquals(PickedSave.Stopped, replacePickedFile(ctx, bigFile().absolutePath, destination, false, keep, stopped))
        assertEquals("the old contract", saved.readText())
        assertEquals(emptyList<String>(), leftInCache())
    }

    @Test
    fun aFileThatCannotBePutBackIsKeptInMadeWithTools() {
        saved.writeText("the old contract")
        SavedDocsProvider.failWritesAfter = 10
        SavedDocsProvider.failEveryWrite = true
        val result = copy(newFile())
        assertEquals(PickedSave.Damaged("contract.pdf"), result)
        assertEquals("the old contract", File(madeWithTools, "contract.pdf").readText())
        assertTrue(result.failureMessage(ctx, R.string.tools_could_not_save_file).contains("contract.pdf"))
        assertTrue(deleted.isEmpty())
        assertEquals(emptyList<String>(), leftInCache())
    }

    @Test
    fun withoutRoomForACopyTheSaveGoesOn() {
        saved.writeText("the old contract")
        StorageSpace.availableBytes = { StorageSpace.MARGIN_BYTES + 5 }
        assertEquals(PickedSave.Saved, copy(newFile()))
        assertEquals("new", saved.readText())
    }

    @Test
    fun aGoodCopyReplacesALongerFileCompletely() {
        saved.writeText("the old contract, much longer")
        assertEquals(PickedSave.Saved, copy(newFile()))
        assertEquals("new", saved.readText())
        assertTrue(deleted.isEmpty())
        assertEquals(emptyList<String>(), leftInCache())
    }

    /** The document and library screens' save: Stop during the copy, with the old file there again. */
    @Test
    fun stoppingTheDocumentSavePutsTheReplacedFileBack() = runBlocking {
        saved.writeText("the old contract")
        val source = bigFile()
        lateinit var job: Job
        SavedDocsProvider.onWriteOpened = { job.cancel() }
        job = launch(start = CoroutineStart.LAZY) { savePdfToPicked(ctx, destination, keep) { source.absolutePath } }
        job.start()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals("the old contract", saved.readText())
        assertEquals(emptyList<String>(), leftInCache())
    }
}

/**
 * One document, as the system's file provider serves it: its name, its size when [knowsSize], and its bytes. With
 * [failWritesAfter] the first write (or [failEveryWrite]) leaves some bytes of a cut-off file and then fails.
 */
class SavedDocsProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
        if (projection?.contains(OpenableColumns.DISPLAY_NAME) == true) MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("contract.pdf")) }
        else MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(if (knowsSize) file.length() else null)) }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!mode.contains('w')) return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        writes++
        onWriteOpened()
        val cut = failWritesAfter
        if (cut != null && (writes == 1 || failEveryWrite)) {
            file.writeBytes(ByteArray(cut) { 'x'.code.toByte() })
            // A read-only end: every byte written to it fails, as when the storage is pulled out during the save.
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }
    override fun getType(uri: Uri) = "application/pdf"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        lateinit var file: File
        var knowsSize = true
        var failWritesAfter: Int? = null
        var failEveryWrite = false
        var writes = 0
        var onWriteOpened: () -> Unit = {}
    }
}
