package com.example.scanpro.feature.settings

import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.heightIn
import com.example.scanpro.navigation.ScanProDestinations
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.BuildConfig
import com.example.scanpro.LockAfter
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.BrandMark
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.data.OversizedPdfs
import com.example.scanpro.model.cameraMode
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.core.text.AppLocale
import androidx.compose.runtime.remember

/**
 * Settings pages (F140). The main page lists them in [group]s, each with a one-line summary of the page's current state
 * (U6, 2026-12-17: "Light · Indigo · English", "App lock off"), not the names of the settings inside.
 */
internal enum class SettingsPage(@StringRes val title: Int, val icon: ImageVector, val tone: TileTone, val group: Int) {
    SCANNING(R.string.settings_section_scanning, Icons.Rounded.CameraAlt, TileTone.Indigo, 0),
    APPEARANCE(R.string.settings_section_appearance, Icons.Rounded.Palette, TileTone.Violet, 0),
    NOTIFICATIONS(R.string.settings_section_notifications, Icons.Rounded.Notifications, TileTone.Amber, 0),
    BACKUP(R.string.settings_section_backup, Icons.Rounded.Backup, TileTone.Teal, 1),
    RECYCLE_BIN(R.string.settings_section_recycle_bin, Icons.Rounded.Delete, TileTone.Slate, 1),
    LANGUAGE_PACKS(R.string.settings_section_language_packs, Icons.Rounded.Translate, TileTone.Sky, 1),
    PRIVACY(R.string.settings_section_privacy, Icons.Rounded.Fingerprint, TileTone.Rose, 1),
    SHORTCUTS(R.string.settings_section_shortcuts, Icons.Rounded.Widgets, TileTone.Sky, MORE_GROUP),
    SUPPORT(R.string.settings_section_support, Icons.Rounded.Feedback, TileTone.Coral, MORE_GROUP),
    ABOUT(R.string.settings_section_about, Icons.Rounded.Info, TileTone.Slate, MORE_GROUP)
}

/**
 * The version as people see it in Settings and About: without the "-debug" a debug build adds (owner, 2026-11-19).
 * Support emails, crash reports and diagnostics keep the full name and the build type.
 */
internal val DISPLAY_VERSION: String = BuildConfig.VERSION_NAME.removeSuffix("-debug")

/** The main page's last group: shortcuts, support and About. */
private const val MORE_GROUP = 2

/** The name over each group on the main page (2026-11-19): three named groups read faster than four unnamed ones. */
private val GROUP_HEADERS = listOf(R.string.settings_group_general, R.string.settings_group_data, R.string.settings_group_more)

/** What the main page shows besides the list of pages. */
internal class SettingsOverview(
    val documentCount: Int,
    val toolResultCount: Int = 0,
    val trashCount: Int,
    val trashRetentionDays: Int,
    val storageBytes: Long,
    val lastBackupAt: Long,
    val canPostNotifications: Boolean,
    /** Whether any notice on the Notifications page is switched on (the page summary says so when none is). */
    val anyNotificationOn: Boolean = true,
    /** PDFs from older versions that are far larger than needed; null when there are none. */
    val reclaimable: OversizedPdfs?,
    val busy: Boolean,
    val freeingUp: Boolean,
    /** What the Scanning page is set to, read back on its row. */
    val defaultScanMode: String = ScanMode.DOCUMENT.name,
    val pdfQuality: PdfQuality = PdfQuality.HIGH,
    val defaultOcrScript: OcrScript = OcrScript.LATIN,
    /** What the Appearance page is set to. */
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentPalette: AccentPalette = AccentPalette.INDIGO,
    /** Wallpaper colours in use (switched on and Android 12 or later): then no colour theme applies. */
    val wallpaperColours: Boolean = false,
    /** App lock and how soon it closes again, for the Privacy row. */
    val appLock: Boolean = false,
    val appLockAfter: LockAfter = LockAfter.DEFAULT,
    /** How many notices on the Notifications page are switched on, of [notificationKinds]. */
    val notificationsOn: Int = 0,
    val notificationKinds: Int = 4,
    /** The time used to judge whether the last backup is old; a parameter so tests can fix it. */
    val now: Long = System.currentTimeMillis()
)

/** A backup older than this, with documents to lose, turns the Backup row amber; the same 30 days as the reminder (CleanupWorker). */
internal const val BACKUP_STALE_AFTER_MS = 30L * 24 * 60 * 60 * 1000

/** Whether the Backup row should warn (O8): documents and either no backup or one older than [BACKUP_STALE_AFTER_MS]. */
internal fun backupIsStale(lastBackupAt: Long, documentCount: Int, now: Long): Boolean =
    documentCount > 0 && (lastBackupAt <= 0L || now - lastBackupAt > BACKUP_STALE_AFTER_MS)

