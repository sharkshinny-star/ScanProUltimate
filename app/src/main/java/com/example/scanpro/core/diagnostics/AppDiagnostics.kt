package com.example.scanpro.core.diagnostics

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import com.example.scanpro.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import android.util.Log
import com.example.scanpro.core.util.DeviceMemory
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.scanner.CameraSetup
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Diagnostic logger and system info collector for support issue reports.
 * Captures device state, display metrics, memory, storage, recent crash traces,
 * in-memory events, and system logcat to facilitate swift troubleshooting.
 */
object AppDiagnostics {

    private const val MAX_IN_MEMORY_LOGS = 100
    private const val SECTION_DIVIDER = "================================================================"
    private val inMemoryLogs = ArrayDeque<String>(MAX_IN_MEMORY_LOGS)

    /**
     * Takes what is private out of text that is about to leave the phone in a report: the app's folder paths, other
     * apps' content links, paths in shared storage, and the names of exported files (they come from document titles). Pure, so it can be
     * tested; [redact] fills in this app's paths.
     */
    internal fun redactPaths(text: String, appPaths: List<String>, packageName: String): String {
        var out = text
        appPaths.filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }.forEach { out = out.replace(it, "<app>") }
        out = out.replace(Regex("/data/(?:user/\\d+|data)/" + Regex.escape(packageName)), "<app>")
        // A title can hold spaces ("Passport scan.pdf"): up to a known extension on the same line, or else to the next space.
        out = out.replace(Regex("(exports/)(?:[^\\n\"')\\]]*?\\.(?:pdf|docx|xlsx|pptx|txt|jpe?g|png|webp|zip|scanpro|csv|html?)\\b|[^\\s\"')\\]]+)", RegexOption.IGNORE_CASE), "$1<file>")
        // Files in shared storage carry the user's own names ("Download/Passport Jane Doe.pdf"): the whole path goes,
        // matched the same way as exported names.
        out = out.replace(Regex("(?:/storage/|/sdcard/|/mnt/sdcard/)(?:[^\\n\"')\\]]*?\\.(?:pdf|docx?|xlsx?|pptx?|txt|jpe?g|png|webp|heic|gif|zip|scanpro|csv|html?)\\b|[^\\s\"')\\]:]+)", RegexOption.IGNORE_CASE), "<file>")
        out = out.replace(Regex("content://[^\\s\"')\\]]+"), "<content-uri>")
        return out
    }

    fun redact(context: Context, text: String): String = redactPaths(
        text,
        listOfNotNull(
            context.filesDir?.absolutePath, context.cacheDir?.absolutePath, context.dataDir?.absolutePath,
            context.getExternalFilesDir(null)?.absolutePath, context.externalCacheDir?.absolutePath
        ),
        context.packageName
    )

    @Synchronized
    fun recordEvent(tag: String, message: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val entry = "$stamp [$tag] $message"
        if (inMemoryLogs.size >= MAX_IN_MEMORY_LOGS) {
            inMemoryLogs.removeFirst()
        }
        inMemoryLogs.addLast(entry)
        Log.d(tag, message)
    }

    @Synchronized
    fun getInMemoryLogs(): List<String> = inMemoryLogs.toList()

    /**
     * Collects the last [maxLines] lines of logcat for this app process.
     */
    fun collectLogcat(maxLines: Int = 150): String = runCatching {
        fun dump(vararg args: String): List<String> {
            val process = ProcessBuilder(listOf("logcat", "-d", "-v", "time", "-t", maxLines.toString()) + args)
                .redirectErrorStream(true) // an undrained stderr pipe could block the process
                .start()
            // "-d" dumps and exits, but a hung logcat must not hang the report: a watchdog destroys it after 10 s,
            // which ends the blocking read below.
            val watchdog = Thread {
                try { Thread.sleep(10_000); process.destroy() } catch (_: InterruptedException) { }
            }.apply { isDaemon = true; start() }
            return try {
                process.inputStream.bufferedReader().use { it.readLines() }
            } finally {
                watchdog.interrupt()
                process.destroy()
            }
        }
        val lines = dump("--pid=${Process.myPid()}").ifEmpty { dump() }
        lines.takeLast(maxLines).joinToString("\n")
    }.getOrDefault("")

    /**
     * Reads the most recent crash report recorded by CrashReporter, if any.
     */
    fun getRecentCrashReport(context: Context): String? = runCatching {
        val dir = File(context.filesDir, "crash-reports")
        dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.maxByOrNull { it.lastModified() }
            ?.readText()
            ?.let { redact(context, it) }
    }.getOrNull()

    /**
     * Compiles a comprehensive diagnostic report of the system, hardware, memory, storage,
     * display, and environment.
     */
    // The free space is shown as information only; allocatable bytes (which count clearable caches) are not what is meant.
    @SuppressLint("UsableSpace")
    fun buildSystemInfo(context: Context): String = buildString {
        val res = context.resources
        val dm = res.displayMetrics
        val config = res.configuration
        val runtime = Runtime.getRuntime()
        val usedMemMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMemMb = runtime.maxMemory() / (1024 * 1024)

        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager?.getMemoryInfo(memInfo)

        val filesDir = context.filesDir
        val freeSpaceMb = filesDir.usableSpace / (1024 * 1024)
        val totalSpaceMb = filesDir.totalSpace / (1024 * 1024)
        val cacheSizeMb = runCatching {
            context.cacheDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum() / (1024 * 1024)
        }.getOrDefault(0L)

        val packageInfo = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val installDate = packageInfo?.firstInstallTime?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(it)) } ?: "unknown"
        val updateDate = packageInfo?.lastUpdateTime?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(it)) } ?: "unknown"

        appendLine("[APPLICATION]")
        appendLine("App: ScanAnyTime ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.BUILD_TYPE}]")
        appendLine("Package: ${context.packageName}")
        appendLine("Installed: $installDate | Updated: $updateDate")
        appendLine()

        appendLine("[DEVICE & PLATFORM]")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.PRODUCT})")
        appendLine("Brand: ${Build.BRAND} | Hardware: ${Build.HARDWARE} | Board: ${Build.BOARD}")
        appendLine("Android OS: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("Security Patch: ${Build.VERSION.SECURITY_PATCH}")
        appendLine("Fingerprint: ${Build.FINGERPRINT}")
        appendLine()

        appendLine("[DISPLAY & ENVIRONMENT]")
        val orientation = if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) "Landscape" else "Portrait"
        val darkTheme = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        appendLine("Screen: ${dm.widthPixels}x${dm.heightPixels} @ ${dm.densityDpi}dpi (density scale: ${dm.density}, font scale: ${config.fontScale})")
        appendLine("Orientation: $orientation | Dark Theme: $darkTheme")
        appendLine("Locale: ${Locale.getDefault().toLanguageTag()} (${Locale.getDefault().displayName})")
        appendLine("Timezone: ${TimeZone.getDefault().id} (${TimeZone.getDefault().getDisplayName(false, TimeZone.SHORT)})")
        appendLine()

        appendLine("[MEMORY & STORAGE]")
        appendLine("Heap Memory: ${usedMemMb}MB used / ${maxMemMb}MB max")
        appendLine("Low-memory limits: ${DeviceMemory.isLow} (RAM ${DeviceMemory.totalRamMb}MB, heap class ${actManager?.memoryClass ?: 0}MB)")
        appendLine("System Low RAM: ${memInfo.lowMemory} (Avail: ${memInfo.availMem / (1024 * 1024)}MB / Threshold: ${memInfo.threshold / (1024 * 1024)}MB)")
        appendLine("Internal Storage: ${freeSpaceMb}MB free of ${totalSpaceMb}MB")
        appendLine("App Cache: ~${cacheSizeMb}MB")
        appendLine()

        appendLine("[CAMERA & GOOGLE SERVICES]")
        append(cameraSection(context))
    }

    /** What the report says about the back camera, as plain facts. Hardware, never a photo, a name or a place. */
    internal data class CameraFacts(
        /** [CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL], or null when the phone has no readable back camera. */
        val hardwareLevel: Int?,
        /** [CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] in dioptres (0 = fixed focus); null when not reported. */
        val minFocusDioptres: Float?,
        /** The largest JPEG the camera offers, in pixels, as "WxH"; null when unknown. */
        val largestJpeg: String?,
        /** [com.google.android.gms.common.ConnectionResult] code from Google Play services, or null when it could not be asked. */
        val playServicesStatus: Int?,
        /** Installed Google Play services version code, or null. */
        val playServicesVersion: Long?,
        /** The scanner's working [CameraSetup] in this process. */
        val setup: CameraSetup,
        /** The saved HD switch (null: never touched, so the default applies). */
        val hdChoice: Boolean?,
    )

    internal fun hardwareLevelName(level: Int?): String = when (level) {
        null -> "unknown"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        else -> "other ($level)"
    }

    internal fun focusDistanceText(dioptres: Float?): String = when {
        dioptres == null -> "not reported"
        dioptres <= 0f -> "fixed focus (0 dioptres)"
        else -> "%.1f cm (%.2f dioptres)".format(Locale.ROOT, 100f / dioptres, dioptres)
    }

    internal fun playServicesText(status: Int?, version: Long?): String = when (status) {
        null -> "unknown"
        ConnectionResult.SUCCESS -> "available" + (version?.let { " (version code $it)" } ?: "")
        ConnectionResult.SERVICE_MISSING -> "missing"
        ConnectionResult.SERVICE_UPDATING -> "updating"
        ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED -> "update required" + (version?.let { " (version code $it)" } ?: "")
        ConnectionResult.SERVICE_DISABLED -> "disabled"
        ConnectionResult.SERVICE_INVALID -> "invalid"
        else -> "not available (code $status)"
    }

    /** The section's lines, from [facts]; pure so the wording is tested without a camera. */
    internal fun cameraLines(facts: CameraFacts): String = buildString {
        appendLine("Back camera hardware level: ${hardwareLevelName(facts.hardwareLevel)}")
        appendLine("Back camera minimum focus distance: ${focusDistanceText(facts.minFocusDioptres)}")
        appendLine("Back camera largest JPEG: ${facts.largestJpeg ?: "unknown"}")
        appendLine(
            "Scanner camera setup: ${facts.setup.name} (${if (facts.setup.allStreams) "preview, photo and live detection" else "preview and one more stream"}; " +
                "high-resolution photos ${if (facts.setup.highResolution) "allowed" else "not allowed"})"
        )
        appendLine("HD capture switch: ${when (facts.hdChoice) { true -> "on (saved)"; false -> "off (saved)"; null -> "default (never changed)" }}")
        appendLine("Google Play services: ${playServicesText(facts.playServicesStatus, facts.playServicesVersion)}")
    }

    private fun cameraSection(context: Context): String = cameraLines(readCameraFacts(context))

    /** Reads the facts without opening the camera or needing its permission; each is unknown when the phone will not say. */
    private fun readCameraFacts(context: Context): CameraFacts {
        var level: Int? = null
        var focus: Float? = null
        var largest: String? = null
        runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val back = manager.cameraIdList.map { it to manager.getCameraCharacteristics(it) }
                .firstOrNull { (_, c) -> c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
                ?.second
            if (back != null) {
                level = back.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                focus = back.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
                largest = back.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.JPEG)
                    ?.maxByOrNull { it.width.toLong() * it.height }?.let { "${it.width}x${it.height}" }
            }
        }
        val status = runCatching { GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) }.getOrNull()
        val version = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("com.google.android.gms", 0).let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() }
        }.getOrNull()
        val hd = runCatching { ScannerPrefs(context).let { if (it.contains("hd")) it.getBoolean("hd", true) else null } }.getOrNull()
        return CameraFacts(level, focus, largest, status, version, CameraSetup.working, hd)
    }

    /**
     * Builds the full diagnostic report including system info, recent crash, in-memory events,
     * and logcat dump.
     */
    fun buildFullReport(context: Context): String = buildString {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        appendLine(SECTION_DIVIDER)
        appendLine("SCANANYTIME SYSTEM & DIAGNOSTIC REPORT")
        appendLine("Generated: $stamp")
        appendLine(SECTION_DIVIDER)
        appendLine()

        appendLine(buildSystemInfo(context))

        appendLine(SECTION_DIVIDER)
        appendLine("RECENT CRASH / UNCAUGHT EXCEPTION")
        appendLine(SECTION_DIVIDER)
        val crash = getRecentCrashReport(context)
        if (!crash.isNullOrBlank()) {
            appendLine(crash.trim())
        } else {
            appendLine("No recent crashes recorded.")
        }
        appendLine()

        val inMemory = getInMemoryLogs()
        if (inMemory.isNotEmpty()) {
            appendLine(SECTION_DIVIDER)
            appendLine("IN-APP EVENT TRAIL (${inMemory.size} events)")
            appendLine(SECTION_DIVIDER)
            inMemory.forEach { appendLine(redact(context, it)) }
            appendLine()
        }

        appendLine(SECTION_DIVIDER)
        appendLine("SYSTEM LOGCAT (RECENT)")
        appendLine(SECTION_DIVIDER)
        val logcat = redact(context, collectLogcat(150))
        if (logcat.isNotBlank()) {
            appendLine(logcat.trim())
        } else {
            appendLine("Logcat output unavailable or empty.")
        }
        appendLine()
        appendLine(SECTION_DIVIDER)
        appendLine("END OF REPORT")
        appendLine(SECTION_DIVIDER)
    }

    /**
     * Writes the diagnostic report to a temporary cache file under exports/,
     * which is exposed via FileProvider for sharing/email attachments.
     */
    fun generateReportFile(context: Context): File {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val reportFile = File(exportsDir, "scanpro_issue_report.txt")
        val content = buildFullReport(context)
        reportFile.writeText(content)
        return reportFile
    }
}
