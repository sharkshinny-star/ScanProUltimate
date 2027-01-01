package com.example.scanpro

import com.example.scanpro.core.text.AppStrings
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.scanpro.backup.ScheduledBackupScheduler
import com.example.scanpro.core.crash.CrashReporter
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.feature.tools.edit.PdfStandardFonts
import com.example.scanpro.imaging.OpenCvRuntime
import com.example.scanpro.work.CacheCleaner
import com.example.scanpro.work.CleanupWorker
import com.google.android.play.core.splitcompat.SplitCompat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import com.example.scanpro.core.memory.MemoryTrim
import com.example.scanpro.core.text.AppLocale
import com.example.scanpro.core.util.DeviceMemory
import com.example.scanpro.scanner.DocumentMlRuntime
import com.example.scanpro.work.HydrationReminders
import kotlinx.coroutines.runBlocking

@HiltAndroidApp
class ScanProApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifications: AppNotifications
    @Inject lateinit var hydrationReminders: HydrationReminders

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun attachBaseContext(base: Context) {
        // Android 12 and older: the language chosen in the app (13+ applies it through LocaleManager).
        super.attachBaseContext(AppLocale.wrap(base))
        // Makes code from on-demand modules (translation) usable as soon as Play installs them, without a restart.
        // Skipped for a sideloaded universal APK: it has no splits, so the call only costs start-up time.
        if (needsSplitCompat(splitNamesOf(), installerOf(base))) SplitCompat.install(this)
    }

    // ApplicationInfo.splitNames exists from API 26; before that the install is kept, as it was.
    private fun splitNamesOf(): Array<String>? =
        if (android.os.Build.VERSION.SDK_INT >= 26) applicationInfo?.splitNames else arrayOf("unknown")

    @Suppress("DEPRECATION")
    private fun installerOf(context: Context): String? =
        runCatching { context.packageManager.getInstallerPackageName(context.packageName) }.getOrNull()

    override fun onCreate() {
        super.onCreate()
        AppLocale.warmUp(this)
        // Before anything can throw a user-facing error: engines without a Context read their messages through it.
        AppStrings.init(this)
        // Before any image work: decides the smaller limits for phones with little memory (OEM row 8).
        DeviceMemory.init(this)
        if (BuildConfig.DEBUG) enableStrictMode()
        PDFBoxResourceLoader.init(this)
        // PDFBox's standard fonts (PdfStandardFonts): the first time Watermark, Header and footer or Add image measured
        // text, loading them held the main thread for a few hundred milliseconds. Loaded here
        // rather than when the Tools tab first opens, since a tool's file is picked only a second or two after that.
        // The thread starts once the main thread is first idle (after the first frame) and runs at the lowest priority,
        // so it does not slow the app's start.
        Looper.myQueue().addIdleHandler {
            Thread { PdfStandardFonts.load() }.apply {
                name = "pdfbox-fonts"
                priority = Thread.MIN_PRIORITY
            }.start()
            // Maven OpenCV packages the native libraries in the app. Loaded off the main thread, and started from here
            // rather than from the first line of start-up (audit 14), so the load does not compete with the activity
            // being built; a PDF opened from another app never uses it. At normal priority, not the lowest: the load
            // holds the lock every OpenCV caller waits on (OpenCvRuntime.ensureLoaded), and a caller that gets there
            // first (the camera from a scan shortcut) does the load itself.
            OpenCvRuntime.preloadInBackground()
            false
        }
        CrashReporter.install(this)
        // Off the main thread: WorkManager's first use reads its database, and the cache sweep clears temporary
        // copies of documents that a crash may have left behind. Neither should delay the first frame.
        Thread {
            // The small settings files some screens read while they are first drawn (camera, Tools, document, phone
            // files, the prompts decided on every screen change): opened here, so that first read does not wait for
            // the disk on the main thread (audit P10).
            PRE_OPENED_PREFS.forEach { name ->
                runCatching { getSharedPreferences(name, MODE_PRIVATE) }
            }
            runCatching { scheduleMaintenance() }
            // The automatic backup's job does not move to a new phone with its settings; put it back when it is missing.
            runCatching { ScheduledBackupScheduler.ensure(this) }
            runCatching { CacheCleaner.purge(this) }
            // Scans saved just before the app was closed whose text was never queued for reading are queued now.
            runCatching { com.example.scanpro.work.ScanTextWorker.resumePending(this) }
            // Channels exist from the start, so Android's notification settings list them before the first notice.
            runCatching { notifications.ensureChannels() }
            // Stage & warm up the on-device document segmenter off the UI thread before the camera opens.
            runCatching { DocumentMlRuntime.warmUp(this) }
            // The drink-water queue: kept while the reminders are on, emptied while they are off.
            runCatching { runBlocking { hydrationReminders.sync() } }
        }.apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * Pictures kept for quick redrawing are let go when Android asks for memory or ScanPro goes to the background (F308),
     * so phone makers' task killers, which close the largest background apps first, leave ScanPro where it was.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MemoryTrim.trimAll(level)
    }

    /** Debug builds only: see [DebugStrictMode]. */
    private fun enableStrictMode() = DebugStrictMode.install()

    private fun scheduleMaintenance() {
        val request = PeriodicWorkRequestBuilder<CleanupWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(6, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            CleanupWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    companion object {
        /**
         * Settings files read synchronously while a screen is drawn; see [onCreate]. `viewer_prefs` comes first: a PDF
         * opened from another app reads it at once. The next four are read for an ordinary start: whether the launch
         * animation plays, and Home's first-run hints and backup card. The last two are the stores of `FilesAccessPrompts`
         * and `FeedbackPrompts`, which `ScanProApp` reads in composition on every screen change.
         */
        internal val PRE_OPENED_PREFS = listOf(
            "viewer_prefs", "launch_intro", "first_run_hints", "home_nudges", "scheduled_backup",
            "scanner_prefs", "tools_ui", "translation_downloads", "phone_files", "files_access_prompts", "feedback_prompts"
        )

        /** True when installed with split APKs (Play delivers them) or from Play, where on-demand modules can arrive later. */
        internal fun needsSplitCompat(splitNames: Array<String>?, installer: String?): Boolean =
            !splitNames.isNullOrEmpty() || installer == "com.android.vending"
    }
}