/** The calm first page: the library on one row, then the pages in groups (the last, More, ends with Share ScanPro), then the version. */
@Composable
internal fun SettingsMainPage(
    overview: SettingsOverview,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenFiles: () -> Unit,
    onFreeUpSpace: () -> Unit,
    onDismissFreeSpace: () -> Unit,
    onOpenRecycleBin: () -> Unit = {}
) = SettingsPageColumn {
    LibraryCard(overview, onOpenFiles, onFreeUpSpace, onDismissFreeSpace, onOpenStorage = { onOpenPage(SettingsPage.BACKUP) }, onOpenRecycleBin = onOpenRecycleBin)
    SettingsPage.entries.groupBy { it.group }.forEach { (group, pages) ->
        SettingsGroup(header = GROUP_HEADERS.getOrNull(group)?.let { stringResource(it) }) {
            pages.forEach { page ->
                // O8: an old (or missing) backup turns the Backup tile amber, an existing tone, no new colour.
                val stale = page == SettingsPage.BACKUP && backupIsStale(overview.lastBackupAt, overview.documentCount, overview.now)
                SettingsRow(
                    title = stringResource(page.title),
                    icon = page.icon,
                    tone = if (stale) TileTone.Amber else page.tone,
                    summary = pageSummary(page, overview),
                    // One line on every row, so the rows are one height; a long state is cut with "…" (D3).
                    summaryMaxLines = 1,
                    trailing = { Chevron() },
                    onClick = { onOpenPage(page) }
                )
            }
        }
    }
    AboutFooter()
}

/** A page's current state in one short line (U6). The version is not here: it is in the footer, once (D4). */
@Composable
private fun pageSummary(page: SettingsPage, overview: SettingsOverview): String = when (page) {
    SettingsPage.BACKUP -> if (overview.lastBackupAt > 0L) backupStatusText(overview.lastBackupAt)
        else if (overview.documentCount > 0 || overview.toolResultCount > 0) stringResource(R.string.settings_ux3_backup_none_short)
        else stringResource(R.string.settings_ux3_backup_nothing_yet)
    SettingsPage.RECYCLE_BIN -> stringResource(
        R.string.settings_recycle_bin_summary,
        recycleBinCountText(overview.trashCount),
        pluralStringResource(R.plurals.settings_trash_retention_days, overview.trashRetentionDays, overview.trashRetentionDays)
    )
    SettingsPage.NOTIFICATIONS -> when {
        !overview.canPostNotifications -> stringResource(R.string.settings_notifications_off_title)
        overview.notificationsOn == 0 -> stringResource(R.string.settings_notifications_all_off)
        overview.notificationsOn >= overview.notificationKinds -> stringResource(R.string.settings_ux3_notifications_all_on)
        else -> stringResource(R.string.settings_ux3_notifications_on, overview.notificationsOn, overview.notificationKinds)
    }
    SettingsPage.SCANNING -> scanningSummary(overview.defaultScanMode, overview.pdfQuality, overview.defaultOcrScript)
    SettingsPage.APPEARANCE -> appearanceSummary(overview)
    SettingsPage.LANGUAGE_PACKS -> stringResource(R.string.packs_summary)
    SettingsPage.PRIVACY -> privacySummary(overview)
    SettingsPage.SHORTCUTS -> stringResource(R.string.settings_ux3_shortcuts_summary)
    SettingsPage.SUPPORT -> stringResource(R.string.settings_ux3_support_summary)
    SettingsPage.ABOUT -> stringResource(R.string.settings_ux3_about_summary)
}

/**
 * "Document · Balanced quality": what the Scanning page is set to. The text recognition script is added only when it is
 * not the default, since "Latin" means little to most people (D2).
 */
@Composable
private fun scanningSummary(scanMode: String, quality: PdfQuality, script: OcrScript): String {
    val mode = ScanMode.entries.firstOrNull { it.name == scanMode }?.let { stringResource(it.cameraMode.labelRes) }
        ?: if (scanMode == ScanProDestinations.CAMERA_QR) stringResource(R.string.scan_qr_code) else stringResource(ScanMode.DOCUMENT.labelRes)
    val parts = listOf(mode, stringResource(R.string.settings_ux3_quality_summary, stringResource(quality.labelRes)))
    return (if (script == OcrScript.LATIN) parts else parts + stringResource(script.labelRes)).joinToString(" · ")
}

/** "Light · Indigo · English": theme, colour theme (or wallpaper colours) and app language. */
@Composable
private fun appearanceSummary(overview: SettingsOverview): String {
    val context = LocalContext.current
    val language = remember(context) {
        val tag = AppLocale.current(context) ?: AppLocale.suggested()
        AppLocale.SUPPORTED.firstOrNull { it.first == tag }?.second
    }
    val colours = if (overview.wallpaperColours) stringResource(R.string.settings_dynamic_color_title) else stringResource(overview.accentPalette.labelRes)
    return listOfNotNull(stringResource(overview.themeMode.labelRes), colours, language).joinToString(" · ")
}

