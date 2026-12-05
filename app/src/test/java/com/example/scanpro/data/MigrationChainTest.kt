package com.example.scanpro.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R137: every released schema (the exported `app/schemas` 1 to 4) is rebuilt with a document, a page and its text,
 * opened by this build, and must come out as version 6 with the data intact and searchable: the automatic 1→2 and
 * 2→3 steps, 3→4 (page text index rebuilt), 4→5 (sort keys filled) and 5→6 (page image revision), singly and chained.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MigrationChainTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun <T> io(block: () -> T): T {
        val executor = Executors.newSingleThreadExecutor()
        try { return executor.submit(Callable(block)).get() } finally { executor.shutdown() }
    }

    private fun schema(version: Int): JSONObject =
        JSONObject(File("schemas/com.example.scanpro.data.ScanRoomDatabase/$version.json").readText()).getJSONObject("database")

    /** A value for each column of the schema, by its affinity; [given] overrides named columns. */
    private fun insert(db: SQLiteDatabase, entity: JSONObject, given: Map<String, Any>) {
        val fields = entity.getJSONArray("fields")
        val names = ArrayList<String>()
        val values = ArrayList<Any>()
        for (i in 0 until fields.length()) {
            val field = fields.getJSONObject(i)
            val name = field.getString("columnName")
            names += "`$name`"
            values += given[name] ?: if (field.getString("affinity") == "TEXT") "" else 0
        }
        db.execSQL(
            "INSERT INTO `${entity.getString("tableName")}` (${names.joinToString()}) VALUES (${names.joinToString { "?" }})",
            values.toTypedArray()
        )
    }

    /** Builds [name] as the app of schema [version] left it, with one document of two pages. */
    private fun buildLibrary(name: String, version: Int) {
        val db = schema(version)
        context.getDatabasePath(name).parentFile?.mkdirs()
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { sql ->
            val entities = db.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                sql.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (k in 0 until indices.length()) sql.execSQL(indices.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val setup = db.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                when (entity.getString("tableName")) {
                    "documents" -> insert(sql, entity, mapOf("id" to "doc1", "title" to "Émile invoice", "created_at" to 10, "updated_at" to 20, "tags_json" to "[\"tax\"]", "pdf_quality" to "BALANCED", "pdf_page_size" to "AUTO", "scan_mode" to "DOCUMENT", "ocr_script" to "LATIN"))
                    "pages" -> listOf("p1" to "Dogs and cats", "p2" to "Договор").forEachIndexed { index, (id, text) ->
                        insert(sql, entity, mapOf("id" to id, "document_id" to "doc1", "position" to index, "ocr_text" to text, "filter" to "ORIGINAL", "crop_json" to "[]", "adjustments_json" to "{}", "annotations_json" to "[]"))
                    }
                    "page_fts" -> listOf("p1" to "Dogs and cats", "p2" to "Договор").forEach { (id, text) ->
                        insert(sql, entity, mapOf("document_id" to "doc1", "page_id" to id, "content" to text))
                    }
                }
            }
            sql.version = version
        }
    }

    private fun check(version: Int) {
        val name = "chain_v$version.db"
        buildLibrary(name, version)
        val library = DocumentDatabase(context, name)
        val found = io { library.search("dogs") } // opens the library: Room runs every step and validates against 6.json
        val loaded = io { library.loadDocument("doc1") }
        val searchWord = io { library.search("договор") }
        library.close()

        assertEquals("v$version: the page text is still found", listOf("doc1"), found.map { it.id })
        assertEquals("v$version: a non-Latin word is found (unicode61 index)", listOf("doc1"), searchWord.map { it.id })
        assertNotNull("v$version: the document loads", loaded)
        assertEquals("Émile invoice", loaded!!.title)
        assertEquals(2, loaded.pages.size)
        assertEquals(listOf("tax"), loaded.tags)
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
            assertEquals(6, sql.version)
            sql.rawQuery("SELECT image_revision FROM pages WHERE id = 'p1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("v$version: old pages start at revision 0", 0, c.getInt(0))
            }
            sql.rawQuery("SELECT title_sort FROM documents WHERE id = 'doc1'", null).use { c ->
                assertTrue(c.moveToFirst())
                // Only a library older than version 5 had no keys; the fixture row for version 5 is written without one.
                if (version < 5) assertTrue("v$version: the sort key is filled", c.getString(0).isNotEmpty())
            }
        }
    }

    @Test fun version5Upgrades() = check(5)
    @Test fun version1Upgrades() = check(1)
    @Test fun version2Upgrades() = check(2)
    @Test fun version3Upgrades() = check(3)
    @Test fun version4Upgrades() = check(4)
}
