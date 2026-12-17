package com.example.scanpro.feature.settings

import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.core.launchPreferenceWrite
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.cameraMode
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.ocr.OcrLanguageTiers
import com.example.scanpro.ocr.OcrTier
import com.example.scanpro.model.CAMERA_SCAN_MODES
import com.example.scanpro.core.util.googlePlayServicesAvailable

/** Scanning: how the camera starts, how scans are saved, and (under Advanced) the name pattern. */
@Composable
internal fun ScanningPage(
    scannerEngine: ScannerEngine = ScannerEngine.SCANPRO_NATIVE,
    onScannerEngineChange: (ScannerEngine) -> Unit = {},
    /** Google ML Kit AI Scanner can run on this phone (Google Play services is there). */
    mlKitAvailable: Boolean = true,
    defaultScanMode: String,
    onDefaultScanModeChange: (String) -> Unit,
    defaultFilter: PageFilter?,
    onDefaultFilterChange: (PageFilter?) -> Unit,
    reviewMode: ReviewMode,
    onReviewModeChange: (ReviewMode) -> Unit,
    pdfQuality: PdfQuality,
    onPdfQualityChange: (PdfQuality) -> Unit,
    autoTitle: Boolean,
    onAutoTitleChange: (Boolean) -> Unit,
    namePattern: String,
    onNamePatternChange: (String) -> Unit,
    defaultOcrScript: OcrScript,
    onDefaultOcrScriptChange: (OcrScript) -> Unit,
    /** Measured quality tier per language (R168); null shows no label. Empty until a phone run is recorded. */
    ocrTierOf: (OcrScript) -> OcrTier? = OcrLanguageTiers::tierOf
) = SettingsPageColumn {
    SettingsGroup(header = stringResource(R.string.settings_group_camera)) {
        // Scanner engine: Google AI ML Kit or Native OpenCV Camera
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_scanner_engine_title),
            icon = Icons.Rounded.AutoAwesome,
            options = ScannerEngine.entries,
            selected = scannerEngine,
            onSelect = onScannerEngineChange,
            explanation = stringResource(R.string.settings_scanner_engine_subtitle),
            // Without Google Play services ML Kit cannot run: it stays visible but cannot be picked, with the reason (T54-02).
            disabledOptions = if (mlKitAvailable) emptySet() else setOf(ScannerEngine.GOOGLE_ML_KIT),
            disabledReason = stringResource(R.string.settings_scanner_engine_mlkit_unavailable)
        ) { stringResource(it.labelRes) }

        // Camera start mode: every mode in the camera's strip, QR code last.
        val qrLabel = stringResource(R.string.scan_qr_code)
        SettingsMenuRow(
            title = stringResource(R.string.settings_default_mode_title),
            icon = Icons.Rounded.CameraAlt,
            options = CAMERA_SCAN_MODES.map { it.name } + ScanProDestinations.CAMERA_QR,
            // F513: a Receipt or Whiteboard default saved before reads as Document, the mode the camera opens in.
            selected = if (defaultScanMode == ScanProDestinations.CAMERA_QR) ScanProDestinations.CAMERA_QR else
                (ScanMode.entries.firstOrNull { it.name == defaultScanMode }?.cameraMode ?: ScanMode.DOCUMENT).name,
            onSelect = onDefaultScanModeChange
        ) { name -> if (name == ScanProDestinations.CAMERA_QR) qrLabel else stringResource(ScanMode.valueOf(name).labelRes) }
        // Starting filter: "Automatic" keeps each mode's own (Auto Clean, Whiteboard, Original for ID cards).
        val automatic = stringResource(R.string.settings_default_filter_automatic)
        SettingsMenuRow(
            title = stringResource(R.string.settings_default_filter_title),
            icon = Icons.Rounded.AutoFixHigh,
            options = listOf<PageFilter?>(null) + PageFilter.entries,
            selected = defaultFilter,
            onSelect = onDefaultFilterChange
        ) { filter -> filter?.let { stringResource(it.labelRes) } ?: automatic }
        // Auto-enhance for new pages (T50). Read and written here, from the settings store itself.
        EnhanceNewPagesRow()
        // Fast save (R26): Done in the camera saves straight away unless a page needs a look.
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_review_mode_title),
            icon = Icons.Rounded.Checklist,
            options = ReviewMode.entries,
            selected = reviewMode,
            onSelect = onReviewModeChange,
            explanation = stringResource(R.string.settings_review_mode_subtitle)
        ) { stringResource(it.labelRes) }
    }

    SettingsGroup(header = stringResource(R.string.settings_group_saving)) {
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_pdf_quality_title),
            icon = Icons.Rounded.PictureAsPdf,
            options = PdfQuality.entries,
            selected = pdfQuality,
            onSelect = onPdfQualityChange,
            explanation = stringResource(R.string.settings_pdf_quality_body)
        ) { stringResource(it.labelRes) }
        SettingsSwitchRow(
            title = stringResource(R.string.settings_smart_titles_title),
            icon = Icons.Rounded.Title,
            summary = stringResource(R.string.settings_smart_titles_body),
            checked = autoTitle,
            onCheckedChange = onAutoTitleChange
        )
        SettingsMenuRow(
            title = stringResource(R.string.settings_ocr_language_title),
            icon = Icons.Rounded.Translate,
            options = OcrScript.entries,
            selected = defaultOcrScript,
            onSelect = onDefaultOcrScriptChange,
            summary = stringResource(R.string.settings_ocr_language_subtitle, stringResource(defaultOcrScript.labelRes))
        ) { ocrScriptLabel(it, ocrTierOf(it)) }
        // Which scripts there are, and which are missing (ML Kit has no model for them): said here so nobody picks Latin
        // for a Tamil page and wonders why nothing is found.
        Text(
            stringResource(R.string.settings_ocr_scripts_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
        )
    }

    SettingsGroup(header = stringResource(R.string.settings_group_advanced)) {
        // Name pattern (R34): tokens {text} {mode} {date} {time}; blank keeps the automatic name. The summary
        // shows the name a scan would get, not the braces.
        var patternOpen by rememberSaveable { mutableStateOf(false) }
        val sample = rememberNamePatternSample()
        SettingsRow(
            title = stringResource(R.string.settings_name_pattern_title),
            icon = Icons.Rounded.DriveFileRenameOutline,
            summary = if (namePattern.isBlank()) stringResource(R.string.settings_default_filter_automatic)
                else stringResource(R.string.name_pattern_example, sample.name(namePattern)),
            summaryMaxLines = 1,
            onClick = { patternOpen = true }
        )
        if (patternOpen) {
            NamePatternDialog(initial = namePattern, onDismiss = { patternOpen = false }) {
                onNamePatternChange(it); patternOpen = false
            }
        }
    }
}