@Composable
internal fun privacySummary(overview: SettingsOverview): String = when {
    !overview.appLock -> stringResource(R.string.settings_ux3_app_lock_off)
    overview.appLockAfter == LockAfter.IMMEDIATELY -> stringResource(R.string.settings_ux3_lock_summary_immediately)
    else -> stringResource(R.string.settings_ux3_lock_summary_after, stringResource(overview.appLockAfter.labelRes))
}

/** The library on one row (it opens Files), with the "free up space" offer under it when there is one. */
@Composable
private fun LibraryCard(
    overview: SettingsOverview, onOpenFiles: () -> Unit, onFreeUpSpace: () -> Unit, onDismissFreeSpace: () -> Unit,
    onOpenStorage: () -> Unit = {}, onOpenRecycleBin: () -> Unit = {}
) {
    val context = LocalContext.current
    SettingsGroup {
        SettingsRow(
            title = stringResource(R.string.settings_library_title),
            icon = Icons.Rounded.Storage,
            tone = TileTone.Indigo,
            trailing = { Chevron() },
            onClick = onOpenFiles
        )
        // The library in three figures (2026-11-19); it was one line of small text under the title. With very large text
        // (150 % and up) the three cards no longer fit side by side ("48" lost its "MB", labels broke mid-word), so they
        // are stacked, each one line wide (design review 2026-12-16).
        // Each figure opens its own page (UX audit 2026-12-19, item 19): the cards looked like buttons and did nothing.
        val stats = listOf(
            Triple(overview.documentCount.toString(), stringResource(R.string.settings_stat_documents), onOpenFiles),
            Triple(formatBytes(context, overview.storageBytes), stringResource(R.string.settings_stat_storage), onOpenStorage),
            Triple(overview.trashCount.toString(), stringResource(R.string.settings_stat_recycle_bin), onOpenRecycleBin)
        )
        if (LocalDensity.current.fontScale >= STACKED_STATS_FONT_SCALE) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                stats.forEach { (value, label, open) -> LibraryStat(value, label, Modifier.fillMaxWidth(), stacked = true, onClick = open) }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                stats.forEach { (value, label, open) -> LibraryStat(value, label, Modifier.weight(1f).fillMaxHeight(), onClick = open) }
            }
        }
        val reclaimable = overview.reclaimable
        // Scans from older versions were saved as lossless PDFs, many times larger than they need to be.
        if (reclaimable != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            ) {
                Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 14.dp)) {
                    // A close button (48 dp touch target): not everyone wants this, and it should not nag.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.settings_free_space_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissFreeSpace, enabled = !overview.freeingUp) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_close))
                        }
                    }
                    Text(
                        stringResource(R.string.settings_free_space_subtitle, formatBytes(context, reclaimable.estimatedBytes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = onFreeUpSpace, enabled = !overview.busy, modifier = Modifier.align(Alignment.End).padding(end = 10.dp)) {
                        if (overview.freeingUp) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_free_space_running))
                        } else {
                            Text(stringResource(R.string.settings_free_space_action))
                        }
                    }
                }
            }
        }
    }
}

/** Font scale from which the three library figures are stacked instead of side by side. */
internal const val STACKED_STATS_FONT_SCALE = 1.5f

/** One of the three library figures on the main page (tests tap them). */
internal const val SETTINGS_STAT_TAG = "settings_stat"

/** One figure about the library and what it counts. The pair is read out as one phrase. */
@Composable
private fun LibraryStat(value: String, label: String, modifier: Modifier = Modifier, stacked: Boolean = false, onClick: () -> Unit = {}) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // Never under a 48 dp target.
        modifier = modifier.heightIn(min = 48.dp).testTag(SETTINGS_STAT_TAG).semantics(mergeDescendants = true) { role = Role.Button }
    ) {
        if (stacked) {
            // Figure and label on one line, wrapping as a whole rather than cutting the unit off the figure.
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Surface
        }
        // Figure over label, centred in the card both ways (owner, 2026-12-17): the pair used to sit in the top-left
        // corner with a reserved second label line leaving an empty band under it. The cards still share one height
        // (the row's IntrinsicSize.Max), so a label that wraps keeps the three in line.
        Column(
            Modifier
                .fillMaxHeight()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Brand sign-off at the end of the main page. */
@Composable
private fun AboutFooter() {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BrandMark(size = 32.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.core_recommend_app_subject) + " · " + stringResource(R.string.settings_version, DISPLAY_VERSION),
            // Body type with its normal letter spacing (D4): the label style's wider tracking set it apart from every other line.
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            stringResource(R.string.settings_footer_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}
