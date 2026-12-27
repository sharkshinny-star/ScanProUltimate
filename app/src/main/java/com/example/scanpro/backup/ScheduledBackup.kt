package com.example.scanpro.backup

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.scanpro.work.ScheduledBackupWorker
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.util.concurrent.TimeUnit
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import com.example.scanpro.data.BackupOutcome
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Seals the backup password so the scheduled run can use it without asking (R152). The sealing key lives in the
 * Android Keystore and never leaves the device; the sealed text is useless anywhere else.
 */
interface SecretBox {
    /** Throws when the Keystore cannot seal it. */
    fun seal(plain: String): String
    /**
     * The original text, or null when it can never be opened (key lost after a restore to another phone, or reset).
     * Throws when the Keystore did not answer: the text may still open later.
     */
    fun open(sealed: String): String?
}

/** The Keystore is unreliable on some phones, so a failed call is tried once more after a short wait (as Google's Tink does). */
class KeystoreSecretBox internal constructor(private val keys: Keys) : SecretBox {
    constructor() : this(AndroidKeys("scanpro_scheduled_backup"))

    /** Where the sealing key lives; tests replace it, as the JVM has no Android Keystore. */
    internal interface Keys {
        fun existing(): SecretKey?
        fun create(): SecretKey
        fun delete()
    }

    override fun seal(plain: String): String = try {
        retryOnce { sealOnce(plain) }
    } catch (_: Exception) {
        // The key itself may be damaged. A new one loses nothing: what is sealed here replaces the stored password.
        forget()
        sealOnce(plain)
    }

