package com.example.scanpro.feature.phonepdfs

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** MediaStore's Files collection, as far as PhonePdfSource asks it: rows filtered by the MIME types in the selection. */
class FakeMediaProvider : ContentProvider() {
    var lastSelection: String? = null
    val rows = mutableListOf<Array<Any?>>()

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        lastSelection = selection
        val cursor = MatrixCursor(projection)
        val wanted = selectionArgs.orEmpty().toSet()
        // Rows are [id, name, size, modified seconds, mime, relative path]; columns follow the projection's order.
        rows.filter { it[4] in wanted }.sortedByDescending { it[3] as Long }.forEach { cursor.addRow(it) }
        return cursor
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

/** MediaStore's Files collection as SQLite answers it, so the selection itself is what picks the rows. */
class SqliteMediaProvider : ContentProvider() {
    val selections = mutableListOf<String>()
    private val db = SQLiteDatabase.create(null).apply {
        execSQL("CREATE TABLE files (_id INTEGER PRIMARY KEY, _display_name TEXT, _size INTEGER, date_modified INTEGER, mime_type TEXT, _data TEXT, relative_path TEXT)")
    }

    fun add(path: String, mime: String?) {
        val relative = path.removePrefix(Environment.getExternalStorageDirectory().absolutePath).trimStart('/')
        db.insertOrThrow("files", null, ContentValues().apply {
            // The scanner before Android 10 leaves the display name out for files that are not media.
            put("_size", 1L); put("date_modified", 1_600_000_000L); put("mime_type", mime); put("_data", path)
            put("_display_name", if (mime == null) null else path.substringAfterLast('/'))
            put("relative_path", relative.substringBeforeLast('/', "") + "/")
        })
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        selections += selection.orEmpty()
        return db.query("files", projection, selection, selectionArgs, null, null, sortOrder)
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhonePdfSourceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun queryAsksMediaStoreByMimeTypeAndMapsRows() {
        val provider = Robolectric.buildContentProvider(FakeMediaProvider::class.java).create(MediaStore.AUTHORITY).get()
        provider.rows += arrayOf<Any?>(1L, "Bill.pdf", 2048L, 1_700_000_000L, "application/pdf", "Download/")
        provider.rows += arrayOf<Any?>(2L, "photo.jpg", 4096L, 1_700_000_500L, "image/jpeg", "DCIM/Camera/")
        provider.rows += arrayOf<Any?>(3L, ".hidden.pdf", 1L, 1_700_000_100L, "application/pdf", "Download/")
        provider.rows += arrayOf<Any?>(4L, "Report.docx", 10L, 1_600_000_000L,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Documents/Work/")
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

        val docs = PhonePdfSource.query(resolver, listOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"), 10)

        assertTrue(provider.lastSelection.orEmpty().contains("mime_type IN (?,?)"))
        assertEquals(listOf("Bill.pdf", "Report.docx"), docs.map { it.name })
        val bill = docs.first()
        assertEquals(PhoneFileKind.PDF, bill.kind)
        assertEquals("Download", bill.folder)
        assertEquals(2048L, bill.size)
        assertEquals(1_700_000_000_000L, bill.modified)
        assertEquals(Uri.parse("content://media/external/file/1"), bill.uri)
        assertEquals(PhoneFileKind.WORD, docs[1].kind)
        assertEquals(1, PhonePdfSource.query(resolver, listOf("application/pdf", "image/jpeg"), 1).size)
    }

    private fun sqliteProvider() =
        Robolectric.buildContentProvider(SqliteMediaProvider::class.java).create(MediaStore.AUTHORITY).get()

    /** Android 7 to 9 index most Office files with no type at all, and PPT under an old one. */
    @Test @Config(sdk = [28]) fun officeFilesWithoutATypeAreListedBeforeAndroid10() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        val root = Environment.getExternalStorageDirectory()
        val provider = sqliteProvider()
        provider.add("$root/Download/a.pdf", "application/pdf")
        provider.add("$root/Documents/Work/Report.docx", null)
        provider.add("$root/Download/Bill.XLSX", null)
        provider.add("$root/Download/list.csv", null)
        provider.add("$root/Download/notes.rtf", null)
        provider.add("$root/Download/old.ppt", "application/mspowerpoint")
        provider.add("/storage/1234-5678/Slides/card.pptx", null)
        provider.add("$root/Music/song.mp3", "audio/mpeg")
        provider.add("$root/Pictures/untyped.jpg", null)
        provider.add("$root/Android/data/com.other.app/files/private.csv", null)
        provider.add("/storage/1234-5678/Android/data/com.other.app/files/card.csv", null)
        provider.add("$root/.cache/hidden.rtf", null)
        provider.add(File(root, "Download/folder.docx").apply { mkdirs() }.path, null)

        val found = PhonePdfSource.load(context).associateBy { it.name }

        assertEquals(setOf("a.pdf", "Report.docx", "Bill.XLSX", "list.csv", "notes.rtf", "old.ppt", "card.pptx"), found.keys)
        val expected = mapOf(
            "a.pdf" to PhoneFileKind.PDF, "Report.docx" to PhoneFileKind.WORD, "Bill.XLSX" to PhoneFileKind.EXCEL,
            "list.csv" to PhoneFileKind.EXCEL, "notes.rtf" to PhoneFileKind.WORD, "old.ppt" to PhoneFileKind.POWERPOINT,
            "card.pptx" to PhoneFileKind.POWERPOINT
        )
        assertEquals(expected, found.mapValues { it.value.kind })
        assertEquals("application/vnd.ms-powerpoint", found.getValue("old.ppt").mimeType)
        found.values.forEach { assertEquals(PhoneFiles.mimeForName(it.name), it.mimeType) }
        assertEquals("Documents/Work", found.getValue("Report.docx").folder)
        assertEquals("only the document query looks at names", listOf(true, false), provider.selections.map { "LIKE" in it })
    }

    @Test fun laterAndroidIsAskedByTypeOnlyAndRtfIsWord() {
        val root = Environment.getExternalStorageDirectory()
        val provider = sqliteProvider()
        provider.add("$root/Download/notes.rtf", "text/rtf")
        provider.add("$root/Download/untyped.docx", null)

        val found = PhonePdfSource.query(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            PhoneFiles.MIME_TYPES.getValue(PhoneFileKind.WORD), 10, PhoneFiles.DOCUMENT_EXTENSIONS
        )

        assertEquals(listOf("notes.rtf" to PhoneFileKind.WORD), found.map { it.name to it.kind })
        assertTrue("LIKE" !in provider.selections.single())
    }

    @Test fun walkFindsListedFilesAndSkipsPrivateAndHiddenFolders() = runBlocking {
        val root = temp.newFolder("storage")
        fun put(path: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText("x") }
        put("Download/Bill.pdf")
        put("Documents/Work/Report.docx")
        put("DCIM/Camera/IMG_1.jpg")
        put("Music/song.mp3")
        put("Android/data/com.other.app/files/secret.pdf")
        put(".hidden/private.pdf")
        put("Download/.partial.pdf")

        val found = PhonePdfSource.walk(root)

        assertEquals(setOf("Bill.pdf", "Report.docx", "IMG_1.jpg"), found.map { it.name }.toSet())
        val bill = found.single { it.name == "Bill.pdf" }
        assertEquals("Download", bill.folder)
        assertEquals("file", bill.uri.scheme)
        assertEquals(File(root, "Download/Bill.pdf").absolutePath, bill.path)
    }

    @Test fun nothingIsListedWithoutAccess() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(false, PhonePdfSource.hasAccess(context))
        assertEquals(emptyList<PhoneFile>(), PhonePdfSource.load(context))
    }
}
