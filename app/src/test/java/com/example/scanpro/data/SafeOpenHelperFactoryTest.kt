package com.example.scanpro.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * R307: Room's default `onCorruption` deleted the library on a corruption error during a session. The library is now
 * opened through [SafeOpenHelperFactory]: such an error closes it and keeps the file for the next start's check.
 */
@RunWith(RobolectricTestRunner::class)
class SafeOpenHelperFactoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Records which callbacks Room's side received, to show the wrapper hands them all on. */
    private class Recording(version: Int) : SupportSQLiteOpenHelper.Callback(version) {
        val calls = mutableListOf<String>()
        override fun onConfigure(db: SupportSQLiteDatabase) { calls += "configure" }
        override fun onCreate(db: SupportSQLiteDatabase) { calls += "create"; db.execSQL("CREATE TABLE t (v TEXT)") }
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) { calls += "upgrade $oldVersion-$newVersion" }
        override fun onOpen(db: SupportSQLiteDatabase) { calls += "open" }
        override fun onCorruption(db: SupportSQLiteDatabase) { calls += "corruption"; super.onCorruption(db) }
    }

    private fun helper(name: String, callback: SupportSQLiteOpenHelper.Callback) =
        SafeOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())

    @Test fun aCorruptionErrorKeepsTheFileAndLeavesAMarker() {
        val name = "safe-helper.db"
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        corruptionSeenMarker(context, name).delete()
        val room = Recording(1)
        val helper = helper(name, room)
        val db = helper.writableDatabase
        db.execSQL("INSERT INTO t VALUES ('kept')")
        assertTrue(file.isFile)
        // What the framework helper's error handler does on SQLITE_CORRUPT: hand the database to the callback.
        val wrapped = SafeOpenHelperFactory.KeepingCallback(context, name, room)
        wrapped.onCorruption(db)
        assertTrue("the library file must survive a corruption error", file.isFile)
        assertFalse("Room's own onCorruption (which deletes) must not run", "corruption" in room.calls)
        assertTrue("the next start must be told to check thoroughly", corruptionSeenMarker(context, name).isFile)
        assertFalse(db.isOpen)
        // The data is still there for the next start's check and recovery.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            raw.rawQuery("SELECT v FROM t", null).use { c -> assertTrue(c.moveToFirst()); assertEquals("kept", c.getString(0)) }
        }
    }

    @Test fun everyOtherCallbackReachesRoomUnchanged() {
        val name = "safe-helper-calls.db"
        context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        val first = Recording(1)
        helper(name, first).also { it.writableDatabase; it.close() }
        assertEquals(listOf("configure", "create", "open"), first.calls)
        val second = Recording(2)
        helper(name, second).also { it.writableDatabase; it.close() }
        // The framework configures again when it reopens after an upgrade; what matters is that every call reaches Room.
        assertEquals(listOf("configure", "upgrade 1-2", "open"), second.calls.distinct())
    }

    @Test fun theDefaultCallbackWouldHaveDeletedTheLibrary() {
        // Guards the premise of R307: without the wrapper, the same error removes the file.
        val name = "plain-helper.db"
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        val room = Recording(1)
        val plain = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(room).build()
        )
        val db = plain.writableDatabase
        db.close()
        room.onCorruption(db)
        assertFalse(file.isFile)
    }

    /** True when [root] holds, a few references deep, a [SafeOpenHelperFactory.KeepingCallback]. */
    private fun holdsKeepingCallback(root: Any, depth: Int = 4, seen: MutableSet<Any> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())): Boolean {
        if (root is SafeOpenHelperFactory.KeepingCallback) return true
        if (depth == 0 || !seen.add(root) || root.javaClass.name.startsWith("java.")) return false
        return generateSequence<Class<*>>(root.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) || it.type.isPrimitive }
            .any { field -> runCatching { field.isAccessible = true; field.get(root) }.getOrNull()?.let { holdsKeepingCallback(it, depth - 1, seen) } == true }
    }

    @Test fun theLibraryIsOpenedThroughTheSafeFactory() {
        val library = DocumentDatabase(context, "safe-library.db")
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.loadAll() }
        assertTrue("Room's open helper must carry the keeping callback", holdsKeepingCallback(library.openHelperForTest()))
        library.close()
    }

    @Test fun aMarkerMakesTheNextStartCheckThoroughlyAndIsRemoved() {
        val name = "guard-marker.db"
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.execSQL("CREATE TABLE t (v TEXT)") }
        LibraryGuard.markCorruptionSeen(context, name, 1L)
        assertEquals(LibraryGuard.Outcome.NONE, LibraryGuard.prepare(context, name, 2L))
        assertFalse(corruptionSeenMarker(context, name).isFile)
        assertTrue(file.isFile)
    }
}
