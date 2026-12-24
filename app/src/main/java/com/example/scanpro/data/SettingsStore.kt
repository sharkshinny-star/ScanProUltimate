package com.example.scanpro.data

import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.DEFAULT_REVIEW_MODE
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.model.defaultFilter
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.scanpro.core.notifications.HydrationSchedule
import kotlinx.coroutines.flow.Flow
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import com.example.scanpro.model.ocrScriptForLanguage
import com.example.scanpro.LockAfter
import android.os.Looper
import kotlinx.coroutines.flow.StateFlow

private const val APP_LOCK_KEY_NAME = "app_lock"

/**
 * What a corrupt preferences file is replaced with, instead of failing every read (and crashing the app at launch):
 * defaults, except that app lock stays ON. Empty preferences would read as "no lock", and a damaged file would then
 * open the library with no warning, which the lock's own read-error rule ("stay locked") is there to prevent. Anyone
 * whose phone has no screen lock is let in and the lock switched off by the unlock screen, so this cannot shut a
 * person out. (The list of locked folders cannot be recovered from a damaged file.)
 */
internal fun settingsAfterCorruption(): Preferences = preferencesOf(booleanPreferencesKey(APP_LOCK_KEY_NAME) to true)

private val Context.scanProSettings by preferencesDataStore(
    name = "scanpro_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { settingsAfterCorruption() }
)

