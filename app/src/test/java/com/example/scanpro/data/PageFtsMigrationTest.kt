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

/**
 * F293: a version 3 library (built from the committed `schemas/.../3.json`, as an installed app has it) opens as
 * version 4 with its page text re-indexed by the unicode61 tokenizer, every row kept.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageFtsMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun <T> io(block: () -> T): T {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            return executor.submit(java.util.concurrent.Callable(block)).get()
        } finally {
            executor.shutdown()
        }
    }

    @Test
    fun `a version 3 library keeps every document and finds text in any script`() {
        val name = "migration_v3_test.db"
        val schema = JSONObject(File("schemas/com.example.scanpro.data.ScanRoomDatabase/3.json").readText()).getJSONObject("database")
        context.getDatabasePath(name).parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices") ?: continue
                for (k in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            // Plain rows, as a version 3 build wrote them.
            db.execSQL(
                "INSERT INTO documents (id, title, created_at, updated_at, pdf_path, size_bytes, is_favorite, tags_json, folder_name, " +
                    "pdf_quality, pdf_page_size, searchable_pdf, page_numbers, scan_mode, ocr_script, trashed_at) VALUES " +
                    "('doc1', 'Lease', 1, 1, '', 0, 0, '[]', '', 'BALANCED', 'AUTO', 1, 0, 'DOCUMENT', 'LATIN', 0)"
            )
            db.execSQL(
                "INSERT INTO pages (id, document_id, position, source_path, image_path, ocr_text, filter, rotation_degrees, crop_json, " +
                    "adjustments_json, annotations_json) VALUES ('p1', 'doc1', 0, '', '', 'ДОГОВОР аренды квартиры', 'AUTO', 0, '', '', '')"
            )
            db.execSQL("INSERT INTO page_fts (document_id, page_id, content) VALUES ('doc1', 'p1', 'ДОГОВОР аренды квартиры')")
            db.version = 3
        }
        val library = DocumentDatabase(context, name)
        try {
            assertEquals(listOf("doc1"), io { library.search("договор") }.map { it.id })
            assertEquals(listOf("doc1"), io { library.search("квартиры") }.map { it.id })
        } finally {
            library.close()
        }
    }
}
