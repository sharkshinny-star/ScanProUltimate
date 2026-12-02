package com.example.scanpro

import com.example.scanpro.core.text.AppStrings
import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.scanpro.core.crash.CrashReporter
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.feature.tools.PdfStandardFonts
import com.example.scanpro.imaging.OpenCvRuntime
import com.example.scanpro.work.CacheCleaner
import com.example.scanpro.work.CleanupWorker
import com.google.android.play.core.splitcompat.SplitCompat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class ScanProApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifications: AppNotifications
    @Inject lateinit var hydrationReminders: com.example.scanpro.work.HydrationReminders

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun attachBaseContext(base: Context) {
        // Android 12 and older: the language chosen in the app (13+ applies it through LocaleManager).
        super.attachBaseContext(com.example.scanpro.core.text.AppLocale.wrap(base))
        // Makes code from on-demand modules (translation) usable as soon as Play installs them, without a restart.
        SplitCompat.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        com.example.scanpro.core.text.AppLocale.warmUp(this)
        // Before anything can throw a user-facing error: engines without a Context read their messages through it.
        AppStrings.init(this)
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
            false
        }
        // Maven OpenCV packages the native libraries in the app. Load them off the main thread so they
        // don't hold up the first frame.
        OpenCvRuntime.preloadInBackground()
        CrashReporter.install(this)
        // Off the main thread: WorkManager's first use reads its database, and the cache sweep clears temporary
        // copies of documents that a crash may have left behind. Neither should delay the first frame.
        Thread {
            runCatching { scheduleMaintenance() }
            runCatching { CacheCleaner.purge(this) }
            // Channels exist from the start, so Android's notification settings list them before the first notice.
            runCatching { notifications.ensureChannels() }
            // Stage & warm up the on-device document segmenter off the UI thread before the camera opens.
            runCatching { com.example.scanpro.scanner.DocumentMlRuntime.warmUp(this) }
            // The drink-water queue: kept while the reminders are on, emptied while they are off.
            runCatching { kotlinx.coroutines.runBlocking { hydrationReminders.sync() } }
        }.apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * Pictures kept for quick redrawing are let go when Android asks for memory or ScanPro goes to the background (F308),
     * so phone makers' task killers, which close the largest background apps first, leave ScanPro where it was.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.example.scanpro.core.memory.MemoryTrim.trimAll(level)
    }

    /**
     * Debug builds log disk and network work on the main thread, and leaked files, cursors and activities,
     * to logcat under the "StrictMode" tag. Nothing is thrown, so a violation never stops a debug session.
     */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build()
        )
    }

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
}
