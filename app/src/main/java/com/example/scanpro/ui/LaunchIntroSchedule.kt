package com.example.scanpro.ui

import android.content.Context
import android.os.StrictMode
import java.util.TimeZone

/**
 * When the launch animation plays (owner, 2026-12-17, decision delegated): on the first launch after an install or an
 * update, and on the first launch of each day. Every other start goes straight into the app, so someone opening the app
 * several times a day is not held up each time (whole-app debate O2: the animation took about 1.6 s of every cold start).
 * The animation itself (its colours and timing) is unchanged; this only decides whether it plays.
 */
internal object LaunchIntroSchedule {
    private const val PREFS = "launch_intro"
    private const val KEY_VERSION = "last_version"
    private const val KEY_DAY = "last_day"

    /** Pure rule: play when the app version or the calendar day differs from the last time it played. */
    internal fun isDue(lastVersion: Long, currentVersion: Long, lastDay: Long, today: Long): Boolean =
        lastVersion != currentVersion || lastDay != today

    /**
     * Whether the animation should play now; when it should, it is recorded as played, so it plays once per day and
     * once per version. A small preference read on the main thread at start (one tiny file, already cached after first use).
     */
    fun consumeIfDue(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val policy = StrictMode.allowThreadDiskReads()
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val version = currentVersion(context)
            val day = localDay(nowMillis)
            if (!isDue(prefs.getLong(KEY_VERSION, -1L), version, prefs.getLong(KEY_DAY, Long.MIN_VALUE), day)) return false
            prefs.edit().putLong(KEY_VERSION, version).putLong(KEY_DAY, day).apply()
            return true
        } finally {
            StrictMode.setThreadPolicy(policy)
        }
    }

    /** The local calendar day of [millis] (java.time needs API 26; min SDK is 24). */
    internal fun localDay(millis: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        Math.floorDiv(millis + zone.getOffset(millis), 86_400_000L)

    @Suppress("DEPRECATION")
    private fun currentVersion(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        // The install/update time changes with every update even when the version code does not (test builds).
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode * 31 + info.lastUpdateTime
        else info.versionCode.toLong() * 31 + info.lastUpdateTime
    }.getOrDefault(0L)
}
