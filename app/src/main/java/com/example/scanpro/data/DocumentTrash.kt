package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** The recycle bin: moving documents in and out, deleting for good and the retention clean-up (R9). */
internal class DocumentTrash(private val store: DocumentStore) {
    private val db get() = store.db
    private val settings get() = store.settings
    private suspend fun mutateDocument(id: String, block: (ScanDocument) -> ScanDocument) = store.mutateDocument(id, block)
    private fun deleteDocumentFilesAndRecord(doc: ScanDocument) = store.deleteDocumentFilesAndRecord(doc)

    /** How many recycle-bin documents are deleted for good within the next [withinMs], under the retention setting. */
    suspend fun trashExpiringWithin(withinMs: Long): Int = withContext(Dispatchers.IO) {
        val retentionMs = settings.trashRetentionDays.first().coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        val now = now()
        db.loadTrashSummaries().count { it.trashedAt > 0 && it.trashedAt + retentionMs - now in 1..withinMs }
    }

    suspend fun loadTrashSummaries(): List<DocumentSummary> = withContext(Dispatchers.IO) {
        purgeExpiredTrash()
        db.loadTrashSummaries()
    }

    /** Deleting and restoring are not edits: updatedAt stays, so Undo puts the document back in its place in a list sorted by it. */
    suspend fun moveToTrash(id: String) = mutateDocument(id) { doc ->
        doc.copy(isTrashed = true, trashedAt = now())
    }.also {
        // Undo history is not kept for a document in the Recycle bin (owner's answer 2026-12-11): text from earlier states leaves storage.
        store.history.clear(id)
    }

    /** Serialises restoring with purging (purge also runs from the library refresh and a worker). */
    private val trashLock = Any()

    suspend fun restore(id: String) = withContext(Dispatchers.IO) {
        // The metadata lock first (F628: the row is read and written whole, so a rename at the same moment must not be
        // undone), then the trash lock, so a purge that is running can't delete the document just after it was restored.
        store.metadataLock.withLock {
            synchronized(trashLock) {
                val doc = store.requireDocument(id)
                db.saveDocumentMetadata(doc.copy(isTrashed = false, trashedAt = 0L))
            }
        }
    }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        // Under the same lock as restore, so the two cannot cross (audit E4).
        synchronized(trashLock) {
            val doc = db.loadDocument(id) ?: return@withContext
            deleteDocumentFilesAndRecord(doc)
        }
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        synchronized(trashLock) { db.loadTrash().forEach { deleteDocumentFilesAndRecord(it) } }
    }

    /** Deletes recycle-bin documents older than the user's retention setting. */
    suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        // A phone clock set months ahead (by hand, or a bad network time) would empty the bin for good (R95).
        if (TrashClock.jumpedAhead(store.context)) return@withContext 0
        val maxAgeDays = settings.trashRetentionDays.first()
        val cutoff = now() - maxAgeDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        // The trash is read inside the lock, so a document restored a moment ago is no longer in it.
        // Expired ones are picked from the summaries, so only those are loaded with their pages: this runs after
        // every edit (library refresh), and loading the whole recycle bin each time made edits wait.
        synchronized(trashLock) {
            val expired = db.loadTrashSummaries().filter { it.trashedAt in 1 until cutoff }
                .mapNotNull { db.loadDocument(it.id) }
                .filter { it.isTrashed && it.trashedAt in 1 until cutoff }
            expired.forEach { deleteDocumentFilesAndRecord(it) }
            expired.size
        }
    }
}

/**
 * Tells a phone clock that jumped forward from one that moved on (R95). Within one power-on the wall clock and the
 * time since start-up move together; when the wall clock has gained more than a day on it, the clock was changed, and
 * recycle-bin documents are not deleted on its say-so. The baseline is kept while the clock stays ahead, so purges
 * wait until the clock is put right or the phone restarts (holding a purge back loses nothing). Across a restart nothing
 * can be compared, so a purge then goes ahead as before.
 */
internal object TrashClock {
    private const val PREFS = "trash_clock"
    private const val WALL = "wall"
    private const val SINCE_START = "since_start"
    private const val BOOT = "boot"
    private const val ALLOWED_GAIN_MS = 24L * 60L * 60L * 1000L

    fun jumpedAhead(
        context: Context,
        wall: Long = System.currentTimeMillis(),
        sinceStart: Long = SystemClock.elapsedRealtime(),
        boot: Int = bootCount(context)
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastWall = prefs.getLong(WALL, -1L)
        val lastSince = prefs.getLong(SINCE_START, -1L)
        val lastBoot = prefs.getInt(BOOT, Int.MIN_VALUE)
        val comparable = lastWall >= 0 && lastSince >= 0 && boot == lastBoot && boot >= 0 && sinceStart >= lastSince
        val jumped = comparable && (wall - lastWall) - (sinceStart - lastSince) > ALLOWED_GAIN_MS
        // While the clock is ahead, the baseline from before the jump is kept, so every purge in this power-on is held
        // back, not only the first one (the library refreshes twice at start, and the second purge used to go ahead).
        if (!jumped) prefs.edit().putLong(WALL, wall).putLong(SINCE_START, sinceStart).putInt(BOOT, boot).apply()
        return jumped
    }

    private fun bootCount(context: Context): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
}
