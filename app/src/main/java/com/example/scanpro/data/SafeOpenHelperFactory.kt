package com.example.scanpro.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File

/**
 * Opens the library through the usual framework helper, but never lets a corruption error delete it (R307).
 *
 * Room leaves [SupportSQLiteOpenHelper.Callback.onCorruption] at its default, which deletes the database file, and the
 * framework helper calls it on any corruption error, also in the middle of a session, after [LibraryGuard] has passed
 * the file at start-up: one bad page then silently wiped every document's record. Here that one callback only closes
 * the connection and leaves a marker beside the file; every other callback (configure, create, upgrade, downgrade,
 * open) is handed to Room's own unchanged, so migrations run as before. The file is kept, so the next start's
 * [LibraryGuard.prepare] checks it, moves a corrupt one aside and puts the newest good copy back, with its message.
 */
internal class SafeOpenHelperFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val safe = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
            .name(configuration.name)
            .callback(KeepingCallback(configuration.context, configuration.name, configuration.callback))
            .noBackupDirectory(configuration.useNoBackupDirectory)
            .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
            .build()
        return delegate.create(safe)
    }

    /** [room]'s callback in every respect but one: a corrupt database is closed and kept, never deleted. */
    internal class KeepingCallback(
        private val context: Context,
        private val name: String?,
        private val room: SupportSQLiteOpenHelper.Callback,
    ) : SupportSQLiteOpenHelper.Callback(room.version) {
        override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
        override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
        override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
        override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)

        override fun onCorruption(db: SupportSQLiteDatabase) {
            // Deliberately not calling super or Room's callback: both delete the file.
            name?.let { runCatching { LibraryGuard.markCorruptionSeen(context, it, System.currentTimeMillis()) } }
            if (db.isOpen) runCatching { db.close() }
        }
    }
}

/** The marker a mid-session corruption leaves beside [name]'s file (see [SafeOpenHelperFactory]). */
internal fun corruptionSeenMarker(context: Context, name: String): File =
    File(context.getDatabasePath(name).parentFile, "$name.corruption-seen")
