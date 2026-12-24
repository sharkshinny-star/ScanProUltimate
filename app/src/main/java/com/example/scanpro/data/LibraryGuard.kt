package com.example.scanpro.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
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
        // Only a definite corruption sends the library aside. A check that could not run (disk full, a lock) leaves it
        // for Room to open: rolling a healthy library back to a day-old copy would lose that day's scans.
        val health = checkHealth(db, thorough)
        if (health != false) {
            runCatching { copyIfDue(context, name, db, now, healthy = health == true) }
            return Outcome.NONE
        }
        // Set the damaged files aside before anything is restored. If one of them cannot be moved, the ones already
        // moved go back and nothing is restored or deleted: the damaged library stays where it is, for the next start.
        val moved = mutableListOf<Pair<File, File>>()
        for (suffix in SUFFIXES) {
            val part = File(db.path + suffix)
            if (!part.exists()) continue
            val aside = File("${db.path}.corrupt-$now$suffix")
            if (!moveAside(part, aside)) {
                moved.asReversed().forEach { (from, to) -> moveAside(to, from) }
                return Outcome.NONE
            }
            moved += part to aside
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
    internal fun isHealthy(file: File, thorough: Boolean = false): Boolean = checkHealth(file, thorough) == true

    /**
     * True when the check passes, false when SQLite reports the file corrupt or the check finds damage, null when the
     * check could not run for another reason (disk full, a lock, a passing open failure): that is not evidence of
     * corruption.
     */
    internal fun checkHealth(file: File, thorough: Boolean = false): Boolean? = try {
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
    } catch (e: SQLiteDatabaseCorruptException) {
        false
    } catch (e: Exception) {
        null
    }

    /** Renames [from] to [to], or copies and then removes it where a rename is refused; true when [to] holds the file. */
    private fun moveAside(from: File, to: File): Boolean {
        if (from.renameTo(to)) return true
        val copied = runCatching { from.copyTo(to, overwrite = true) }.isSuccess
        if (!copied) {
            runCatching { to.delete() }
            return false
        }
        runCatching { from.delete() }
        return true
    }

    private fun newestCopies(context: Context, name: String): List<File> =
        backupFolder(context, name).listFiles().orEmpty().filter { it.isFile && it.name.startsWith("$name.bak-") && !it.name.endsWith(".part") }
            .sortedByDescending { it.name }

    /**
     * Called after a document record is deleted for good: the copies still hold its title, tags and page text. The
     * next start then makes a fresh, compacted copy at once and drops the older ones (when the library checks healthy),
     * so "Delete permanently" is not undone by the copies. The moved-aside `.corrupt-*` files are not touched: one may
     * be the only record of a library that could not be restored.
     */
    fun markCopiesStale(context: Context, name: String) {
        File(backupFolder(context, name).apply { mkdirs() }, "$name.copies-stale").writeText("1")
    }

    private fun copiesStaleMarker(context: Context, name: String) = File(backupFolder(context, name), "$name.copies-stale")

    /**
     * Copies made while the clock was set ahead would stop the daily copies until that date and be preferred to every
     * later one. They are renamed, in their order, to just over a day old, so a new copy is due and sorts first. Oldest
     * first, stopping at a refused rename, so a newer copy never ends up behind an older one. A clock in the first days
     * of 1970 is itself wrong: nothing is renamed then.
     */
    private fun restampFutureCopies(context: Context, name: String, now: Long) {
        if (now < 2 * INTERVAL_MS) return
        val future = newestCopies(context, name).filter { (it.name.substringAfter(".bak-").toLongOrNull() ?: 0L) > now }
        if (future.isEmpty()) return
        val free = generateSequence(now - INTERVAL_MS - 1) { it - 1 }
            .map { File(backupFolder(context, name), "$name.bak-${"%015d".format(it)}") }
            .filter { !it.exists() }.take(future.size).toList()
        for (i in future.indices.reversed()) if (!future[i].renameTo(free[i])) return
    }

    private fun copyIfDue(context: Context, name: String, db: File, now: Long, healthy: Boolean = true) {
        val folder = backupFolder(context, name).apply { mkdirs() }
        val stale = copiesStaleMarker(context, name)
        val replaceAll = stale.isFile
        restampFutureCopies(context, name, now)
        val newest = newestCopies(context, name).firstOrNull()?.name?.substringAfter(".bak-")?.toLongOrNull()
        if (!replaceAll && newest != null && now - newest < INTERVAL_MS) return
        // Fold the write-ahead log into the main file first, so the copy holds the latest records.
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { it.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() } }
        // A copy that failed part-way (a full disk) left a .part file that no later step would remove; clear them first.
        folder.listFiles().orEmpty().filter { it.isFile && it.name.startsWith("$name.bak-") && it.name.endsWith(".part") }
            .forEach { it.delete() }
        val part = File(folder, "$name.bak-${"%015d".format(now)}.part")
        try {
            db.copyTo(part, overwrite = true)
        } catch (e: Exception) {
            part.delete()
            throw e
        }
        // VACUUM rewrites the copy without its free pages, where the text of deleted rows can remain.
        val compacted = replaceAll && runCatching {
            SQLiteDatabase.openDatabase(part.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { it.execSQL("VACUUM") }
        }.isSuccess
        SUFFIXES.drop(1).plus("-journal").forEach { File(part.path + it).delete() }
        if (!part.renameTo(File(folder, "$name.bak-${"%015d".format(now)}"))) { part.delete(); return }
        // Older copies go only when the new one is healthy and compacted; otherwise they stay and the next start tries again.
        if (compacted && healthy) {
            newestCopies(context, name).drop(1).forEach { it.delete() }
            stale.delete()
        } else {
            newestCopies(context, name).drop(KEEP).forEach { it.delete() }
        }
    }
}