/** The scanner a plain Scan opens until the person chooses one in Settings (F806). */
val DEFAULT_SCANNER_ENGINE = ScannerEngine.GOOGLE_ML_KIT

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val keyQuality = stringPreferencesKey("pdf_quality")
    private val keyAutoTitle = booleanPreferencesKey("auto_title")
    private val keyAppLock = booleanPreferencesKey(APP_LOCK_KEY_NAME)

    /** Preferences that fall back to defaults when the file can't be read, instead of throwing. */
    private val preferences: Flow<Preferences> = context.scanProSettings.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val pdfQuality: Flow<PdfQuality> = preferences.map { preferences ->
        runCatching {
            PdfQuality.valueOf(preferences[keyQuality] ?: PdfQuality.HIGH.name)
        }.getOrDefault(PdfQuality.HIGH)
    }

    private val keyDefaultScanMode = stringPreferencesKey("default_scan_mode")
    private val keyDefaultFilter = stringPreferencesKey("default_filter")
    private val keyScannerEngine = stringPreferencesKey("scanner_engine")

    /**
     * What a plain Scan opens: Google's scanner or the app's own camera. Until the person chooses, Google's (the owner's
     * decision of 2026-12-24, F806: its pages look better; before that the app's own was the default). Where it cannot run
     * (no Google Play services, its part not downloaded yet) the app's camera opens, and ID card, Book, Text and QR
     * always use the app's camera: see `scanDestination` and `scanRequestDestination`.
     */
    val scannerEngine: Flow<ScannerEngine> = preferences.map { p ->
        p[keyScannerEngine]?.let { name -> runCatching { ScannerEngine.valueOf(name) }.getOrNull() }
            ?: DEFAULT_SCANNER_ENGINE
    }

    suspend fun setScannerEngine(value: ScannerEngine) {
        context.scanProSettings.edit { it[keyScannerEngine] = value.name }
    }

    /** Mode the camera opens in when nothing asked for a particular one: a ScanMode name, or "QR". */
    val defaultScanMode: Flow<String> = preferences.map { it[keyDefaultScanMode] ?: ScanMode.DOCUMENT.name }

    /** Filter new scans start with; null keeps each mode's own (ScanMode.defaultFilter). */
    val defaultFilter: Flow<PageFilter?> = preferences.map { p ->
        p[keyDefaultFilter]?.let { name -> PageFilter.entries.firstOrNull { it.name == name } }
    }

    suspend fun setDefaultScanMode(value: String) {
        context.scanProSettings.edit { it[keyDefaultScanMode] = value }
    }

    suspend fun setDefaultFilter(value: PageFilter?) {
        context.scanProSettings.edit { if (value == null) it.remove(keyDefaultFilter) else it[keyDefaultFilter] = value.name }
    }

    /** The adjustments a new page starts with: untouched. (The old "enhance_new_pages" key may still be stored; it is ignored.) */
    suspend fun newPageAdjustments(): PageAdjustments = PageAdjustments.DEFAULT

    /**
     * The look a new page starts with when nobody picked one: the default filter, else the Document mode's own, as for
     * camera pages. Used by the Google AI Scanner, gallery imports and shared photos saved without the review.
     */
    suspend fun newPageFilter(): PageFilter = defaultFilter.first() ?: ScanMode.DOCUMENT.defaultFilter

    val autoTitle: Flow<Boolean> = preferences.map { preferences ->
        preferences[keyAutoTitle] ?: true
    }

    // On a read error, stay locked rather than silently opening the library.
    val appLock: Flow<Boolean> = context.scanProSettings.data
        .map { preferences -> preferences[keyAppLock] ?: false }
        .catch { error -> if (error is IOException) emit(true) else throw error }

    suspend fun setPdfQuality(value: PdfQuality) {
        context.scanProSettings.edit { it[keyQuality] = value.name }
    }

    suspend fun setAutoTitle(value: Boolean) {
        context.scanProSettings.edit { it[keyAutoTitle] = value }
    }

    private val keyScanHistory = booleanPreferencesKey("scan_history")

    /** Whether codes scanned in QR mode are kept in the on-device scan history; on unless the person switches it off. */
    val scanHistoryEnabled: Flow<Boolean> = preferences.map { it[keyScanHistory] ?: true }.distinctUntilChanged()

    suspend fun setScanHistoryEnabled(value: Boolean) {
        context.scanProSettings.edit { it[keyScanHistory] = value }
    }

    private val keyNamePattern = stringPreferencesKey("name_pattern")

    /** Name pattern for new scans (R34, `imaging/ScanTitle`); blank for the automatic name. */
    val namePattern: Flow<String> = preferences.map { it[keyNamePattern].orEmpty() }.distinctUntilChanged()
    suspend fun setNamePattern(value: String) {
        context.scanProSettings.edit { if (value.isBlank()) it.remove(keyNamePattern) else it[keyNamePattern] = value.trim() }
    }

    private val keyWelcomeSeen = booleanPreferencesKey("welcome_seen")

    /** False until the first-run welcome has been shown and closed. */
    val welcomeSeen: Flow<Boolean> = preferences.map { it[keyWelcomeSeen] ?: false }

    /** The intro pages were walked through again (a phone that had already seen the welcome): end with it once more. */
    suspend fun setWelcomeUnseen() {
        context.scanProSettings.edit { it[keyWelcomeSeen] = false }
    }

    suspend fun setWelcomeSeen() {
        context.scanProSettings.edit { it[keyWelcomeSeen] = true }
    }

    suspend fun setAppLock(value: Boolean) {
        context.scanProSettings.edit { it[keyAppLock] = value }
    }

    private val keyAppLockAfter = longPreferencesKey("app_lock_after_ms")

    /**
     * How long the app may be away before it locks again (U21). No stored choice, an unknown value or a read error all
     * give [LockAfter.DEFAULT], the 30 s every install had before, so existing users see no change and nothing can make
     * the wait longer than a choice the user made.
     */
    val appLockAfter: Flow<LockAfter> = preferences.map { LockAfter.fromStored(it[keyAppLockAfter]) }

    suspend fun setAppLockAfter(value: LockAfter) {
        context.scanProSettings.edit { it[keyAppLockAfter] = value.ms }
    }

    private val keyReviewMode = stringPreferencesKey("review_mode")

    /** Check pages before saving (R26). Default: [DEFAULT_REVIEW_MODE] (Always, owner's decision 2026-12-17); a stored choice is kept. */
    val reviewMode: Flow<ReviewMode> = preferences.map { p ->
        runCatching { ReviewMode.valueOf(p[keyReviewMode] ?: DEFAULT_REVIEW_MODE.name) }.getOrDefault(DEFAULT_REVIEW_MODE)
    }.distinctUntilChanged()

    suspend fun setReviewMode(value: ReviewMode) {
        context.scanProSettings.edit { it[keyReviewMode] = value.name }
    }

    private val keyThemeMode = stringPreferencesKey("theme_mode")

    // The theme a tap just picked, applied before the write reaches disk so the switch feels instant.
    private val pendingThemeMode = MutableStateFlow<ThemeMode?>(null)

    val themeMode: Flow<ThemeMode> = combine(
        preferences.map { preferences ->
            runCatching {
                // Follows Light mode by default until the user picks one.
                ThemeMode.valueOf(preferences[keyThemeMode] ?: DEFAULT_THEME_MODE.name)
            }.getOrDefault(DEFAULT_THEME_MODE)
        },
        pendingThemeMode
    ) { stored, pending -> pending ?: stored }.distinctUntilChanged()

    suspend fun setThemeMode(value: ThemeMode) {
        pendingThemeMode.value = value
        context.scanProSettings.edit { it[keyThemeMode] = value.name }
    }

    private val keyAccentPalette = stringPreferencesKey("accent_palette")

    // Like the theme mode: a tapped swatch recolours the app before the write reaches disk.
    private val pendingAccentPalette = MutableStateFlow<AccentPalette?>(null)

    /** The colour theme; [AccentPalette.INDIGO] (the original look) until one is picked. */
    val accentPalette: Flow<AccentPalette> = combine(
        preferences.map { preferences ->
            runCatching { AccentPalette.valueOf(preferences[keyAccentPalette] ?: AccentPalette.INDIGO.name) }
                .getOrDefault(AccentPalette.INDIGO)
        },
        pendingAccentPalette
    ) { stored, pending -> pending ?: stored }.distinctUntilChanged()

    /** Picking a colour theme also turns wallpaper colours off, since those would hide it. */
    suspend fun setAccentPalette(value: AccentPalette) {
        pendingAccentPalette.value = value
        context.scanProSettings.edit {
            it[keyAccentPalette] = value.name
            it[keyDynamicColor] = false
        }
    }

    private val keyFreeSpaceDismissed = longPreferencesKey("free_space_dismissed_bytes")

    /**
     * What the "Free up space" card said it could free when the user closed it, or -1 if it was never closed. The card
     * stays away until a clearly larger amount can be freed (for example after restoring a backup of old scans).
     */
    val freeSpaceDismissedBytes: Flow<Long> = preferences.map { it[keyFreeSpaceDismissed] ?: -1L }.distinctUntilChanged()

    suspend fun setFreeSpaceDismissedBytes(value: Long) {
        context.scanProSettings.edit { it[keyFreeSpaceDismissed] = value }
    }

    private val keyHomeTips = booleanPreferencesKey("home_tips")

    /** The "Did you know?" card on Home. On until closed there or switched off in Settings. */
    val homeTips: Flow<Boolean> = preferences.map { it[keyHomeTips] ?: true }

    suspend fun setHomeTips(value: Boolean) {
        context.scanProSettings.edit { it[keyHomeTips] = value }
    }

    private val keyWhatsNewSeen = intPreferencesKey("whats_new_seen")

    /** The newest "What's new" release notes already shown (0 = none). See [WHATS_NEW_VERSION]. */
    val whatsNewSeen: Flow<Int> = preferences.map { it[keyWhatsNewSeen] ?: 0 }

    suspend fun setWhatsNewSeen(version: Int) {
        context.scanProSettings.edit { it[keyWhatsNewSeen] = maxOf(version, it[keyWhatsNewSeen] ?: 0) }
    }

    private val keyDynamicColor = booleanPreferencesKey("dynamic_color")

    /** Android 12+ wallpaper colours instead of the brand palette. Off by default so the brand shows first. */
    val dynamicColor: Flow<Boolean> = preferences.map { it[keyDynamicColor] ?: false }

    suspend fun setDynamicColor(value: Boolean) {
        context.scanProSettings.edit { it[keyDynamicColor] = value }
    }

    private val keyLibrarySort = stringPreferencesKey("library_sort")
    private val keyLibraryGrid = booleanPreferencesKey("library_grid")
    private val keyTrashRetentionDays = intPreferencesKey("trash_retention_days")
    private val keyDefaultOcrScript = stringPreferencesKey("default_ocr_script")

    /** How the Files tab is sorted; a [LibrarySort] name. */
    val librarySort: Flow<String> = preferences.map { it[keyLibrarySort] ?: "UPDATED" }
    val libraryGrid: Flow<Boolean> = preferences.map { it[keyLibraryGrid] ?: true }
    /** Days a deleted document waits in the recycle bin before it is removed for good. */
    val trashRetentionDays: Flow<Int> = preferences.map { it[keyTrashRetentionDays] ?: DEFAULT_TRASH_RETENTION_DAYS }
    /** The OCR script new documents are read with. */
    // Never chosen: the script of the app's language (F602), as the tools already start with. It was always Latin, so
    // a Hindi, Chinese, Japanese or Korean phone got unreadable text in every new scan until Settings was changed.
    val defaultOcrScript: Flow<OcrScript> = preferences.map {
        runCatching { OcrScript.valueOf(it[keyDefaultOcrScript].orEmpty()) }.getOrElse {
            ocrScriptForLanguage(context.resources.configuration.locales[0]?.language.orEmpty())
        }
    }

    suspend fun setLibrarySort(value: String) { context.scanProSettings.edit { it[keyLibrarySort] = value } }

    private val keyLibrarySortAscending = stringPreferencesKey("library_sort_ascending")
    private val keyRecentSearches = stringPreferencesKey("recent_searches")

    /** Files sort direction (R35): true ascending, false descending, null the key's own default. */
    val librarySortAscending: Flow<Boolean?> = preferences.map { p ->
        when (p[keyLibrarySortAscending]) { "ASC" -> true; "DESC" -> false; else -> null }
    }
    suspend fun setLibrarySortAscending(value: Boolean?) {
        context.scanProSettings.edit { if (value == null) it.remove(keyLibrarySortAscending) else it[keyLibrarySortAscending] = if (value) "ASC" else "DESC" }
    }

    /** Recent search terms, newest first (R35). */
    val recentSearches: Flow<List<String>> = preferences.map { JsonCodec.decodeStringList(it[keyRecentSearches]) }.distinctUntilChanged()
    suspend fun recordSearch(term: String) {
        // H24: with "Remember searches" off nothing is stored.
        context.scanProSettings.edit {
            if (it[keyRememberSearches] ?: true) {
                it[keyRecentSearches] = JsonCodec.encodeStringList(RecentSearches.add(JsonCodec.decodeStringList(it[keyRecentSearches]), term))
            }
        }
    }

    private val keyRememberSearches = booleanPreferencesKey("remember_searches")

    /** Settings > Privacy > Remember searches (H24): on by default. */
    val rememberSearches: Flow<Boolean> = preferences.map { it[keyRememberSearches] ?: true }.distinctUntilChanged()

    /** Turning it off also clears the searches already stored. */
    suspend fun setRememberSearches(value: Boolean) {
        context.scanProSettings.edit {
            it[keyRememberSearches] = value
            if (!value) it.remove(keyRecentSearches)
        }
    }
    suspend fun clearRecentSearches() { context.scanProSettings.edit { it.remove(keyRecentSearches) } }
    suspend fun setLibraryGrid(value: Boolean) { context.scanProSettings.edit { it[keyLibraryGrid] = value } }
    suspend fun setTrashRetentionDays(value: Int) { context.scanProSettings.edit { it[keyTrashRetentionDays] = value.coerceIn(1, 365) } }
    suspend fun setDefaultOcrScript(value: OcrScript) { context.scanProSettings.edit { it[keyDefaultOcrScript] = value.name } }

    private val keyEmptyFolders = stringSetPreferencesKey("listed_folders")

    /**
     * Names of folders made with "New folder" before any document is in them (W4-A). A folder is otherwise only a field
     * on its documents, so an empty one would vanish; these names keep it listed. Nothing in the database changes.
     * Matched ignoring case, like every folder name in the app.
     */
    val listedFolders: Flow<Set<String>> = preferences.map { it[keyEmptyFolders] ?: emptySet() }.distinctUntilChanged()

    /** Lists [name] as a folder; a name already listed (in any case) is kept as it is. */
    suspend fun addListedFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        context.scanProSettings.edit {
            val now = it[keyEmptyFolders] ?: emptySet()
            if (now.none { n -> n.equals(clean, ignoreCase = true) }) it[keyEmptyFolders] = now + clean
        }
    }

    /** Takes [name] (any case) off the list; the documents in a folder of that name are not touched. */
    suspend fun removeListedFolder(name: String) {
        context.scanProSettings.edit {
            val now = it[keyEmptyFolders] ?: return@edit
            val next = now.filterNot { n -> n.equals(name.trim(), ignoreCase = true) }.toSet()
            if (next.size != now.size) it[keyEmptyFolders] = next
        }
    }

    /** A renamed folder keeps its place on the list under its new name. */
    suspend fun renameListedFolder(oldName: String, newName: String) {
        context.scanProSettings.edit {
            val now = it[keyEmptyFolders] ?: return@edit
            if (now.none { n -> n.equals(oldName.trim(), ignoreCase = true) }) return@edit
            val kept = now.filterNot { n -> n.equals(oldName.trim(), ignoreCase = true) || n.equals(newName.trim(), ignoreCase = true) }
            it[keyEmptyFolders] = (kept + newName.trim()).toSet()
        }
    }

    private val keyLockedFolders = stringSetPreferencesKey("locked_folders")
    /**
     * Folder names (lower-cased) whose documents need the phone's unlock; see FolderLock. Fails closed, like [appLock]:
     * a read error emits nothing (never an empty set, which would open every locked folder) and the read is tried
     * again, so FolderLock keeps hiding every folder until a good read.
     */
    val lockedFolders: Flow<Set<String>> =
        context.scanProSettings.data.map { it[keyLockedFolders] ?: emptySet() }.failClosedOnReadError()

    suspend fun setFolderLocked(folderKey: String, locked: Boolean) {
        context.scanProSettings.edit {
            val now = it[keyLockedFolders] ?: emptySet()
            it[keyLockedFolders] = if (locked) now + folderKey else now - folderKey
        }
        // The cache is written only by the DataStore collector, never directly, so an older emission cannot overwrite a
        // newer one (R3-m1). Wait here until it has caught up, so the undo writer sees the change once this returns.
        lockedFoldersCache.awaitContains(folderKey, locked)
    }

    private val lockedFoldersCache = LockedFoldersCache(lockedFolders)

    /**
     * [lockedFolders] as last read, without waiting (W6-B, replacing a runBlocking read on every undo save). Kept
     * current from DataStore by one collector, started on first use; null until the first read has finished, which
     * callers treat as "unknown".
     */
    val lockedFoldersNow: StateFlow<Set<String>?>
        get() = lockedFoldersCache.value

    /**
     * [lockedFoldersNow]'s value; off the main thread, waits up to [maxWaitMs] for the first read if it has not finished
     * (a plain latch, no runBlocking). Null when it is still unknown.
     */
    fun lockedFoldersNowOrWait(maxWaitMs: Long): Set<String>? =
        lockedFoldersCache.valueOrWait(maxWaitMs, onMainThread = Looper.myLooper() == Looper.getMainLooper())

    // "completed_scans" and "feedback_prompt_shown" were the one-time rating sheet's; FeedbackPrompts replaced them.

    private val keyNotifyFinished = booleanPreferencesKey("notify_finished")
    private val keyNotifyFailures = booleanPreferencesKey("notify_failures")
    private val keyNotifyTrash = booleanPreferencesKey("notify_trash")
    private val keyNotifyBackup = booleanPreferencesKey("notify_backup")
    private val keyHydrationReminders = booleanPreferencesKey("notify_drink_water")
    private val keyHydrationFirstMinute = intPreferencesKey("drink_water_first_minute")
    private val keyHydrationLastMinute = intPreferencesKey("drink_water_last_minute")
    private val keyHydrationEveryMinutes = intPreferencesKey("drink_water_every_minutes")
    private val keyLastBackupAt = longPreferencesKey("last_backup_at")
    private val keyLastBackupReminderAt = longPreferencesKey("last_backup_reminder_at")

    /** A job that finished while the app was out of sight. On by default: it answers the user's own request. */
    val notifyFinished: Flow<Boolean> = preferences.map { it[keyNotifyFinished] ?: DEFAULT_NOTIFY_FINISHED }
    /** A job that failed while the app was out of sight. On by default, for the same reason. */
    val notifyFailures: Flow<Boolean> = preferences.map { it[keyNotifyFailures] ?: DEFAULT_NOTIFY_FAILURES }
    /** A day before documents leave the recycle bin for good. Off until the user asks for it. */
    // On by default: documents are never removed for good without a word (E03, CLAUDE.md).
    val notifyTrash: Flow<Boolean> = preferences.map { it[keyNotifyTrash] ?: DEFAULT_NOTIFY_TRASH }
    /** A reminder when no backup was made for a month. Off until the user asks for it. */
    val notifyBackup: Flow<Boolean> = preferences.map { it[keyNotifyBackup] ?: DEFAULT_NOTIFY_BACKUP }
    /**
     * Drink-water reminders through the day ([com.example.scanpro.core.notifications.HydrationSchedule]). On by
     * default (owner request, 2026-11-16); the switch and the timings are in Settings > Notifications.
     */
    // Off until the user turns them on: an unrelated reminder from a scanner is a surprise (E02).
    val hydrationReminders: Flow<Boolean> = preferences.map { it[keyHydrationReminders] ?: DEFAULT_HYDRATION_REMINDERS }
    suspend fun setHydrationReminders(value: Boolean) { context.scanProSettings.edit { it[keyHydrationReminders] = value } }
    /** When the reminders fall: the first of the day, the time after which there are none, and the gap between them. */
    val hydrationTiming: Flow<HydrationSchedule.Timing> = preferences.map {
        HydrationSchedule.Timing(
            firstMinute = it[keyHydrationFirstMinute] ?: HydrationSchedule.DEFAULT_FIRST_MINUTE,
            lastMinute = it[keyHydrationLastMinute] ?: HydrationSchedule.DEFAULT_LAST_MINUTE,
            everyMinutes = it[keyHydrationEveryMinutes] ?: HydrationSchedule.DEFAULT_EVERY_MINUTES
        )
    }.distinctUntilChanged()
    suspend fun setHydrationTiming(value: HydrationSchedule.Timing) {
        context.scanProSettings.edit {
            it[keyHydrationFirstMinute] = value.firstMinute
            it[keyHydrationLastMinute] = value.lastMinute
            it[keyHydrationEveryMinutes] = value.everyMinutes
        }
    }
    /** When the last backup was written (0 when never), and when the last reminder about it was shown. */
    val lastBackupAt: Flow<Long> = preferences.map { it[keyLastBackupAt] ?: 0L }
    val lastBackupReminderAt: Flow<Long> = preferences.map { it[keyLastBackupReminderAt] ?: 0L }

    suspend fun setNotifyFinished(value: Boolean) { context.scanProSettings.edit { it[keyNotifyFinished] = value } }
    suspend fun setNotifyFailures(value: Boolean) { context.scanProSettings.edit { it[keyNotifyFailures] = value } }
    suspend fun setNotifyTrash(value: Boolean) { context.scanProSettings.edit { it[keyNotifyTrash] = value } }
    suspend fun setNotifyBackup(value: Boolean, now: Long = System.currentTimeMillis()) {
        context.scanProSettings.edit {
            it[keyNotifyBackup] = value
            // The month is counted from when the reminder was switched on, not from a backup made long ago.
            if (value) it[keyLastBackupReminderAt] = now
        }
    }
    suspend fun recordBackup(now: Long = System.currentTimeMillis()) { context.scanProSettings.edit { it[keyLastBackupAt] = now } }
    suspend fun recordBackupReminder(now: Long = System.currentTimeMillis()) { context.scanProSettings.edit { it[keyLastBackupReminderAt] = now } }
}

