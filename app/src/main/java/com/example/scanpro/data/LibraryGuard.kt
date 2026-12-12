package com.example.scanpro.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import android.database.DatabaseErrorHandler

/**
 * R289: what happens to the library database before Room opens it.
 *
 * Without this, Android's default error handler deletes a corrupt database file and Room starts an empty library, so
 * the records vanish silently. Here a healthy library is copied once a day (the last [KEEP] copies stay, next to the
 * database, never off the device), and a corrupt one is moved aside as `<name>.corrupt-<time>` (never deleted) while the
 * newest healthy copy is put back. With no usable copy the library starts empty and the moved-aside file stays for a
 * manual recovery; the documents' own files are untouched, so "Recover documents" can bring them back. Either way the
 * user is told once ([takeNotice]).
 */
internal object LibraryGuard {
    const val KEEP = 3
    private const val INTERVAL_MS = 24L * 60 * 60 * 1000

    enum class Outcome { NONE, RESTORED_FROM_COPY, STARTED_EMPTY }

    fun backupFolder(context: Context, name: String) = File(context.getDatabasePath(name).parentFile, "$name-copies")
    private fun noticeFile(context: Context, name: String) = File(context.getDatabasePath(name).parentFile, "$name.notice")
    /** Android's default handler deletes a database it finds corrupt: the one thing this guard must never let happen. */
    private val KEEP_FILE = DatabaseErrorHandler { }
    private val SUFFIXES = arrayOf("", "-wal", "-shm")

    fun prepare(context: Context, name: String, now: Long = System.currentTimeMillis()): Outcome {
        val db = context.getDatabasePath(name)
        // A corruption error during the last session (R307, [SafeOpenHelperFactory]) asks for the thorough check: a
        // damaged index can pass the quick one. The marker is read once and removed whatever the check finds.
        val seen = corruptionSeenMarker(context, name)
        val thorough = seen.isFile
        if (thorough) runCatching { seen.delete() }
        if (!db.isFile) return Outcome.NONE
        if (isHealthy(db, thorough)) {
            runCatching { copyIfDue(context, name, db, now) }
            return Outcome.NONE
        }
        for (suffix in SUFFIXES) {
            val part = File(db.path + suffix)
            if (part.exists()) part.renameTo(File("${db.path}.corrupt-$now$suffix"))
        }
        val restored = newestCopies(context, name).any { copy ->
            isHealthy(copy) && runCatching { copy.copyTo(db, overwrite = true) }.isSuccess && isHealthy(db)
        }
        if (!restored) db.delete()
        val outcome = if (restored) Outcome.RESTORED_FROM_COPY else Outcome.STARTED_EMPTY
        runCatching { noticeFile(context, name).writeText(outcome.name) }
        return outcome
    }

    /**
     * Notes that SQLite reported the library corrupt during a session (R307). The file is not touched now; the next
     * [prepare] runs the thorough check and recovers if needed.
     */
    fun markCorruptionSeen(context: Context, name: String, now: Long) {
        corruptionSeenMarker(context, name).writeText(now.toString())
    }

    /** The outcome of the last recovery, once; [Outcome.NONE] when there is nothing to tell. */
    fun takeNotice(context: Context, name: String): Outcome {
        val file = noticeFile(context, name)
        if (!file.isFile) return Outcome.NONE
        val outcome = runCatching { Outcome.valueOf(file.readText().trim()) }.getOrDefault(Outcome.NONE)
        file.delete()
        return outcome
    }

    /**
     * `quick_check` on the whole file. A complaint about the full-text index (`page_fts`, FTS4) is not corruption of the
     * library: that index only copies the pages' text and Room rebuilds what it needs, so it must not send a healthy
     * library aside. The check opens read-write because this SQLite validates the FTS index by writing to it.
     */
    internal fun isHealthy(file: File, thorough: Boolean = false): Boolean = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { db ->
            // integrity_check also compares every index with its table; quick_check does not. Only after a corruption
            // error was seen, since it reads more of the file.
            db.rawQuery(if (thorough) "PRAGMA integrity_check(5)" else "PRAGMA quick_check(5)", null).use { c ->
                var any = false
                var bad = false
                while (c.moveToNext()) {
                    any = true
                    val line = c.getString(0).orEmpty()
                    if (line != "ok" && !line.contains("FTS", ignoreCase = true) && !line.contains("inverted index", ignoreCase = true)) bad = true
                }
                any && !bad
            }
        }
    } catch (e: Exception) {
        false
    }

    private fun newestCopies(context: Context, name: String): List<File> =
        backupFolder(context, name).listFiles().orEmpty().filter { it.isFile && it.name.startsWith("$name.bak-") && !it.name.endsWith(".part") }
            .sortedByDescending { it.name }

    private fun copyIfDue(context: Context, name: String, db: File, now: Long) {
        val folder = backupFolder(context, name).apply { mkdirs() }
        val newest = newestCopies(context, name).firstOrNull()?.name?.substringAfter(".bak-")?.toLongOrNull()
        if (newest != null && now - newest < INTERVAL_MS) return
        // Fold the write-ahead log into the main file first, so the copy holds the latest records.
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { it.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() } }
        val part = File(folder, "$name.bak-${"%015d".format(now)}.part")
        db.copyTo(part, overwrite = true)
        if (!part.renameTo(File(folder, "$name.bak-${"%015d".format(now)}"))) { part.delete(); return }
        newestCopies(context, name).drop(KEEP).forEach { it.delete() }
    }
}
