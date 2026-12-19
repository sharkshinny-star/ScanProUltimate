package com.example.scanpro.data

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Review 2026-12-19 #10: records moved by a device-to-device transfer point at this install's folder again. */
@RunWith(RobolectricTestRunner::class)
class RebaseStoredPathsTest {
    @Test fun pathsFromAnotherDataFolderAreMovedAndOwnOnesKept() {
        val here = "/data/user/0/com.example.scanpro/files"
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE documents (id TEXT, pdf_path TEXT)")
            db.execSQL("CREATE TABLE pages (id TEXT, source_path TEXT, image_path TEXT)")
            db.execSQL("INSERT INTO documents VALUES ('a', '/data/user/10/com.example.scanpro/files/documents/a/My doc.pdf')")
            db.execSQL("INSERT INTO documents VALUES ('b', '$here/documents/b/document.pdf')")
            db.execSQL("INSERT INTO documents VALUES ('c', '/somewhere/else.pdf')")
            db.execSQL("INSERT INTO pages VALUES ('p', '/mnt/expand/u1/user/0/com.example.scanpro/files/documents/a/source/s.jpg', '/data/user/10/com.example.scanpro/files/documents/a/rendered/p.jpg')")
            rebaseStoredPaths(here) { sql, args -> db.execSQL(sql, args) }
            fun one(sql: String) = db.rawQuery(sql, null).use { c -> c.moveToFirst(); (0 until c.columnCount).map(c::getString) }
            assertEquals(listOf("$here/documents/a/My doc.pdf"), one("SELECT pdf_path FROM documents WHERE id = 'a'"))
            assertEquals(listOf("$here/documents/b/document.pdf"), one("SELECT pdf_path FROM documents WHERE id = 'b'"))
            assertEquals(listOf("/somewhere/else.pdf"), one("SELECT pdf_path FROM documents WHERE id = 'c'"))
            assertEquals(
                listOf("$here/documents/a/source/s.jpg", "$here/documents/a/rendered/p.jpg"),
                one("SELECT source_path, image_path FROM pages")
            )
        }
    }
}