    private fun sealOnce(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, keys.existing() ?: keys.create()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    override fun open(sealed: String): String? = try {
        retryOnce { openOnce(sealed) }
    } catch (_: BadPaddingException) {
        null // sealed with another key (a failed GCM tag is a BadPaddingException)
    } catch (fault: ProviderException) {
        throw fault
    } catch (fault: GeneralSecurityException) {
        throw fault
    } catch (_: Exception) {
        null // not something this app sealed
    }

    private fun openOnce(sealed: String): String? {
        val (iv, data) = sealed.split(":", limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val key = keys.existing() ?: return null
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    private fun <T> retryOnce(block: () -> T): T {
        try {
            return block()
        } catch (lost: BadPaddingException) {
            throw lost
        } catch (_: ProviderException) {
        } catch (_: GeneralSecurityException) {
        }
        Thread.sleep(RETRY_WAIT_MS)
        return block()
    }

    fun forget() { runCatching { keys.delete() } }

    private class AndroidKeys(private val alias: String) : Keys {
        private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        override fun existing(): SecretKey? = store().getKey(alias, null) as? SecretKey
        override fun create(): SecretKey {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generator.generateKey()
        }
        override fun delete() { store().deleteEntry(alias) }
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val RETRY_WAIT_MS = 100L
    }
}

/** [PAUSED] (F633): the system stopped a run part-way and it will go on where it stopped. */
enum class ScheduledBackupStatus { NEVER, OK, FOLDER_LOST, PASSWORD_LOST, FAILED, PARTIAL, PAUSED }

data class ScheduledBackupState(
    val enabled: Boolean = false,
    val folder: Uri? = null,
    val everyDays: Int = DEFAULT_DAYS,
    val lastRunAt: Long = 0L,
    val status: ScheduledBackupStatus = ScheduledBackupStatus.NEVER,
    /** The last complete run that held documents; a run can hold only files the tools made. */
    val lastDocumentsRunAt: Long = lastRunAt,
    /** Documents the last finished run backed up without their original photos, which made them too large (F911). */
    val withoutOriginals: Int = 0
) {
    companion object {
        const val DEFAULT_DAYS = 7
        val CHOICES = listOf(1, 7, 30)
    }
}

/** Settings of the scheduled backup. Plain preferences: the password is only ever stored sealed by [SecretBox]. */
class ScheduledBackupStore(context: Context, private val box: SecretBox = KeystoreSecretBox()) {
    private val prefs = context.applicationContext.getSharedPreferences("scheduled_backup", Context.MODE_PRIVATE)

    fun state(now: Long = System.currentTimeMillis()): ScheduledBackupState = ScheduledBackupState(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        folder = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse),
        everyDays = prefs.getInt(KEY_DAYS, ScheduledBackupState.DEFAULT_DAYS),
        lastRunAt = prefs.getLong(KEY_LAST_AT, 0L),
        status = runCatching { ScheduledBackupStatus.valueOf(prefs.getString(KEY_STATUS, null) ?: "NEVER") }
            .getOrDefault(ScheduledBackupStatus.NEVER)
            // F634: "paused, will carry on" is only true while the run can still be taken up; after that it did not finish.
            .let { if (it == ScheduledBackupStatus.PAUSED && !runCanGoOn(now)) ScheduledBackupStatus.FAILED else it },
        lastDocumentsRunAt = lastDocumentsRunAt(),
        withoutOriginals = prefs.getInt(KEY_NO_ORIGINALS, 0)
    )

    // Runs from before this was stored always held documents.
    private fun lastDocumentsRunAt(): Long = prefs.getLong(KEY_LAST_DOCUMENTS_AT, prefs.getLong(KEY_LAST_AT, 0L))

    private fun runCanGoOn(now: Long): Boolean {
        val began = prefs.getLong(KEY_RUN_AT, 0L)
        return prefs.getString(KEY_RUN_FOLDER, null) != null && began > 0L && now >= began && now - began <= RESUME_WINDOW_MS
    }

    /** False, with nothing changed, when the phone's Keystore cannot seal the password: it is never stored unsealed. */
    fun enable(folder: Uri, password: String, everyDays: Int = state().everyDays): Boolean {
        val sealed = try { box.seal(password) } catch (_: Exception) { return false }
        clearRun() // a run in progress belongs to the old folder or password
        prefs.edit()
            .putBoolean(KEY_ENABLED, true).putString(KEY_FOLDER, folder.toString()).putString(KEY_PASSWORD, sealed)
            .putInt(KEY_DAYS, everyDays).putString(KEY_STATUS, ScheduledBackupStatus.NEVER.name).apply()
        return true
    }

    fun disable() {
        clearRun()
        prefs.edit().putBoolean(KEY_ENABLED, false).remove(KEY_PASSWORD).apply()
        (box as? KeystoreSecretBox)?.forget()
    }

    fun setEveryDays(days: Int) { prefs.edit().putInt(KEY_DAYS, days).apply() }

    /** Null when it is lost for good; throws when the Keystore did not answer (see [SecretBox.open]). */
    fun password(): String? = prefs.getString(KEY_PASSWORD, null)?.let(box::open)

    /** [withDocuments] is false for a complete run that held only files the tools made. */
    fun record(status: ScheduledBackupStatus, now: Long = System.currentTimeMillis(), withDocuments: Boolean = true, withoutOriginals: Int = 0) {
        prefs.edit().putString(KEY_STATUS, status.name).putInt(KEY_NO_ORIGINALS, withoutOriginals).apply {
            if (status == ScheduledBackupStatus.OK) {
                putLong(KEY_LAST_DOCUMENTS_AT, if (withDocuments) now else lastDocumentsRunAt())
                putLong(KEY_LAST_AT, now)
            }
        }.apply()
    }

    /**
     * F632: the run in progress, if one began less than [RESUME_WINDOW_MS] ago; an older one is forgotten, so a backup
     * never mixes documents as they were days apart. [startedAt] is when the run (not this attempt) began.
     */
    fun run(now: Long = System.currentTimeMillis()): RunProgress {
        val began = prefs.getLong(KEY_RUN_AT, 0L)
        if (began > 0L && (now - began > RESUME_WINDOW_MS || now < began)) clearRun()
        return RunProgress(now)
    }

    fun clearRun() { prefs.edit().remove(KEY_RUN_FOLDER).remove(KEY_RUN_DONE).remove(KEY_RUN_AT).remove(KEY_RUN_WRITING).remove(KEY_RUN_NO_ORIGINALS).apply() }

    inner class RunProgress(private val now: Long) : com.example.scanpro.data.BackupResume {
        override val folder: Uri? get() = prefs.getString(KEY_RUN_FOLDER, null)?.let(Uri::parse)
        override val done: Set<String> get() = prefs.getStringSet(KEY_RUN_DONE, null).orEmpty().toSet()
        /** When this run began: now for a new run, the saved time for one that goes on. */
        val startedAt: Long get() = prefs.getLong(KEY_RUN_AT, 0L).takeIf { it > 0L } ?: now
        override val writing: Uri? get() = prefs.getString(KEY_RUN_WRITING, null)?.let(Uri::parse)
        /** Of the whole run, also what was written before it was stopped and went on. */
        val withoutOriginals: Int get() = prefs.getInt(KEY_RUN_NO_ORIGINALS, 0)
        override fun leftOutOriginals() { prefs.edit().putInt(KEY_RUN_NO_ORIGINALS, withoutOriginals + 1).apply() }
        override fun started(folder: Uri) {
            prefs.edit().putString(KEY_RUN_FOLDER, folder.toString()).remove(KEY_RUN_DONE).remove(KEY_RUN_WRITING).remove(KEY_RUN_NO_ORIGINALS).putLong(KEY_RUN_AT, now).apply()
        }
        // commit, not apply: this must be on disk before the first byte of the file is, or a kill could leave the file unknown.
        override fun writing(file: Uri?) {
            prefs.edit().apply { if (file == null) remove(KEY_RUN_WRITING) else putString(KEY_RUN_WRITING, file.toString()) }.commit()
        }
        override fun finished(id: String) {
            // A new set each time: the one SharedPreferences hands out must not be changed.
            prefs.edit().putStringSet(KEY_RUN_DONE, done + id).remove(KEY_RUN_WRITING).apply()
        }
    }

    private companion object {
        const val KEY_RUN_FOLDER = "run_folder"; const val KEY_RUN_DONE = "run_done"; const val KEY_RUN_AT = "run_at"
        const val KEY_RUN_WRITING = "run_writing"
        const val KEY_RUN_NO_ORIGINALS = "run_no_originals"
        const val KEY_NO_ORIGINALS = "no_originals"
        const val RESUME_WINDOW_MS = 24L * 60 * 60 * 1000
        const val KEY_ENABLED = "enabled"; const val KEY_FOLDER = "folder"; const val KEY_PASSWORD = "sealed_password"
        const val KEY_DAYS = "every_days"; const val KEY_LAST_AT = "last_at"; const val KEY_STATUS = "status"
        const val KEY_LAST_DOCUMENTS_AT = "last_documents_at"
    }
}

/** Naming and tidy-up of the dated folders the scheduled backup creates. Only folders matching this name are ever pruned. */
object ScheduledBackupFolders {
    const val KEEP = 3
    // Folders made before the rename of the app are called "ScanPro backup ..." (or, from a test build, "Document Scanner-PDF Converter backup ..."); they are still this app's own and are
    // still pruned. New ones are "ScanAnyTime backup ...".
    private val pattern = Regex("""^(?:ScanAnyTime|ScanAnytime|Document Scanner-PDF Converter|ScanPro) backup \d{4}-\d{2}-\d{2}( \(\d+\))?$""")

    fun nameFor(now: Long): String =
        "ScanAnyTime backup " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(now))

    /** Whether [name] is a folder the scheduled backup makes; the restore looks inside those when their parent is picked. */
    internal fun isOurs(name: String): Boolean = pattern.matches(name)

    /** The part of a name that orders it in time (the date and any " (n)"), so the two prefixes sort together. */
    internal fun ageKey(name: String): String = name.substringAfter(" backup ")

    /**
     * BUG-data-1: a complete run prunes freely. If a document was skipped (unreadable pages) or nothing was written, the
     * folder of the last complete run may hold the last good copy of it, so that folder is kept as well. PARTIAL is not
     * stored as a last successful time (KEY_LAST_AT stays OK-only on purpose).
     */
    fun shouldPrune(outcome: BackupOutcome): Boolean = outcome.skipped == 0 && outcome.items > 0

    /**
     * The folder to keep besides the newest: none after a complete run with documents. A run of tool results alone keeps the
     * last one that held documents, so a library that was emptied or lost does not cost its backups; [before] is the state
     * before the run.
     */
    fun toProtect(outcome: BackupOutcome, before: ScheduledBackupState): String? {
        val complete = shouldPrune(outcome)
        if (complete && outcome.written > 0) return null
        val at = before.lastDocumentsRunAt.takeIf { it > 0L } ?: before.lastRunAt.takeIf { !complete && it > 0L }
        return at?.let(::nameFor)
    }

    /**
     * Names to delete so only the newest [keep] of this app's own backup folders remain, plus the folders named [protect]
     * (the last complete run, with any " (n)" copy the picker made the same day). The user's other folders are untouched.
     * Keeping [protect] after partial runs bounds the folder count at [keep] + 1 instead of letting it grow without limit.
     * [current], the folder of the run that just finished, is never pruned: with the phone's clock set back its date
     * sorts as the oldest, and the run would otherwise delete the backup it had just written.
     */
    fun toPrune(names: List<String>, keep: Int = KEEP, protect: String? = null, current: String? = null): List<String> =
        names.filter(::isOurs).sortedByDescending(::ageKey).drop(keep)
            .filterNot { name -> listOfNotNull(protect, current).any { name == it || name.startsWith("$it (") } }
}

object ScheduledBackupScheduler {
    const val UNIQUE_NAME = "scanpro-scheduled-backup"

    fun schedule(context: Context, everyDays: Int) = enqueue(context, everyDays, ExistingPeriodicWorkPolicy.UPDATE)

    /**
     * Called at app start: puts the job back when automatic backup is on but its job is missing. A phone-to-phone
     * transfer moves these settings but not WorkManager's queue, so on the new phone the backup read as on and never
     * ran. The run then finds the folder or password lost and says so. KEEP leaves an existing job and its timing alone.
     */
    fun ensure(
        context: Context,
        enqueue: (everyDays: Int, policy: ExistingPeriodicWorkPolicy) -> Unit = { days, policy -> enqueue(context, days, policy) }
    ) {
        val state = ScheduledBackupStore(context).state()
        if (state.enabled) enqueue(state.everyDays, ExistingPeriodicWorkPolicy.KEEP)
    }

    private fun enqueue(context: Context, everyDays: Int, policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(everyDays.toLong(), TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, policy, request)
    }

    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME) }
}