/** Whether Google ML Kit AI Scanner can run on this phone (Google Play services present); worked out once per screen. */
@Composable
internal fun rememberMlKitAvailable(): Boolean {
    val context = LocalContext.current
    return remember { googlePlayServicesAvailable(context) }
}

/**
 * "Enhance photos automatically" (T50): whether new pages start with auto-enhance on (light, shadows and colour casts
 * evened out under every filter except Original). Each page keeps its own switch, so this changes no saved page.
 */
@Composable
internal fun EnhanceNewPagesRow(store: SettingsStore? = null) {
    val context = LocalContext.current
    val settings = store ?: remember(context) { SettingsStore(context.applicationContext) }
    val enhance by settings.enhanceNewPages.collectAsStateWithLifecycle(initialValue = true)
    val scope = rememberCoroutineScope()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_enhance_title),
        icon = Icons.Rounded.WbSunny,
        summary = stringResource(R.string.settings_enhance_body),
        checked = enhance,
        onCheckedChange = { on -> scope.launchPreferenceWrite { settings.setEnhanceNewPages(on) } }
    )
}

/** A language name in the OCR picker, followed by its measured tier when there is one ("Latin · Experimental"). */
@Composable
internal fun ocrScriptLabel(script: OcrScript, tier: OcrTier?): String {
    val name = stringResource(script.labelRes)
    return if (tier == null) name else stringResource(R.string.ocr_script_with_tier, name, stringResource(tier.labelRes))
}
