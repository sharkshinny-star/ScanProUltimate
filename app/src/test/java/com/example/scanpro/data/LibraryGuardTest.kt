package com.example.scanpro.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** R289: a corrupt library database is moved aside, never deleted, and the newest good copy is put back. */
@RunWith(RobolectricTestRunner::class)
class LibraryGuardTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "guard-test.db"
    private val day = 24L * 60 * 60 * 1000
    private val file get() = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }

    private fun writeHealthy(marker: String) {
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE t (v TEXT)"); db.execSQL("INSERT INTO t VALUES (?)", arrayOf(marker))
        }
    }

    private fun readMarker(f: File = file): String? =
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT v FROM t", null).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }

    private fun corrupt() { file.writeBytes(ByteArray(8192) { 0x41 }) }
    private fun backups() = LibraryGuard.backupFolder(context, name).listFiles().orEmpty().filter { it.isFile }

    @Test fun aHalfWrittenCopyFromAnEarlierStartIsCleared() {
        writeHealthy("one")
        val folder = LibraryGuard.backupFolder(context, name).apply { mkdirs() }
        File(folder, "$name.bak-000000000000001.part").writeBytes(ByteArray(1024))
        LibraryGuard.prepare(context, name, now = 10 * day)
        assertFalse("no .part file is left behind", backups().any { it.name.endsWith(".part") })
        assertEquals(1, backups().size)
    }

    @Test fun aCheckThatCannotRunIsNotCorruption() {
        val notADatabaseFile = File(context.cacheDir, "guard-dir").apply { mkdirs() }
        assertEquals("an open that fails for another reason is unknown, not corrupt", null, LibraryGuard.checkHealth(notADatabaseFile))
        corrupt()
        assertEquals(false, LibraryGuard.checkHealth(file))
        writeHealthy("ok")
        assertEquals(true, LibraryGuard.checkHealth(file))
    }

    @Test fun healthyLibraryIsCopiedOncePerDayAndOnlyThreeCopiesStay() {
        writeHealthy("one")
        assertEquals(LibraryGuard.Outcome.NONE, LibraryGuard.prepare(context, name, now = 10 * day))
        assertEquals(1, backups().size)
        LibraryGuard.prepare(context, name, now = 10 * day + 1_000)
        assertEquals("a second start the same day adds no copy", 1, backups().size)
        for (d in 11..14) LibraryGuard.prepare(context, name, now = d * day)
        assertEquals(LibraryGuard.KEEP, backups().size)
        assertEquals("one", readMarker(backups().maxByOrNull { it.name }!!))
    }

    @Test fun corruptLibraryIsMovedAsideAndTheNewestCopyComesBack() {
        writeHealthy("old"); LibraryGuard.prepare(context, name, now = 10 * day)
        writeHealthy("new"); LibraryGuard.prepare(context, name, now = 11 * day)
        corrupt()
        assertEquals(LibraryGuard.Outcome.RESTORED_FROM_COPY, LibraryGuard.prepare(context, name, now = 12 * day))
        assertEquals("new", readMarker())
        val aside = file.parentFile!!.listFiles().orEmpty().filter { it.name.startsWith("$name.corrupt-") }
        assertEquals("the corrupt file is kept, not deleted", 1, aside.size)
        assertEquals(LibraryGuard.Outcome.RESTORED_FROM_COPY, LibraryGuard.takeNotice(context, name))
        assertEquals("the notice is shown once", LibraryGuard.Outcome.NONE, LibraryGuard.takeNotice(context, name))
    }

    @Test fun aCorruptCopyIsSkippedForTheNextOne() {
        writeHealthy("good"); LibraryGuard.prepare(context, name, now = 10 * day)
        writeHealthy("later"); LibraryGuard.prepare(context, name, now = 11 * day)
        backups().maxByOrNull { it.name }!!.writeBytes(ByteArray(4096) { 0x41 })
        corrupt()
        assertEquals(LibraryGuard.Outcome.RESTORED_FROM_COPY, LibraryGuard.prepare(context, name, now = 12 * day))
        assertEquals("good", readMarker())
    }

    @Test fun withNoCopyTheLibraryStartsEmptyButTheBrokenFileIsKept() {
        corrupt()
        assertEquals(LibraryGuard.Outcome.STARTED_EMPTY, LibraryGuard.prepare(context, name, now = 10 * day))
        assertFalse("nothing is left at the library path for Room to recreate", file.exists())
        assertTrue(file.parentFile!!.listFiles().orEmpty().any { it.name.startsWith("$name.corrupt-") })
        assertEquals(LibraryGuard.Outcome.STARTED_EMPTY, LibraryGuard.takeNotice(context, name))
    }

    @Test fun noLibraryYetIsLeftAlone() {
        file.delete()
        assertEquals(LibraryGuard.Outcome.NONE, LibraryGuard.prepare(context, name, now = 10 * day))
        assertTrue(backups().isEmpty())
    }

    @Test fun afterAPermanentDeleteTheNextStartReplacesEveryCopy() {
        // Review 2026-12-19 #8: the copies held the deleted record's text for days.
        writeHealthy("with secret")
        LibraryGuard.prepare(context, name, now = 10 * day)
        LibraryGuard.prepare(context, name, now = 11 * day)
        assertEquals(2, backups().size)
        writeHealthy("after delete")
        LibraryGuard.markCopiesStale(context, name)
        LibraryGuard.prepare(context, name, now = 11 * day + 1_000)
        val left = backups()
        assertEquals("one fresh copy, no marker and no side files: ${left.map { it.name }}", 1, left.size)
        assertEquals("after delete", readMarker(left.single()))
    }

    @Test fun aStartWithTheClockSetAheadDoesNotStopTheDailyCopies() {
        writeHealthy("ahead 1"); LibraryGuard.prepare(context, name, now = 375 * day)
        writeHealthy("ahead 2"); LibraryGuard.prepare(context, name, now = 376 * day)
        writeHealthy("today"); LibraryGuard.prepare(context, name, now = 10 * day)
        assertEquals(
            "the new copy sorts first and the earlier ones keep their order",
            listOf("today", "ahead 2", "ahead 1"), backups().sortedByDescending { it.name }.map { readMarker(it) },
        )
        assertTrue(backups().any { it.name == "$name.bak-${"%015d".format(10 * day)}" })
        corrupt()
        assertEquals(LibraryGuard.Outcome.RESTORED_FROM_COPY, LibraryGuard.prepare(context, name, now = 10 * day + 1_000))
        assertEquals("today", readMarker())
    }

    @Test fun aPermanentDeleteAlsoReplacesACopyStampedInTheFuture() {
        writeHealthy("with secret"); LibraryGuard.prepare(context, name, now = 375 * day)
        writeHealthy("after delete")
        LibraryGuard.markCopiesStale(context, name)
        LibraryGuard.prepare(context, name, now = 10 * day)
        assertEquals("after delete", readMarker(backups().single()))
    }
}

/** The library opens after a corrupt file instead of losing the records silently, and says so once. */
@RunWith(RobolectricTestRunner::class)
class LibraryGuardOpenTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun aCorruptLibraryOpensAsAnEmptyOneAndTheBrokenFileIsKept() {
        val name = "guard-open.db"
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        file.writeBytes(ByteArray(8192) { 0x41 })
        val library = DocumentDatabase(context, name)
        assertEquals(emptyList<Any>(), kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.loadAll() })
        assertEquals(com.example.scanpro.R.string.msg_library_started_empty, library.takeRecoveryMessageRes())
        assertEquals(null, library.takeRecoveryMessageRes())
        assertTrue(file.parentFile!!.listFiles().orEmpty().any { it.name.startsWith("$name.corrupt-") })
        library.close()
    }
}
