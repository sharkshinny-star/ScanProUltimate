package com.example.scanpro.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The recycle bin: moving documents in and out, deleting for good and the retention clean-up (R9). */
internal class DocumentTrash(private val store: DocumentStore) {
    private val db get() = store.db
    private val settings get() = store.settings
    private suspend fun mutateDocument(id: String, block: suspend (ScanDocument) -> ScanDocument) = store.mutateDocument(id, block)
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

    suspend fun moveToTrash(id: String) = mutateDocument(id) { doc ->
        doc.copy(isTrashed = true, trashedAt = now(), updatedAt = now())
    }

    /** Serialises restoring with purging (purge also runs from the library refresh and a worker). */
    private val trashLock = Any()

    suspend fun restore(id: String) = withContext(Dispatchers.IO) {
        // Under the trash lock, so a purge that is running can't delete the document just after it was restored.
        synchronized(trashLock) {
            val doc = store.requireDocument(id)
            db.saveDocumentMetadata(doc.copy(isTrashed = false, trashedAt = 0L, updatedAt = now()))
        }
    }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        val doc = db.loadDocument(id) ?: return@withContext
        deleteDocumentFilesAndRecord(doc)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        db.loadTrash().forEach { deleteDocumentFilesAndRecord(it) }
    }

    /** Deletes recycle-bin documents older than the user's retention setting. */
    suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        // A phone clock set months ahead (by hand, or a bad network time) would empty the bin for good (R95).
        if (TrashClock.jumpedAhead(store.context)) return@withContext 0
        val maxAgeDays = settings.trashRetentionDays.first()
        val cutoff = now() - maxAgeDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        // The trash is read inside the lock, so a document restored a moment ago is no longer in it.
        synchronized(trashLock) {
            val expired = db.loadTrash().filter { it.trashedAt in 1 until cutoff }
            expired.forEach { deleteDocumentFilesAndRecord(it) }
            expired.size
        }
    }
}

/**
 * Tells a phone clock that jumped forward from one that moved on (R95). Within one power-on the wall clock and the
 * time since start-up move together; when the wall clock has gained more than a day on it, the clock was changed, and
 * recycle-bin documents are not deleted on its say-so. The check is set again each time, so a clock that was put
 * right, or a jump the user meant, counts as normal from the next purge on. Across a restart nothing can be compared,
 * so a purge then goes ahead as before.
 */
internal object TrashClock {
    private const val PREFS = "trash_clock"
    private const val WALL = "wall"
    private const val SINCE_START = "since_start"
    private const val BOOT = "boot"
    private const val ALLOWED_GAIN_MS = 24L * 60L * 60L * 1000L

    fun jumpedAhead(
        context: android.content.Context,
        wall: Long = System.currentTimeMillis(),
        sinceStart: Long = android.os.SystemClock.elapsedRealtime(),
        boot: Int = bootCount(context)
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val lastWall = prefs.getLong(WALL, -1L)
        val lastSince = prefs.getLong(SINCE_START, -1L)
        val lastBoot = prefs.getInt(BOOT, Int.MIN_VALUE)
        prefs.edit().putLong(WALL, wall).putLong(SINCE_START, sinceStart).putInt(BOOT, boot).apply()
        if (lastWall < 0 || lastSince < 0 || boot != lastBoot || boot < 0 || sinceStart < lastSince) return false
        return (wall - lastWall) - (sinceStart - lastSince) > ALLOWED_GAIN_MS
    }

    private fun bootCount(context: android.content.Context): Int =
        runCatching { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
}