/** 30 days, as in most phones' Files and Photos apps: 7 left too little time to notice a mistake (E03). */
const val DEFAULT_TRASH_RETENTION_DAYS = 30

/**
 * What the notification switches read before anything is saved. The store and the settings screen's first frame both
 * use these, so a switch cannot start in one state and flip to the other once the saved value arrives.
 */
const val DEFAULT_NOTIFY_FINISHED = true
const val DEFAULT_NOTIFY_FAILURES = true
const val DEFAULT_NOTIFY_TRASH = true
const val DEFAULT_NOTIFY_BACKUP = false
const val DEFAULT_HYDRATION_REMINDERS = false

/** The theme until the user picks one: Light mode by default. */
val DEFAULT_THEME_MODE = ThemeMode.LIGHT
/** The recycle-bin retention choices offered in Settings. */
val TRASH_RETENTION_CHOICES = listOf(7, 14, 30)

/**
 * The release notes the "What's new" sheet describes. Raise it (and update the sheet) when a release has
 * something worth telling existing users about; everyone who has not seen that version yet sees it once.
 * New installs skip it: the welcome already covers everything.
 */
const val WHATS_NEW_VERSION = 2

/**
 * On an [IOException] emits nothing and reads again after [retryDelayMs] (longer each time, at most a minute), instead
 * of falling back to a default. For settings whose default would weaken a lock (the locked-folder list).
 */
internal fun <T> Flow<T>.failClosedOnReadError(retryDelayMs: Long = 1_000L): Flow<T> =
    retryWhen { cause, attempt ->
        if (cause !is IOException) return@retryWhen false
        kotlinx.coroutines.delay((retryDelayMs shl attempt.coerceAtMost(6).toInt()).coerceAtMost(60_000L))
        true
    }
