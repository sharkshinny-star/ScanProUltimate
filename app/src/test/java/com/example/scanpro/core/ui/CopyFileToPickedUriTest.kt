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
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Save to device: a failed copy removes the empty file the save dialog made, never an existing file being replaced. */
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
    }

    private fun copy(source: File) = copyFileToPickedUri(ctx, source.absolutePath, destination) { deleted += it }

    @Test
    fun aMissingSourceLeavesTheFileBeingReplacedAsItWas() {
        saved.writeText("the old contract")
        assertFalse(copy(File(folder.root, "gone.pdf")))
        assertEquals("the old contract", saved.readText())
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun aMissingSourceDeletesTheEmptyFileTheDialogMade() {
        assertFalse(copy(File(folder.root, "gone.pdf")))
        assertEquals(listOf(destination), deleted)
    }

    @Test
    fun aFileOfUnknownSizeCountsAsNew() {
        SavedDocsProvider.knowsSize = false
        assertFalse(copy(File(folder.root, "gone.pdf")))
        assertEquals(listOf(destination), deleted)
    }

    @Test
    fun aGoodCopyReplacesALongerFileCompletely() {
        saved.writeText("the old contract, much longer")
        assertTrue(copy(folder.newFile("new.pdf").apply { writeText("new") }))
        assertEquals("new", saved.readText())
        assertTrue(deleted.isEmpty())
    }
}

/** One document, as the system's file provider serves it: its size when [knowsSize], and its bytes. */
class SavedDocsProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(if (knowsSize) file.length() else null)) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    override fun getType(uri: Uri) = "application/pdf"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        lateinit var file: File
        var knowsSize = true
    }
}
