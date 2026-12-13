package com.example.scanpro.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R95: sorting by name with accents folded and numbers by value; version 4 libraries get the keys filled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TitleSortMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun keysSortAsAPersonWould() {
        val titles = listOf("Zebra", "scan 10", "Émile", "Scan 2", "apple", "Ångström")
        assertEquals(listOf("Ångström", "apple", "Émile", "Scan 2", "scan 10", "Zebra"), titles.sortedBy { TitleSortKey.of(it) })
    }

    private fun <T> io(block: () -> T): T {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try { return executor.submit(java.util.concurrent.Callable(block)).get() } finally { executor.shutdown() }
    }

    @Test fun aVersion4LibraryGetsItsSortKeys() {
        val name = "migration_v4_test.db"
        val schema = JSONObject(File("schemas/com.example.scanpro.data.ScanRoomDatabase/4.json").readText()).getJSONObject("database")
        context.getDatabasePath(name).parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices") ?: continue
                for (k in 0 until indices.length()) db.execSQL(indices.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            for ((id, title) in listOf("a" to "Scan 10", "b" to "Émile", "c" to "Scan 2")) {
                db.execSQL(
                    "INSERT INTO documents (id, title, created_at, updated_at, pdf_path, size_bytes, is_favorite, tags_json, folder_name, " +
                        "pdf_quality, pdf_page_size, searchable_pdf, page_numbers, scan_mode, ocr_script, trashed_at) VALUES " +
                        "('$id', '$title', 1, 1, '', 0, 0, '[]', '', 'BALANCED', 'AUTO', 1, 0, 'DOCUMENT', 'LATIN', 0)"
                )
            }
            db.version = 4
        }
        val library = DocumentDatabase(context, name)
        io { library.search("scan") } // opens (and migrates) the library
        library.close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT id FROM documents ORDER BY title_sort", null).use { c ->
                val order = generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
                assertEquals(listOf("b", "c", "a"), order)
            }
        }
    }
}
