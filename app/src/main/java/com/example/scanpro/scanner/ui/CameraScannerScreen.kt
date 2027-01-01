package com.example.scanpro.scanner.ui

import androidx.compose.ui.layout.layout
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.GestureHand
import com.example.scanpro.core.designsystem.HintTimeout
import com.example.scanpro.core.designsystem.HintLabel
import com.example.scanpro.googlePagesReviewMode
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.data.prefs.ScannerPrefs

import com.example.scanpro.scanner.cameraOffersGoogleScanner
import com.example.scanpro.scanner.backWaitsForIncomingCopy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.scanner.FolderSuggestion
import com.example.scanpro.scanner.GoogleReviewRequest
import com.example.scanpro.scanner.GoogleReviewResult
import com.example.scanpro.scanner.googlePagesSettling
import com.example.scanpro.scanner.reviewReopensGoogleScanner
import com.example.scanpro.scanner.reviewBackOpensCamera
import com.example.scanpro.scanner.reviewedScanName
import com.example.scanpro.scanner.BarcodeFrameAnalyzer
import com.example.scanpro.scanner.qrPictureFailureMessage
import com.example.scanpro.scanner.qrReaderProblem
import com.example.scanpro.scanner.CameraErrorRecovery
import com.example.scanpro.scanner.CameraReopen
import com.example.scanpro.scanner.CameraSetup
import com.example.scanpro.scanner.CaptureSizes
import com.example.scanpro.scanner.DarkRoomExposure
import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.DocumentMlRuntime
import com.example.scanpro.scanner.FastSave
import com.example.scanpro.scanner.FrameCodes
import com.example.scanpro.scanner.Guidance
import com.example.scanpro.scanner.GuidanceHold
import com.example.scanpro.scanner.HardwareShutter
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.feature.idshare.IdPreviewDialog
import com.example.scanpro.feature.idshare.IdPreviewState
import com.example.scanpro.core.ui.CropEditorDialog
import com.example.scanpro.scanner.CardInGuide
import com.example.scanpro.scanner.IdCardOutline
import com.example.scanpro.scanner.idGuideAllowsCapture
import androidx.compose.runtime.rememberUpdatedState
import com.example.scanpro.scanner.IdGuideSpec
import com.example.scanpro.scanner.OpenCvDocumentAnalyzer
import com.example.scanpro.scanner.OpenCvScanProcessor
import com.example.scanpro.scanner.OutlineTracker
import com.example.scanpro.scanner.OverlayMapping
import com.example.scanpro.scanner.PageInspector
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.PageQuality
import com.example.scanpro.scanner.PreShutterFocus
import com.example.scanpro.scanner.AutoCountdown
import com.example.scanpro.scanner.RegionalShutterSound
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.isSessionId
import com.example.scanpro.scanner.EdgeDirection
import com.example.scanpro.scanner.edgeDirection
import com.example.scanpro.scanner.idSideCrops
import com.example.scanpro.scanner.idSidePhotoNow
import com.example.scanpro.scanner.idSidePhotos
import com.example.scanpro.scanner.idSidesOnFile
import com.example.scanpro.scanner.restoreIdSidesDroppingComposite
import com.example.scanpro.scanner.sessionPhotos
import com.example.scanpro.scanner.ScanImagePage
import com.example.scanpro.scanner.exportScanJpegs
import com.example.scanpro.scanner.stashIdSides
import com.example.scanpro.scanner.writeIdSideCrops
import com.example.scanpro.scanner.sessionRemovedPhotos
import com.example.scanpro.scanner.writeSessionPageOrder
import com.example.scanpro.scanner.writeSessionRemovedPhotos
import com.example.scanpro.scanner.SESSION_REVIEW_WRITE_DELAY_MS
import com.example.scanpro.scanner.SessionReviewWriter
import com.example.scanpro.work.CacheCleaner
import com.example.scanpro.work.KeptScanStore
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.scanner.ScannedCode
import com.example.scanpro.scanner.SharpestOfBurst
import com.example.scanpro.scanner.ShutterTrace
import com.example.scanpro.scanner.StableHold
import com.example.scanpro.scanner.SwitchingAnalyzer
import com.example.scanpro.scanner.decodeQuad
import com.example.scanpro.scanner.encodeQuads
import com.example.scanpro.scanner.focusBeforeShutter
import com.example.scanpro.scanner.followDisplayRotation
import com.example.scanpro.scanner.photoSharpness
import com.example.scanpro.scanner.proposedCurve
import com.example.scanpro.scanner.ShotTimedOut
import com.example.scanpro.scanner.shootInto
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.Check
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.core.ui.launchOrExplain
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import kotlinx.coroutines.flow.update
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.util.PlayServicesState
import com.example.scanpro.core.util.findActivity
import com.example.scanpro.core.util.googlePlayServicesState
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.CAMERA_SCAN_MODES
import com.example.scanpro.model.cameraMode
import com.example.scanpro.model.defaultFilter
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.camera.core.CameraState
import androidx.camera.core.UseCase
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextAlign
import androidx.core.app.ActivityCompat
import androidx.exifinterface.media.ExifInterface
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Observer
import com.example.scanpro.core.designsystem.bookHalfLetters
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.renderSampleScanBitmap
import com.example.scanpro.core.designsystem.sidePanelFits
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.TrashClock
import com.example.scanpro.feature.qr.QrScanViewModel
import com.example.scanpro.imaging.BookSpread
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.navigation.CameraEnterDuration
import com.example.scanpro.scanner.BookGutter
import com.example.scanpro.scanner.BookSpreadStore
import com.example.scanpro.scanner.ShutterSteadyWait
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.atan2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable

/** How the live preview helps: Auto captures by itself, Manual only outlines the page, No detect does neither. */
internal const val AUTO_HINT_SEEN = "auto_hint_seen"

/**
 * The detect mode the camera opens in (U1): a valid [saved] choice always wins, so everyone who has already used the
 * camera keeps theirs. With none, a new install opens in Auto (it captures by itself, which a first scan wants), and so
 * does a phone with a screen reader on ([touchExploration]: finding the shutter by touch is the hard part). An update
 * from a version that never saved a choice keeps Manual, its earlier default. [known] is every mode's name.
 */
internal fun initialDetectMode(saved: String?, freshInstall: Boolean, known: List<String>, touchExploration: Boolean = false): String =
    saved?.takeIf { it in known } ?: if (freshInstall || touchExploration) "AUTO" else "MANUAL"

/** High-resolution (HD) capture is enabled by default unless the user has explicitly turned it off. */
internal fun initialHdCapture(saved: Boolean?): Boolean = saved ?: true

/**
 * The guidance line while Auto holds a page: the one-time explanation until the first automatic capture, then the
 * short "Hold… capturing"; null (the live framing guidance) otherwise, including in Manual. F1044: a page that is fine but
 * still moving asks to be held ([liveHint] would say "Ready", and nothing happened while the person waited for the photo).
 */
internal fun autoGuidanceRes(found: Boolean, autoCaptureActive: Boolean, firstTimeHint: Boolean, liveHint: Int = 0): Int? = when {
    !autoCaptureActive -> null
    !found -> if (liveHint == R.string.scan_guidance_ready) R.string.scan_guidance_page_found else null
    firstTimeHint -> R.string.scan_guidance_auto_first
    else -> R.string.scan_guidance_hold_capturing
}

/**
 * Whether the hint pill (glare, too dark, hold steady, ready) is drawn: in every mode that looks for an outline, ID card
 * and passport included, where a laminated card or a glossy data page is what glare spoils most. Not over a status message,
 * in QR mode, or with edge detection off (there is no outline to talk about). The "image is blurry" hint stays off
 * everywhere ([showsLiveGuidance]).
 */
internal fun hintPillShown(barcodeMode: Boolean, hasStatus: Boolean, detectMode: DetectMode): Boolean =
    !barcodeMode && !hasStatus && detectMode != DetectMode.NO_DETECT

/**
 * Whether the Done button works. ID card and One side / Both sides wait for the full set (both sides, or the one card);
 * a passport can be finished after any page, since only the first page is required and "Add page" is up to four.
 */
internal fun doneEnabledInIdMode(mode: ScanMode, idKind: IdCardKind, pageCount: Int, pageLimit: Int): Boolean =
    mode != ScanMode.ID_CARD || pageCount == pageLimit || (idKind == IdCardKind.PASSPORT && pageCount > 0)

/**
 * Whether the live hint shows [guidance] (F644): every hint but the blur one. The owner asked for the "image is blurry"
 * message to go while scanning (2026-12-16). Blur still holds auto-capture back and is still checked on the captured page.
 */
internal fun showsLiveGuidance(guidance: Guidance): Boolean = guidance != Guidance.HOLD_STEADY

/**
 * The hint to show for [guidance], given the one shown now ([shownRes]); null keeps it. The blur hint is never shown
 * ([showsLiveGuidance]), and a blurry frame keeps the hint as it was, except "Point the camera at a document" (or "Too
 * dark"): a page is outlined, so that hint is wrong, and it stayed on screen for as long as the page read as blurred
 * (phone test, 2026-12-17). It becomes "Page found · hold still" instead; the detector gives the blur verdict only to an
 * outline with something on it that speaks for a page ([PageVerdict]), so a door never gets that hint.
 */
internal fun liveHintRes(guidance: Guidance, shownRes: Int): Int? = when {
    showsLiveGuidance(guidance) -> guidance.labelRes
    shownRes == Guidance.POINT_AT_DOCUMENT.labelRes || shownRes == Guidance.MORE_LIGHT.labelRes ||
        shownRes == Guidance.UNSURE_PAGE.labelRes -> R.string.scan_guidance_page_found
    else -> null
}

/** Installed and never updated since: the first install time is the last update time. */
internal fun isFreshInstall(context: Context): Boolean = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    info.firstInstallTime == info.lastUpdateTime
}.getOrDefault(false)

/** A screen reader (TalkBack) is on: the phone is explored by touch. */
internal fun isTouchExplorationOn(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true
}.getOrDefault(false)

internal enum class DetectMode(@StringRes val label: Int) { AUTO(R.string.scan_detect_auto), MANUAL(R.string.scan_detect_manual), NO_DETECT(R.string.scan_detect_no_detect) }

private var oldSessionsCleaned = false

@Composable
fun CameraScannerScreen(
    /** Mode to open in: a [ScanMode] name, "QR", or empty for the usual document mode. */
    initialMode: String = "",
    /**
     * Photos another app sent to ScanPro (share, "Open with"; F482): copied in like gallery picks and shown in the
     * review at once, so they can be cropped, filtered, reordered and named before they are saved. Empty for a scan.
     */
    incomingPhotos: List<Uri> = emptyList(),
    /**
     * [incomingPhotos] are pages the Google AI Scanner returned (owner's decision, 2026-12-16): they keep its crop and
     * follow "Check pages before saving" like camera pages (Always opens the review; When needed checks them first).
     */
    incomingFromGoogle: Boolean = false,
    /** Filter new scans start with, from Settings; null keeps each mode's own. */
    defaultFilter: PageFilter? = null,
    /** Check pages before saving (Settings, R26): ALWAYS opens the review on Done; the others save at once when nothing needs a look. */
    reviewMode: ReviewMode = ReviewMode.ALWAYS,
    /** Position of the saved page this session replaces; the session then takes exactly one photo. */
    retakeOfPage: Int? = null,
    onClose: () -> Unit,
    /**
     * Pages, mode, outlines, filters, slider adjustments, then the name typed on the review screen (null: automatic) and
     * the folder chosen there (null: none).
     */
    // The last value is the device folder the pages were also written to as pictures ("Images (JPG)"; blank when the
    // folder has no name of its own), or null for a scan saved as a PDF only.
    onComplete: (List<Uri>, ScanMode, List<CropQuad>, List<PageFilter>, List<PageAdjustments?>, String?, String?, String?) -> Unit,
    /** Existing folders a new scan can be saved into (locked ones left out). */
    folders: List<String> = emptyList(),
    /**
     * The automatic name the scan would get if it were saved now, read from its first page (the photo, its outline, the
     * mode); the review's Name row shows it so it can be seen and changed before saving. Null, or a null answer, leaves
     * the row on "Automatic".
     */
    suggestName: (suspend (Uri, CropQuad, ScanMode) -> String?)? = null,
    /** The folder Files was showing when the scan started (Genius Scan scans into the open folder); blank for none. */
    initialFolder: String = "",
    /** Adding pages to a saved document: no Name or Folder, the pages join that document. */
    appending: Boolean = false,
    /** QR mode's history button; null hides it. */
    onOpenQrHistory: (() -> Unit)? = null,
    /** QR mode's "Create a QR code" button; null hides it. */
    onOpenQrGenerator: (() -> Unit)? = null,
    onFallbackScanner: () -> Unit,
    /** A scan never saved, picked from "Unsaved scans" (Continue) or restored by Undo: its pages are in this session folder. */
    resumeSessionId: String? = null,
    /**
     * "Discard" in the quit dialog for a new scan: the screen closes and this is told the session and its page count; the
     * pages stay on disk until the caller deletes them (it offers Undo for a few seconds). Null: they are deleted at once.
     */
    onDiscardForUndo: ((sessionId: String, pages: Int) -> Unit)? = null,
    /**
     * Add page and Retake on the review of Google pages open Google's scanner again instead of the ScanAnyTime camera
     * (owner's decision, 2026-12-17). Null: the camera is used, as for every other scan.
     */
    onGoogleScanForReview: ((GoogleReviewRequest) -> Unit)? = null,
    /** What Google's scanner returned for [onGoogleScanForReview]; the review takes it and reports it through [onGoogleReviewResultTaken]. */
    googleReviewResult: GoogleReviewResult? = null,
    onGoogleReviewResultTaken: (GoogleReviewResult) -> Unit = {},
    /**
     * False when the camera was opened for Add page, Retake, a tool or photos another app sent: its Google AI buttons are
     * left out then, since the Google AI Scanner can only save a new document (see [cameraOffersGoogleScanner]).
     */
    offerGoogleScanner: Boolean = true,
    qrScans: QrScanViewModel = hiltViewModel(),
    /** W5-B: where earlier scans went, to suggest an existing folder for a new one. */
    folderSuggestions: FolderSuggestionViewModel = hiltViewModel(),
    /** Tests: whether the compatibility scanner can run, instead of asking Google Play services (T51, T52). */
    compatScannerAvailable: Boolean? = null
) {
    val context = LocalContext.current
    val settingsStore = remember(context) { SettingsStore(context.applicationContext) }
    // What a new page starts from: untouched (the Enhance pass was removed, owner 2026-12-18).
    val newPageAdjustments = PageAdjustments.DEFAULT
    // The compatibility scanner needs Google Play services: on phones without them (Huawei, some other makers) its
    // buttons are hidden rather than offering a scanner that can only say it is missing (T51 finding, T52).
    // Out of date, turned off or being updated they are there all the same, and the button offers to put that right (F1039).
    // Asked again on coming back to the app: they may have been updated meanwhile.
    var playServices by remember(context) { mutableStateOf(googlePlayServicesState(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(context) { playServices = googlePlayServicesState(context); onPauseOrDispose {} }
    val showCompatScanner = compatScannerAvailable ?: (playServices != PlayServicesState.MISSING)
    // The Play build reads QR codes through Play services: without them (Huawei, many China-market phones) the reader
    // never starts, and "still downloading" would wait forever. Say so instead (OEM row 1).
    // While they are being updated the reader is only late, so that case keeps the "still downloading" words.
    // Play services are asked once, but the update can finish while the camera is open: the reader answering ends both.
    var qrReaderAnswers by remember { mutableStateOf<Boolean?>(null) }
    val qrProblem = qrReaderProblem(
        bundled = com.example.scanpro.BuildConfig.BUNDLED_ML,
        playServices = if (compatScannerAvailable == true) PlayServicesState.READY else playServices,
        readerAnswers = qrReaderAnswers
    )
    val resources = LocalResources.current
    // Turned sideways the controls move into a panel on the right, so they don't cover most of a short screen.
    // A window too narrow for that (split screen) keeps them below, as when upright.
    val landscape = sidePanelFits()
    val sidePanelWidth = if (landscape) cameraSidePanelWidth() else 0.dp
    val panelClearance = if (landscape) sidePanelWidth + CAMERA_PANEL_GAP else 0.dp
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    // One decode and one detection per photo, shared by the crop outline and the quality notes.
    // Read when a photo is inspected: an ID card is small by nature, so in that mode a small outline is still the crop.
    val inspectingCards = remember { AtomicBoolean(false) }
    val inspector = remember(scope) {
        PageInspector(scope, inspect = { file ->
            // The same finder mode as the live preview, so the outline the user saw is the one that is cropped (T70).
            val cards = inspectingCards.get()
            OpenCvScanProcessor.inspect(file, if (cards) 0f else DocumentDetection.MIN_PAGE_AREA, if (cards) ScanMode.ID_CARD else ScanMode.DOCUMENT)
        })
    }
    val haptic = LocalHapticFeedback.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
            // The screen must not dim or lock while someone lines up a page.
            keepScreenOn = true
        }
    }

    // The viewfinder fades in when the first frame arrives (and out when the camera is released for the review), instead
    // of cutting from black to a picture.
    var previewStreaming by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner, previewView) {
        val observer = Observer<PreviewView.StreamState> { previewStreaming = it == PreviewView.StreamState.STREAMING }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose { previewView.previewStreamState.removeObserver(observer) }
    }
    val previewAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (previewStreaming) 1f else 0f,
        tween(MotionTokens.SMALL_MS),
        label = "previewAlpha"
    )

    var permissionGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    // After a refusal with "don't ask again", the system dialog no longer appears; the panel then leads to Settings.
    // Kept in scanner_prefs so a permanent refusal is remembered on the next camera open, not only until it closes.
    var permissionRefused by remember {
        mutableStateOf(ScannerPrefs(context).getBoolean(CAMERA_PERM_ASKED_KEY, false))
    }
    var detection by remember { mutableStateOf<DocumentDetection?>(null) }
    var stable by remember { mutableStateOf(false) }
    // How close the page is to being steady enough to capture; fills the ring round the shutter.
    var steadiness by remember { mutableFloatStateOf(0f) }
    // The 3-2-1 before an automatic shot: 3, 2, 1, or 0 when none is running (see AutoCountdown).
    var countdownNumber by remember { mutableIntStateOf(0) }
    // The outline as drawn: it follows the detector with a little lag so it glides instead of jittering.
    var shownQuad by remember { mutableStateOf<CropQuad?>(null) }
    // Holds the outline over a missed frame, ignores a single stray one and damps trembling (2026-11-19).
    val outlineTracker = remember { OutlineTracker() }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var boundUseCases by remember { mutableStateOf<List<UseCase>>(emptyList()) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    // A camera problem the user has to act on (camera busy, disabled, failed to open); shown in every mode.
    var cameraError by remember { mutableStateOf<String?>(null) }
    val prefs = remember { ScannerPrefs(context) }
    // C3: the screen's UI state (capture and review flow, camera controls, modes) lives in a plain state holder; see CameraScannerState.
    // R332: the review edits kept in the folder of a scan picked up again, read once and only when a value below needs
    // them (a restored screen takes its own saved state instead).
    val resumedReview = remember(resumeSessionId) {
        lazy {
            val root = scannerSessionRoot(context)
            resumeSessionId?.takeIf { isSessionId(root, it) }?.let { KeptScanStore.reviewToResume(File(root, it)) }
        }
    }
    val scanState = rememberCameraScannerState(
        prefs, context,
        initialMode = resumedReview.value?.mode?.name ?: initialMode,
        initialFolder = resumedReview.value?.folder ?: initialFolder,
    )
    // flash-2: bumped each time the bound camera opens again (back from Home or the lock screen, or after another app
    // or the flashlight tile let go of it). CameraX turns the torch off when the camera closes, so the flash effect
    // below keys on this to light it again.
    var cameraOpenTick by remember { mutableIntStateOf(0) }
    val torchEnabled = FlashSupport.effectiveTorch(scanState.flashMode, scanState.hasFlash)
    val onLabel = stringResource(R.string.common_on)
    val offLabel = stringResource(R.string.common_off)
    val gridLabel = stringResource(R.string.scan_show_grid)
    val autoCapture = scanState.detectMode == DetectMode.AUTO
    var darkRoom by remember { mutableStateOf<DarkRoomExposure?>(null) }
    // T71: the last focus on the page before a shutter, and when the user last tapped to focus (that choice is kept).
    val lastShutterFocus = remember { arrayOfNulls<PreShutterFocus.Done>(1) }
    val lastTapFocusAt = remember { longArrayOf(Long.MIN_VALUE / 2) }
    // T54-16: a shutter click only where the law asks for one, and then one per page (no burst there).
    val shutterSound = remember { RegionalShutterSound() }
    DisposableEffect(shutterSound) { onDispose { shutterSound.release() } }
    // `status` holds short-lived feedback (captured, errors); live detection guidance is kept separately
    // so the per-frame analyser callback cannot overwrite it.
    var status by remember { mutableStateOf<String?>(null) }
    // The same for the review, which does not draw `status`: it shows this as its own message and then clears it.
    var reviewNotice by remember { mutableStateOf<String?>(null) }
    var liveGuidance by remember { mutableStateOf(resources.getString(R.string.scan_guidance_point_at_document)) }
    // Which hint [liveGuidance] holds, so a blurry frame can tell whether it still fits (liveHintRes).
    var liveHintShown by remember { mutableIntStateOf(R.string.scan_guidance_point_at_document) }
    val disposed = remember { AtomicBoolean(false) }
    var autoCaptureSignal by remember { mutableIntStateOf(0) }
    SideEffect { inspectingCards.set(scanState.scanMode == ScanMode.ID_CARD) }
    LaunchedEffect(Unit) { DocumentMlRuntime.warmUp(context) }
    val scanBothSides = scanState.idKind == IdCardKind.BOTH_SIDES
    LaunchedEffect(scanState.scanMode, scanState.idKind, permissionGranted) {
        // Not over the camera-permission card: two prompts at once. It shows once the camera is usable.
        if (!permissionGranted) return@LaunchedEffect
        scanState.offerIntro()
    }
    scanState.introMode?.let { name ->
        if (name == PASSPORT_INTRO) {
            ScanIntroDialog(ScanMode.ID_CARD, passport = true, onStart = { scanState.introMode = null })
        } else if (name == ID_ONE_SIDE_INTRO) {
            ScanIntroDialog(ScanMode.ID_CARD, oneSide = true, onStart = { scanState.introMode = null })
        }
        val mode = ScanMode.entries.firstOrNull { it.name == name }
        if (name == PASSPORT_INTRO || name == ID_ONE_SIDE_INTRO) Unit else if (mode == null) {
            scanState.introMode = null
        } else {
            ScanIntroDialog(
                mode,
                onTry = { scanState.tryIntroSample() },
                onStart = { scanState.introMode = null })
        }
    }
    // A page removed from the strip with a long press (R30): kept for a few seconds so Undo can put it back.
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    // D04: removals made before the newest one, still undoable one after another (newest last).
    val earlierDeletes = remember { RemovalStack<PendingDelete>() }
    // The "Page n removed" message that offers Undo. Undo is shown only beside that message (2026-11-18): it used to
    // appear beside any message while a removal was pending, so "Page 4 captured" offered to bring a page back.
    var undoStatus by remember { mutableStateOf<String?>(null) }
    val pages = rememberSaveable(
        saver = listSaver(save = { list -> list.map(Uri::toString) }, restore = { saved -> mutableStateListOf(*saved.map(Uri::parse).toTypedArray()) })
    ) {
        mutableStateListOf<Uri>().apply {
            // A scan picked up again: its photos, in the order they were taken (a restored screen takes its saved list instead).
            val root = scannerSessionRoot(context)
            if (resumeSessionId != null && isSessionId(root, resumeSessionId)) {
                addAll(sessionPhotos(File(root, resumeSessionId)).map(Uri::fromFile))
            }
        }
    }
    // The Google AI buttons: only for a plain new scan with nothing shot yet, as leaving the camera discards its pages.
    val offerCompat = cameraOffersGoogleScanner(showCompatScanner, scanHasTarget = !offerGoogleScanner, pagesShot = pages.size)
    // Each scanner session writes to its own folder, so closing one never deletes files another
    // session's import is still reading.
    val sessionId = rememberSaveable {
        resumeSessionId?.takeIf { isSessionId(scannerSessionRoot(context), it) } ?: UUID.randomUUID().toString()
    }
    val sessionDir = remember(sessionId) { File(scannerSessionRoot(context), sessionId) }
    // This screen holds the session while it exists, so "Unsaved scans" never lists a scan that is open (problem 8). It is
    // let go only when the files go (Discard, or the screen really closed) or are handed to Undo; once the scan is done the
    // hand-over holds it until the saving work has its marker.
    DisposableEffect(sessionId) {
        ScanSessionClaims.claim(sessionId, ScanSessionClaims.SCREEN)
        onDispose { }
    }
    // The page order is kept in the session folder, so a scan picked up again has its pages as they were arranged (a
    // photo's modified time changes with a rotation or a retake). Written off the main thread whenever the list changes.
    // A photo that left the list is noted as well: its file goes a little later, and must not come back as a page meanwhile.
    LaunchedEffect(sessionId) {
        val removed = LinkedHashSet<String>()
        withContext(Dispatchers.IO) {
            // The scan is worked on here from now on: an import that waited for it knows nothing of what changes (F886).
            if (!scanState.completed) KeptScanStore.takeOver(sessionDir, resumedReview.value)
            removed += sessionRemovedPhotos(sessionDir)
        }
        var before = emptyList<String>()
        snapshotFlow { pages.map { it.path?.let(::File)?.name.orEmpty() } }.collect { names ->
            val changed = removed.addAll(before - names.toSet()) or removed.removeAll(names.toSet())
            before = names
            withContext(Dispatchers.IO + NonCancellable) {
                if (changed) writeSessionRemovedPhotos(sessionDir, removed)
                writeSessionPageOrder(sessionDir, names)
            }
        }
    }
    // The review opened only because a page was flagged ("If needed"): its main button says "Save anyway (n)".
    var openedForFlagged by rememberSaveable { mutableStateOf(false) }
    // A scan picked up again opens on its pages (once; a screen turn keeps where it was).
    var resumeOpened by rememberSaveable { mutableStateOf(false) }
    val quads = rememberSaveable(
        saver = listSaver(
            save = { map -> encodeQuads(map) },
            restore = { saved -> mutableStateMapOf<String, CropQuad>().apply { saved.mapNotNull(::decodeQuad).forEach { (k, v) -> put(k, v) } } }
        )
    ) { mutableStateMapOf<String, CropQuad>().apply { putAll(resumedPageValues(pages, resumedReview.value) { it.quad }) } }
    // The look picked for each page on the review screen; pages without a choice use [sessionFilter].
    val filters = rememberSaveable(
        saver = listSaver(
            save = { map -> map.map { (k, v) -> "${v.name}|$k" } },
            restore = { saved ->
                mutableStateMapOf<String, PageFilter>().apply {
                    saved.forEach { entry ->
                        val filter = runCatching { PageFilter.valueOf(entry.substringBefore('|')) }.getOrNull()
                        if (filter != null) put(entry.substringAfter('|'), filter)
                    }
                }
            }
        )
    ) { mutableStateMapOf<String, PageFilter>().apply { putAll(resumedPageValues(pages, resumedReview.value) { it.filter }) } }
    // Brightness / contrast / saturation, the clean-ups and the enhance switch chosen on the review screen, per page
    // (keyed like filters). Saved across rotation and process death (see [encodeReviewAdjustments]).
    val adjustments = rememberSaveable(
        saver = listSaver(
            save = { map -> map.map { (k, v) -> encodeReviewAdjustments(k, v) } },
            restore = { saved ->
                mutableStateMapOf<String, PageAdjustments>().apply {
                    saved.forEach { entry -> decodeReviewAdjustments(entry)?.let { (k, v) -> put(k, v) } }
                }
            }
        )
    ) { mutableStateMapOf<String, PageAdjustments>().apply { putAll(resumedPageValues(pages, resumedReview.value) { it.adjustments }) } }
    // What the review should point out per page (blurred, glare, too dark), keyed like filters. Worked out in the
    // background for every page as it arrives (captures, retakes and gallery picks alike); not saved, it is simply
    // worked out again after a restart.
    val quality = remember { mutableStateMapOf<String, Set<PageIssue>>() }
    // The Google AI Scanner's pages in this session: cut out there already, so no outline is looked for in them.
    var googlePageKeys by rememberSaveable { mutableStateOf(resumedGooglePages(pages, resumedReview.value)) }
    LaunchedEffect(pages.toList()) {
        val keys = pages.map { it.toString() }.toSet()
        quality.keys.retainAll(keys)
        inspector.retain(pages.map { File(it.path.orEmpty()).absolutePath }.toSet())
        for (page in pages.toList()) {
            val key = page.toString()
            if (key in quality) continue
            // R177: no result is "not checked", never a clean page.
            val issues = inspector.of(File(page.path.orEmpty()))?.second ?: setOf(PageIssue.NOT_CHECKED)
            if (pages.contains(page)) quality[key] = if (key in googlePageKeys) PageQuality.forGooglePage(issues) else issues
        }
    }
    // Starts from the mode's usual look; the last filter picked becomes the default for the rest of the session.
    var sessionFilter by rememberSaveable { mutableStateOf(resumedReview.value?.sessionFilter) }
    // R332: the review edits are kept beside the page order, so a scan picked up again (Continue, Undo after Discard) or
    // saved with Save now keeps them. Written once the edits settle, off the main thread, one write at a time.
    LaunchedEffect(sessionId) {
        snapshotFlow {
            sessionReviewStateOf(
                pages.toList(), quads.toMap(), filters.toMap(), adjustments.toMap(), scanState,
                sessionFilter = sessionFilter,
                fallbackFilter = defaultFilter ?: scanState.scanMode.defaultFilter,
                fallbackAdjustments = newPageAdjustments,
                googlePageKeys = googlePageKeys,
            )
        }.collectLatest { state ->
            delay(SESSION_REVIEW_WRITE_DELAY_MS)
            SessionReviewWriter.write(sessionDir, state)
        }
    }
    // F530: Whiteboard is no longer a camera mode (F513), so a Document page that looks like a whiteboard starts on the
    // Whiteboard look. Only when nothing was chosen: no look picked for the page or the session, no default in Settings.
    // Checked once per page; a "no" or an unreadable photo leaves the usual look.
    val whiteboardChecked = remember { HashSet<String>() }
    // R3: keys of pages the app changes by itself while the review may be open; the review raises no Undo chip for them.
    val autoChanged = remember { mutableSetOf<String>() }
    LaunchedEffect(pages.toList()) {
        if (scanState.scanMode != ScanMode.DOCUMENT) return@LaunchedEffect
        for (page in pages.toList()) {
            val key = page.toString()
            if (!whiteboardChecked.add(key)) continue
            if (filters[key] != null || sessionFilter != null || defaultFilter != null) continue
            val file = File(page.path.orEmpty())
            val quad = quads[key] ?: inspector.of(file)?.first ?: continue
            // P6: a look suggestion, not on the way from the shutter to the review; it runs below the UI's priority so the
            // capture animation and the next shot keep the processor.
            val board = withContext(BackgroundWork.tools) { ImageProcessor.looksLikeWhiteboard(file, quad) }
            if (board && pages.contains(page) && filters[key] == null && sessionFilter == null) {
                autoChanged += key // R3: the review must not offer Undo for a change the app made itself
                filters[key] = PageFilter.WHITEBOARD
            }
        }
    }
    // Bumped when the user asks to retry camera opening after an error.
    var retryTrigger by remember { mutableIntStateOf(0) }
    // Photos the camera never answered in this scan (ShotTimedOut).
    val shotTimeouts = remember { intArrayOf(0) }
    // Steps down when this phone's camera refuses everything at once (F308, CameraSetup); starts where it last worked.
    var cameraSetup by remember { mutableStateOf(CameraSetup.working) }
    // Which setups have had their one retry after a stream error (R109).
    val errorRecovery = remember { CameraErrorRecovery() }
    // F1007: pages of the card being shot now. A card already put on its page is finished, so a next one can follow it.
    fun cardPages() = pages.filterNot(::isIdPage)
    val pageLimit = scanState.pageLimit(retakeOfPage, cardsDone = pages.count(::isIdPage))

    /** F1007: a new card begins: the composed page before it stays as it is and is not laid out again. */
    fun sealIdPage() {
        val done = scanState.idComposite ?: return
        val own = listOf(done) + separateIdPages(pages, pages.firstOrNull { it.toString() == done }, scanState.bookHalves, scanState.idSealed).map { it.toString() }
        scanState.idSealed = (scanState.idSealed + own).distinct()
        scanState.bookHalves = (scanState.bookHalves + done).distinct()
        scanState.idComposite = null
    }

    val retaking = scanState.isRetaking(pages.size)
    // Leaving: the detector stops at once, so its OpenCV work does not compete with the slide-out animation (the preview
    // keeps showing until the screen is gone; the camera itself is released when the screen leaves the composition).
    // Set when the user chooses to leave (Back, then Discard): only then are the session's files deleted (audit A1).
    val discardRequested = remember { AtomicBoolean(false) }
    // Discard with Undo: the pages stay on disk for the caller to delete (or bring back) after the Undo message.
    val discardDeferred = remember { AtomicBoolean(false) }
    val closeScreen = {
        discardRequested.set(true)
        scanState.overflowOpen = false
        (boundUseCases.firstOrNull { it is ImageAnalysis } as? ImageAnalysis)?.clearAnalyzer()
        onClose()
    }
    // The "Images (JPG)" pictures are being written: Back and Close wait for them, as they do on the review.
    var exportingImages by remember { mutableStateOf(false) }
    val requestClose = {
        when {
            exportingImages -> Unit
            retaking -> scanState.backToReviewFromRetake()
            pages.isNotEmpty() && !scanState.completed -> scanState.confirmQuit = true
            else -> closeScreen()
        }
    }
    BackHandler(enabled = pages.isNotEmpty() && !scanState.completed) { requestClose() }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
        permissionRefused = !it
        recordCameraPermissionResult(prefs.raw(), it)
    }

    /** Copies [uris] (gallery picks, or photos another app sent) into this session as pages. */
    suspend fun addPicks(uris: List<Uri>) {
        if (uris.isNotEmpty()) {
            val remaining = (pageLimit - pages.size).coerceAtLeast(0)
            run {
                // Copy picks into the session folder: the picker's read grant ends with the process,
                // so pages restored after process death would otherwise be unreadable.
                val made = Collections.synchronizedList(mutableListOf<PickResult>())
                val picks = try {
                    withContext(Dispatchers.IO) {
                        sessionDir.mkdirs()
                        // On a full phone the photos after the first that found no room would only fail as well.
                        for (uri in uris.take(remaining)) if (copyPick(context, uri, sessionDir).also { made += it } == PickResult.NoRoom) break
                        made.toList()
                    }
                } catch (cancelled: CancellationException) {
                    // The screen went while the copies were being made (the copying itself runs to the end). They would
                    // be lost, files and all: a screen turn hands them to the new screen, as late camera photos are;
                    // leaving the screen deletes them.
                    val copiedFiles = made.filterIsInstance<PickResult.Copied>().map { it.uri }
                    val rotating = (context as? Activity)?.isChangingConfigurations == true
                    if (rotating) {
                        lateCaptures.update { it + (sessionId to (it[sessionId].orEmpty() + copiedFiles.map(Uri::toString))) }
                    } else {
                        copiedFiles.forEach { uri -> uri.path?.let { File(it).delete() } }
                    }
                    throw cancelled
                }
                val allCopied = picks.filterIsInstance<PickResult.Copied>().map { it.uri }
                // Camera shots taken while copying count too: re-check the limit now and drop the extra copies.
                val room = (pageLimit - pages.size).coerceAtLeast(0)
                val copied = allCopied.take(room)
                allCopied.drop(room).forEach { uri -> uri.path?.let { File(it).delete() } }
                // Say what was left out instead of dropping it silently.
                skippedPicksMessage(
                    resources,
                    heic = picks.count { it == PickResult.Heic },
                    unreadable = picks.count { it == PickResult.Unreadable },
                    overLimit = uris.size - uris.take(remaining).size + (allCopied.size - copied.size),
                    limit = pageLimit,
                    noRoom = PickResult.NoRoom in picks
                )?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                if (copied.isNotEmpty() && scanState.scanMode == ScanMode.ID_CARD) sealIdPage()
                pages.addAll(copied)
                status = when {
                    scanState.scanMode == ScanMode.ID_CARD && scanBothSides && cardPages().size == 1 -> resources.getString(R.string.scan_status_front_ready)
                    scanState.scanMode == ScanMode.ID_CARD && scanState.idKind == IdCardKind.PASSPORT && pages.isNotEmpty() ->
                        resources.getString(R.string.scan_status_passport_saved, IdCardKind.PASSPORT_MAX_PAGES)
                    pages.isNotEmpty() -> resources.getQuantityString(R.plurals.scan_status_pages_ready, pages.size, pages.size)
                    else -> resources.getString(R.string.scan_status_select_document)
                }
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(com.example.scanpro.model.MAX_IMPORT_IMAGES)) { uris ->
        scope.launch { addPicks(uris) }
    }

    // Photos another app sent: copied in once (a screen turn keeps the pages, not the job), then straight to the review.
    // Until they are in, a plain progress screen stands in for the camera and its permission panel.
    var incomingTaken by rememberSaveable { mutableStateOf(false) }
    // Google's scanner has already cleaned its pages, so they start as Original (F647): the same
    // start the no-review path gives them in AppViewModel.importScan, so the page is not cleaned twice.
    fun startAsGooglePages(keys: List<String>) = keys.forEach { key ->
        filters[key] = com.example.scanpro.scanner.GOOGLE_PAGE_FILTER
        adjustments[key] = newPageAdjustments
        // A note worked out before the page was known to be Google's loses what does not apply to it.
        quality[key]?.let { quality[key] = PageQuality.forGooglePage(it) }
    }
    // Set once they are in with "When needed": the same check as the camera's Done runs (below, where it is defined).
    var googleCheckDue by rememberSaveable { mutableStateOf(false) }
    // From that moment until the review opens or the scan is handed on: a progress screen stands in, as while the pages
    // are copied. Before, the ScanAnyTime camera showed for that while, although the pages came from the Google scanner.
    var googleSettling by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scanState.reviewing) { if (scanState.reviewing) googleSettling = false }
    var importingIncoming by remember { mutableStateOf(incomingPhotos.isNotEmpty() && !incomingTaken) }
    // The copy takes a moment and then the review (or the check) shows, where Back asks before discarding.
    BackHandler(enabled = backWaitsForIncomingCopy(importingIncoming, incomingFromGoogle)) { }
    if (incomingPhotos.isNotEmpty()) {
        LaunchedEffect(Unit) {
            if (incomingTaken) return@LaunchedEffect
            incomingTaken = true
            try {
                addPicks(incomingPhotos)
            } finally {
                importingIncoming = false
            }
            if (pages.isNotEmpty() && incomingFromGoogle) {
                // The scanner's crop is the starting crop: the whole of each returned picture, not found again here.
                pages.forEach { quads[it.toString()] = CropQuad.DEFAULT }
                googlePageKeys = pages.map { it.toString() }
                startAsGooglePages(googlePageKeys)
                // Google has already checked, cropped and cleaned its pages, so they open the review only when a page
                // looks wrong, whatever "Check pages before saving" says for camera scans (owner, 2026-12-17).
                googleSettling = true
                googleCheckDue = true
            } else if (pages.isNotEmpty()) {
                scanState.openReviewAt(0)
            } else {
                // Nothing readable came (all HEIC or unreadable; the toast said why): nothing to review.
                onClose()
            }
        }
    }

    // Google's scanner opened again from the review (Add page, Retake): its pages join the scan in order, or replace the
    // page being retaken; the review stays where it was. Cancelling delivers nothing, so nothing changes.
    LaunchedEffect(googleReviewResult) {
        val result = googleReviewResult ?: return@LaunchedEffect
        onGoogleReviewResultTaken(result)
        // Worked on in the screen's own scope: reporting the result taken changes this effect's key, which would cancel
        // the copy in the middle.
        scope.launch {
        val before = pages.toList()
        when (val request = result.request) {
            is GoogleReviewRequest.Append -> {
                addPicks(result.pages)
                val added = pages.drop(before.size)
                added.forEach { quads[it.toString()] = CropQuad.DEFAULT }
                googlePageKeys = googlePageKeys + added.map { it.toString() }
                startAsGooglePages(added.map { it.toString() })
                if (added.isNotEmpty()) scanState.reviewIndex = before.size
            }
            is GoogleReviewRequest.Retake -> {
                val old = before.getOrNull(request.position) ?: return@launch
                val copied = withContext(Dispatchers.IO) {
                    sessionDir.mkdirs()
                    copyPick(context, result.pages.first(), sessionDir)
                }
                val fresh = (copied as? PickResult.Copied)?.uri
                if (fresh == null) {
                    val why = if (copied == PickResult.NoRoom) R.string.err_no_space else R.string.main_compat_scanner_none_back
                    Toast.makeText(context, resources.getString(why), Toast.LENGTH_LONG).show()
                    return@launch
                }
                val at = pages.indexOf(old).takeIf { it >= 0 } ?: return@launch
                pages[at] = fresh
                val oldKey = old.toString()
                quads.remove(oldKey); filters.remove(oldKey); adjustments.remove(oldKey)
                quads[fresh.toString()] = CropQuad.DEFAULT
                googlePageKeys = googlePageKeys.filter { it != oldKey } + fresh.toString()
                startAsGooglePages(listOf(fresh.toString()))
                deleteInBackground(File(old.path.orEmpty()))
            }
        }
        }
    }

    LaunchedEffect(resumeSessionId) {
        if (resumeSessionId != null && !resumeOpened && pages.isNotEmpty()) {
            resumeOpened = true
            resumedReview.value?.let { review ->
                applyResumedReview(scanState, review, pages, prefs.getBoolean(LAST_SAVE_AS_IMAGES_KEY, false))
            }
            scanState.openReviewAt(0)
        }
    }

    // The name the scan would get if it were saved now, for the review's Name row (visible before saving, as in Adobe Scan,
    // Google Drive and Genius Scan). Worked out once the review is up, from the first page, and again only when another
    // page becomes the first. The name shown is the name saved (see saveReviewed).
    var suggestedName by rememberSaveable { mutableStateOf<String?>(null) }
    var suggestedNameFor by rememberSaveable { mutableStateOf<String?>(null) }
    val namingOffered = retakeOfPage == null && !appending
    // P8 (owner, 2026-12-19): Save on the review saves straight away, so the Save step's choices carry over to the next
    // scan: the format always, the folder only when the scan was not opened from a folder of its own and the remembered
    // one still exists among the folders offered (never a new or a locked one). Applied once per scan; a restored scan
    // keeps what it had.
    var saveDefaultsApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(folders) {
        if (saveDefaultsApplied || !namingOffered || resumedReview.value != null) return@LaunchedEffect
        if (prefs.getBoolean(LAST_SAVE_AS_IMAGES_KEY, false)) scanState.saveAsImages = true
        val remembered = prefs.getString(LAST_SAVE_FOLDER_KEY, null).orEmpty()
        if (remembered.isBlank() || scanState.documentFolder.isNotBlank()) { saveDefaultsApplied = true; return@LaunchedEffect }
        // The folder list arrives a moment after the screen: wait for it before deciding the folder is gone.
        if (folders.contains(remembered)) { scanState.documentFolder = remembered; saveDefaultsApplied = true }
    }
    val firstPage = pages.firstOrNull()
    // Only while the review is really on screen: a scan saved without it (fast save) is named when it is saved, from
    // every page, as before.
    val reviewShowing = (scanState.reviewing || !permissionGranted) && pages.isNotEmpty() &&
        !importingIncoming && !googlePagesSettling(incomingFromGoogle, googleSettling, scanState.reviewing)
    // "Images (JPG)" is a choice only where the review shows the format: not when a saved page is shot again or added to,
    // nor while every page is from Google's scanner. The remembered choice counts once this scan's review has shown it;
    // a scan saved without that is a PDF, rather than opening a folder picker nothing on screen explains.
    fun imagesFormatOffered() = namingOffered && !reviewReopensGoogleScanner(
        allPagesFromGoogle = pages.all { it.toString() in googlePageKeys },
        canAskGoogle = onGoogleScanForReview != null
    )
    var imagesFormatShown by rememberSaveable { mutableStateOf(false) }
    val showsImagesFormat = reviewShowing && imagesFormatOffered()
    LaunchedEffect(showsImagesFormat) { if (showsImagesFormat) imagesFormatShown = true }
    // W5-B: the folder most like this scan, read once the review is up; only ever one of [folders], never a new one.
    LaunchedEffect(reviewShowing && namingOffered) { if (reviewShowing && namingOffered) folderSuggestions.load() }
    val folderHistory by folderSuggestions.samples.collectAsStateWithLifecycle()
    val suggestedFolder = remember(folderHistory, folders, scanState.scanMode, scanState.documentName, suggestedName, scanState.documentFolder) {
        FolderSuggestion.suggest(
            mode = scanState.scanMode,
            name = scanState.documentName.ifBlank { suggestedName.orEmpty() },
            samples = folderHistory,
            folders = folders,
            current = scanState.documentFolder
        )?.folder
    }
    LaunchedEffect(reviewShowing, firstPage, scanState.scanMode) {
        val suggest = suggestName ?: return@LaunchedEffect
        val first = firstPage ?: return@LaunchedEffect
        if (!reviewShowing || !namingOffered) return@LaunchedEffect
        val wanted = "$first|${scanState.scanMode.name}"
        if (suggestedNameFor == wanted && suggestedName != null) return@LaunchedEffect
        // The outline the page is cut out with: the one in the review, else the one found for the photo (joined, not run again).
        val quad = quads[first.toString()] ?: inspector.of(File(first.path.orEmpty()))?.first ?: CropQuad.DEFAULT
        suggest(first, quad, scanState.scanMode)?.let { found ->
            suggestedName = found
            suggestedNameFor = wanted
        }
    }

    // Auto-capture is live only when it is switched on (Auto, not Manual) and nothing is in the way (tips, a capture in
    // progress, the review step, a full page list). ID cards and passport pages use it too, but only once the card or
    // page outline fits the guide and holds steady (see idGuideAllowsCapture); the outline is the one drawn inside the guide.
    val autoCaptureActive = autoCapture && !scanState.barcodeMode && !scanState.capturing && !scanState.reviewing && !scanState.processing && !scanState.completed &&
        (retaking || pages.size < pageLimit)
    // The hint only changes once the new one has held for GUIDANCE_HOLD_MS: the detector's verdict flips between
    // "too dark", "hold steady" and "ready" from frame to frame, and a pill that changes text four times a second
    // reads as flicker (seen in an owner's screen recording).
    val guidanceHold = remember { GuidanceHold(GUIDANCE_HOLD_MS) }
    // W2-B: with a screen reader on, the hint says which edge of the page is cut off and which way to move the phone.
    // Held like the other hints, so it is not read out four times a second; -1 is "no complaint".
    val edgeHold = remember { GuidanceHold(GUIDANCE_HOLD_MS) }
    val talkBackOn = remember { isTouchExplorationOn(context) }
    var liveEdgeDirection by remember { mutableIntStateOf(-1) }
    // The analyser's stability flag can drop for one frame while the page is still held still; the green pill and the
    // corner dots follow a held copy of it, so they do not blink (R61).
    val stableHold = remember { StableHold(STABLE_RELEASE_MS) }
    val shutterWait = remember { ShutterSteadyWait() }
    // Where the ID card guide lies now, and whether the card seen last is in it.
    fun idGuideNow() = IdGuideSpec(
        previewView.width.toFloat(), previewView.height.toFloat(),
        previewView.resources.displayMetrics.density, scanState.idKind.heightRatio, scanState.idKind.aboveShare
    )
    var cardInGuide by remember { mutableStateOf(false) }
    val analyzer = remember {
        OpenCvDocumentAnalyzer(
            onDetection = detect@{ result, isStable, progress ->
                // A frame that finished just before the camera stopped (review step, QR mode, detection off) arrives after
                // the outline was cleared: drop it, or it is drawn again and nothing ever replaces it.
                if (scanState.reviewing || scanState.barcodeMode || scanState.detectMode == DetectMode.NO_DETECT) return@detect
                // The screen recomposes on this object; it is replaced only when something it shows changed, not every frame.
                val previousResult = detection
                if (previousResult == null || (previousResult.quad == null) != (result.quad == null) || previousResult.isDark != result.isDark ||
                    previousResult.isBlurry != result.isBlurry || previousResult.isReady != result.isReady ||
                    previousResult.isSkewed != result.isSkewed || previousResult.isConvincingPage != result.isConvincingPage ||
                    PageQuality.isGlare(previousResult.glareShare) != PageQuality.isGlare(result.glareShare) ||
                    previousResult.frameWidth != result.frameWidth || previousResult.frameHeight != result.frameHeight
                ) detection = result
                // A soft tick the moment the page locks on, so the eye can stay on the paper.
                val heldStable = stableHold.update(isStable, SystemClock.uptimeMillis())
                if (heldStable && !stable) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                stable = heldStable
                // A page of crisp strokes but little ink counts as sharp enough, as it does for the captured photo.
                shutterWait.record(SystemClock.uptimeMillis(), if (result.strokesCrisp) maxOf(result.blurScore, PageQuality.BLUR_LIMIT) else result.blurScore, result.quad != null)
                steadiness = progress
                // T71: a dark room raises the exposure a step at a time (never past the user's own choice or the torch).
                darkRoom?.update(result.brightness, SystemClock.uptimeMillis(), scanState.exposureIndex, scanState.exposureByUser, torchEnabled)
                    ?.let { scanState.exposureIndex = it }
                // F510: only an outline that looks like a page is drawn; clutter, a dark frame or a weak guess draws nothing.
                val pageMinArea = if (scanState.scanMode == ScanMode.ID_CARD) 0f else DocumentDetection.MIN_PAGE_AREA
                shownQuad = outlineTracker.update(
                    result.quad, SystemClock.uptimeMillis(), sure = result.showsLiveOutline(pageMinArea)
                )
                if (talkBackOn) {
                    // Not on the front camera: its preview is mirrored, and left and right would be said the wrong way round.
                    val direction = if (scanState.frontCamera) null else edgeDirection(shownQuad, result.frameWidth, result.frameHeight)
                    edgeHold.update(direction?.ordinal ?: -1, SystemClock.uptimeMillis())?.let { liveEdgeDirection = it }
                }
                // "Hold… capturing" is chosen where it is shown, which knows whether auto-capture is on.
                // F644 (owner, 2026-12-16): no "the image is blurry" message while scanning. A blurry frame leaves the hint as
                // it was; auto-capture still waits for a sharp frame and the captured page is still checked for blur.
                if (scanState.scanMode == ScanMode.ID_CARD) {
                    val inGuide = idGuideAllowsCapture(ScanMode.ID_CARD, idGuideNow(), result.frameWidth, result.frameHeight, shownQuad)
                    if (inGuide != cardInGuide) {
                        cardInGuide = inGuide
                        if (liveHintShown in CARD_HINTS) liveGuidance = resources.getString(cardHintRes(inGuide))
                    }
                }
                liveHintRes(result.guidance, liveHintShown)?.let { hint ->
                    guidanceHold.update(hint, SystemClock.uptimeMillis())?.let { label ->
                        liveHintShown = label
                        // "Move closer and centre the page" is no help with a card that has to fit the borders.
                        // "Ready" only once the card itself is outlined in the borders (F1012): it used to be said of anything found.
                        val said = if (scanState.scanMode == ScanMode.ID_CARD && (label == R.string.scan_guidance_point_at_document ||
                                label == R.string.scan_guidance_move_closer || label == R.string.scan_guidance_ready)
                        ) cardHintRes(cardInGuide) else label
                        liveGuidance = resources.getString(FlashSupport.guidanceRes(said, scanState.hasFlash))
                    }
                }
            },
            onAutoCapture = { autoCaptureSignal++ },
            onCountdown = { number ->
                countdownNumber = number
                // A light tick on each number; follows the system touch-feedback setting like the other haptics. No sound.
                if (number > 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onUnavailable = { cameraError = resources.getString(cameraErrorText(R.string.scan_error_detector_unavailable, offerCompat)) }
        )
    }
    // The outline, the lock-on state and the ring belong to the page last seen. When the camera stops looking for one
    // (the review step, QR mode, detection switched off) they are cleared, so a retake or a return to the camera does
    // not start with the previous page's outline and tick until the first new frame arrives (or for good, with detection off).
    LaunchedEffect(scanState.reviewing, scanState.barcodeMode, scanState.detectMode) {
        outlineTracker.reset()
        shownQuad = null
        detection = null
        stableHold.reset()
        stable = false
        steadiness = 0f
    }
    // Taking a page by hand while the tips show means they have done their job.

    var foundCode by remember { mutableStateOf<ScannedCode?>(null) }
    // The code last closed and when, so one still in view does not re-open at once (audit F3).
    var lastClosedRaw by remember { mutableStateOf<String?>(null) }
    var lastClosedAt by remember { mutableLongStateOf(0L) }
    // Frames with two or more codes show a tappable outline over each instead of opening one at random.
    var outlinedFrame by remember { mutableStateOf<FrameCodes?>(null) }
    // Several codes found in a picture from the gallery: the person picks one from a list.
    var pictureCodes by remember { mutableStateOf<List<ScannedCode>>(emptyList()) }
    // QR mode's batch scan collects every new code without opening it; beep and vibrate are the person's choice.
    var qrBatch by remember { mutableStateOf(prefs.getBoolean("qr_batch", false)) }
    var qrBeep by remember { mutableStateOf(prefs.getBoolean("qr_beep", false)) }
    var qrVibrate by remember { mutableStateOf(prefs.getBoolean("qr_vibrate", true)) }
    val batchCodes = remember { mutableStateListOf<ScannedCode>() }
    var showBatch by remember { mutableStateOf(false) }
    val beeper = remember { CodeBeeper() }
    DisposableEffect(beeper) { onDispose { beeper.release() } }
    val codeFeedback = {
        if (qrVibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (qrBeep) beeper.beep()
    }
    /** Adds the codes not yet in the batch; true when any was new. */
    val collect = { codes: List<ScannedCode> ->
        val fresh = codes.filter { code -> batchCodes.none { it.raw == code.raw } }.distinctBy { it.raw }
        fresh.forEach { batchCodes.add(it); qrScans.record(it) }
        if (fresh.isNotEmpty()) codeFeedback()
        fresh.isNotEmpty()
    }
    val barcodeAnalyzer = remember {
        BarcodeFrameAnalyzer(
            context = context.applicationContext,
            onCodes = { frame ->
                if (qrBatch) {
                    // Keep reading: a repeat of a collected code is ignored, a new one is added with a beep or buzz.
                    collect(frame.codes.map { it.code })
                    false
                } else if (frame.codes.size >= 2 || outlinedFrame != null) {
                    // Keep looking: the outlines follow the codes until one is tapped.
                    outlinedFrame = frame
                    false
                } else if (shouldIgnoreRepeatedCode(frame.codes.first().code.raw, lastClosedRaw, lastClosedAt, SystemClock.elapsedRealtime())) {
                    // The code just closed is still in view: not again for a moment (audit F3).
                    false
                } else {
                    // A single code opens straight away, as it always has; returning true pauses the reader meanwhile.
                    val only = frame.codes.first().code
                    codeFeedback()
                    foundCode = only
                    qrScans.record(only)
                    true
                }
            },
            onReaderChanged = { qrReaderAnswers = it }
        )
    }
    val frameAnalyzer = remember { SwitchingAnalyzer(analyzer, barcodeAnalyzer) }
    // QR mode's gallery button: read a code from a screenshot or photo, like Lens.
    val codePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) barcodeAnalyzer.scanImage(
            uri,
            onFailed = { readerUnavailable ->
                barcodeAnalyzer.resume()
                status = resources.getString(
                    qrPictureFailureMessage(qrProblem, readerUnavailable)
                )
            }
        ) { codes ->
            if (qrBatch && codes.isNotEmpty()) {
                collect(codes)
                barcodeAnalyzer.resume()
                showBatch = true
            } else if (codes.size == 1) {
                foundCode = codes.first()
                qrScans.record(codes.first())
            } else if (codes.size > 1) {
                pictureCodes = codes
            } else {
                barcodeAnalyzer.resume()
                status = resources.getString(R.string.scan_qr_none_in_image)
            }
        }
    }
    // Outlines go away once no code has been seen for about half a second.
    LaunchedEffect(outlinedFrame) {
        if (outlinedFrame != null) {
            delay(500)
            outlinedFrame = null
        }
    }
    SideEffect {
        frameAnalyzer.barcodeMode = scanState.barcodeMode
        // Nothing reads the result in No-detect mode or during review, so the frames are not analysed at all.
        analyzer.enabled = scanState.detectMode != DetectMode.NO_DETECT && !scanState.reviewing && !scanState.barcodeMode
        analyzer.autoCaptureEnabled = autoCaptureActive
        analyzer.mode = scanState.scanMode
        // ID card mode fires only on an outline that fits the guide; the guide's place is read from the live view per frame.
        analyzer.idGuide = ::idGuideNow
    }

    /** The folder the user picked for "Images (JPG)" while the Save step waits; the save carries on with it (or stops without one). */
    val onImagesFolderPicked = remember { mutableStateOf<((Uri?) -> Unit)?>(null) }
    val imagesFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> onImagesFolderPicked.value?.invoke(tree) }

    /** Says why an "Images (JPG)" save stopped, where the user is looking: on the review, else on the camera. */
    fun tellImagesNotSaved(message: String) {
        if (scanState.reviewing || !permissionGranted) reviewNotice = message else status = message
    }

    val splits = remember { SpreadSplits() }

    /**
     * Runs [goOn] once the two-page Book shots still being cut are two pages each; false when there is none to wait for. Saved
     * a moment after the last shot, that spread went into the document as one uncut page (F886).
     */
    fun waitsForSplits(goOn: () -> Unit): Boolean {
        val keys = pages.map { it.toString() }
        if (!splits.pending(keys)) return false
        scanState.processing = true
        status = resources.getString(R.string.scan_status_checking_pages)
        scope.launch {
            try { splits.join(keys) } finally { scanState.processing = false }
            goOn()
        }
        return true
    }

    /**
     * Applies each page's confirmed crop, then hands the finished images to the importer. With "Images (JPG)" chosen the
     * user picks a folder first, each page is written there as a picture, and the scan then goes into the library as usual.
     */
    fun saveReviewed(imagesTree: Uri? = null, treeAsked: Boolean = false) {
        // Ignore a second tap during the exit animation; it would import twice.
        if (scanState.completed || scanState.processing || pages.isEmpty()) return
        if (waitsForSplits { saveReviewed(imagesTree, treeAsked) }) return
        if (scanState.saveAsImages && !treeAsked && imagesFormatShown && imagesFormatOffered()) {
            // Cancelling the picker saves nothing, so the review stays as it was and PDF can still be chosen.
            imagesFolderPicker.launchOrExplain(context, null)
            return
        }
        scanState.processing = true
        val inputs = pages.toList().map { it to quads[it.toString()] }
        val chosen = pages.map { filters[it.toString()] ?: sessionFilter ?: defaultFilter ?: scanState.scanMode.defaultFilter }
        scope.launch {
            // The untouched originals are kept and the confirmed crop travels beside them, so the border can
            // still be widened later; nothing here cuts pixels out of the photo.
            val crops = withContext(Dispatchers.Default) {
                inputs.map { (uri, quad) ->
                    quad ?: inspector.of(File(uri.path.orEmpty()))?.first ?: CropQuad.DEFAULT
                }
            }
            val title = reviewedScanName(scanState.documentName, suggestedName.takeIf { namingOffered }) ?: resources.getString(R.string.scan_save_images_default_name)
            if (imagesTree != null) {
                exportingImages = true
                val written = withContext(Dispatchers.IO) {
                    try {
                        exportScanJpegs(
                            context,
                            inputs.mapIndexed { i, (uri, _) ->
                                ScanImagePage(File(uri.path.orEmpty()), crops[i], chosen[i], adjustments[uri.toString()] ?: newPageAdjustments)
                            },
                            title, imagesTree,
                            { c, f, u -> com.example.scanpro.core.ui.copyFileToTree(c, f, u) }
                        )
                    } catch (e: CancellationException) {
                        throw e // the scan was discarded or the screen closed: nothing more is written or saved
                    } catch (_: Throwable) {
                        0 // as before: any failure (storage, memory) keeps the scan in the review
                    }
                }
                exportingImages = false
                if (written < inputs.size) {
                    // Nothing is saved yet: the scan stays in the review, so the user can pick another folder or choose PDF.
                    scanState.processing = false
                    tellImagesNotSaved(resources.getString(R.string.scan_save_images_failed))
                    return@launch
                }
            }
            lifecycleOwner.lifecycle.withResumed {
                scanState.completed = true
                scanState.processing = false
                onComplete(
                    inputs.map { it.first }, scanState.scanMode, crops, chosen, inputs.map { (uri, _) -> adjustments[uri.toString()] ?: newPageAdjustments },
                    // The typed name, else the automatic one the Name row showed, so what was seen is what is saved.
                    reviewedScanName(scanState.documentName, suggestedName.takeIf { namingOffered }),
                    scanState.documentFolder.trim().ifBlank { null },
                    imagesTree?.let { tree ->
                        com.example.scanpro.scanner.scanImagesFolderName(runCatching { android.provider.DocumentsContract.getTreeDocumentId(tree) }.getOrNull().orEmpty())
                    }
                )
            }
        }
    }

    // Set on every composition (a screen turn while the folder picker is open still finds it).
    onImagesFolderPicked.value = { tree ->
        if (tree != null) saveReviewed(tree, treeAsked = true) else tellImagesNotSaved(resources.getString(R.string.scan_save_images_no_folder))
    }

    /**
     * Fast save (R26): with "Check pages before saving" on Always, or when a saved page is being shot again, Done opens
     * the review as always. Otherwise every page is checked (outline found? sharp, no glare, not dark?) and the scan is
     * saved straight away unless the setting says to review the pages that need a look, and some do. [mode] is that
     * setting, or what it means for pages just back from Google's scanner.
     */
    fun reviewOrSave(mode: ReviewMode = reviewMode, onDecided: () -> Unit = {}) {
        if (FastSave.reviewWithoutChecking(mode, retaking = retakeOfPage != null, returnToReview = scanState.returnToReview)) {
            onDecided()
            scanState.returnToReview = false
            scanState.openReviewAt(pages.lastIndex)
            return
        }
        scanState.processing = true
        status = resources.getString(R.string.scan_status_checking_pages)
        val snapshot = pages.toList()
        val trusted = snapshot.indices.filter { snapshot[it].toString() == scanState.idComposite || snapshot[it].toString() in scanState.bookHalves }.toSet()
        scope.launch {
            // Whatever is still missing (Done tapped before the background work landed) is worked out once here, from
            // a single decode and detection per page, and kept, so saving does not do it again.
            val (crops, issues) = withContext(Dispatchers.Default) {
                val crops = ArrayList<CropQuad>(snapshot.size)
                val issues = ArrayList<Set<PageIssue>>(snapshot.size)
                snapshot.forEachIndexed { i, uri ->
                    val key = uri.toString()
                    var crop = quads[key]
                    var issue = quality[key]
                    if (i in trusted) issue = issue ?: emptySet()
                    if (crop == null || issue == null) {
                        // Joins the background run already under way for this photo instead of starting another.
                        val found = inspector.of(File(uri.path.orEmpty()))
                        crop = crop ?: found?.first
                        issue = issue ?: found?.second
                    }
                    crops += crop ?: CropQuad.DEFAULT
                    val noted = issue ?: setOf(PageIssue.NOT_CHECKED)
                    issues += if (key in googlePageKeys) PageQuality.forGooglePage(noted) else noted
                }
                crops to issues
            }
            snapshot.forEachIndexed { i, uri ->
                val key = uri.toString()
                if (pages.contains(uri)) {
                    if (quads[key] == null) quads[key] = crops[i]
                    if (quality[key] == null) quality[key] = issues[i]
                }
            }
            val outlined = snapshot.indices.filter { snapshot[it].toString() in googlePageKeys }.toSet()
            val needing = FastSave.pagesNeedingReview(crops, issues, trusted, outlineGiven = outlined)
            scanState.processing = false
            onDecided()
            if (snapshot != pages.toList()) {
                // Pages changed while checking (a retake landed): just show the review.
                scanState.openReviewAt(pages.lastIndex)
            } else if (FastSave.shouldReview(mode, needing)) {
                scanState.reviewIndex = needing.firstOrNull() ?: pages.lastIndex
                if (needing.isNotEmpty()) status = resources.getQuantityString(R.plurals.scan_status_pages_need_look, needing.size, needing.size)
                openedForFlagged = needing.isNotEmpty()
                scanState.reviewing = true
            } else {
                saveReviewed()
            }
        }
    }

    LaunchedEffect(googleCheckDue) {
        if (!googleCheckDue) return@LaunchedEffect
        // Due until the check has ended: a check cut short (the app locked while it ran, or was closed) runs again when the
        // screen is back. It was crossed off before it began, which left "Checking pages…" up for ever.
        reviewOrSave(googlePagesReviewMode(reviewMode), onDecided = { googleCheckDue = false })
    }

    // A removed page's file goes after six seconds without Undo; Done settles it at once.
    LaunchedEffect(pendingDelete) {
        val deleted = pendingDelete ?: return@LaunchedEffect
        delay(6_000)
        if (pendingDelete === deleted) {
            pendingDelete = null
            (earlierDeletes.drain() + deleted).forEach { deleteInBackground(File(it.uri.path.orEmpty())) }
        }
    }

    // Each ID card side's crop as it is worked out after the shot, by page; Done waits for both before composing.
    val idCropJobs = remember { HashMap<String, Job>() }
    // U2: how long the "captured" confirmation shows before an ID card or passport finishes by itself (0 with animations off).
    val idFinishDelayMs = if (rememberMotionEnabled()) ID_AUTO_FINISH_DELAY_MS else 0L

    // S18: the ID page preview waiting for Save (null when none is open); closing it keeps the two sides as they are.
    var idPreview by remember { mutableStateOf<IdPreviewRequest?>(null) }

    /** Both sides are shot and not on their page yet: finishing asks "two copies?" first ([idCardAsksForCopies]). */
    fun idAsksForCopies() =
        idCardAsksForCopies(scanState.scanMode == ScanMode.ID_CARD, scanState.idKind, scanState.idComposite != null, cardPages().size, retakeOfPage != null)

    // The two sides whose page could not be made: the review's Save then keeps them as two pages instead of asking again.
    var idPageFailedFor by remember { mutableStateOf<List<Uri>?>(null) }

    /** The side photos cut out and straightened, or null when one cannot be read. An unknown crop is looked for again. */
    suspend fun straightenedSides(photos: List<File>, crops: List<CropQuad?>): List<Bitmap>? = withContext(Dispatchers.Default) {
        try {
            photos.mapIndexed { i, photo ->
                ImageProcessor.cropSourceToBitmap(photo, crops.getOrNull(i) ?: inspector.of(photo)?.first ?: CropQuad.DEFAULT, IdShare.SCAN_SIDE_MAX)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * S18: draws [sheet] and puts its page(s) in place of [replaced] (the side photos, or an earlier layout of the same
     * card). False, with the pages as they were, when it cannot be drawn or they changed meanwhile.
     */
    suspend fun putOnIdPages(sides: List<Bitmap>, sheet: IdShare.Sheet, replaced: List<Uri>): Boolean {
        val files = List(IdShare.pageCount(sheet, sides.size)) { File(sessionDir, "id_${UUID.randomUUID()}.jpg") }
        var placed = false
        try {
            val drawn = withContext(Dispatchers.Default) { IdShare.writeScanPages(sides, sheet, files) }
            if (!drawn || replaced.isEmpty() || !pages.containsAll(replaced)) return false
            val uris = files.map { Uri.fromFile(it) }
            val twoSides = scanState.idKind != IdCardKind.PASSPORT
            // A look or sliders set on every page being replaced stay on the new one.
            val look = replaced.map { filters[it.toString()] }.distinct().singleOrNull().takeIf { twoSides }
            val sliders = replaced.map { adjustments[it.toString()] }.distinct().singleOrNull().takeIf { twoSides }
            // In place: pages of a card scanned before this one stay (F1007).
            val at = pages.indexOf(replaced.first())
            pages.removeAll(replaced)
            pages.addAll(at.coerceIn(0, pages.size), uris)
            uris.forEach { uri ->
                val key = uri.toString()
                quads[key] = CropQuad.DEFAULT
                // Drawn by the app, not a photo to judge for blur or glare.
                if (twoSides) quality[key] = emptySet()
                look?.let { filters[key] = it }
                sliders?.let { adjustments[key] = it }
            }
            scanState.idComposite = uris[0].toString()
            // Separate pages: the second page is cut out too, so it is never cropped again.
            scanState.bookHalves = scanState.bookHalves - replaced.map { it.toString() }.toSet() + uris.drop(1).map { it.toString() }
            if (twoSides) scanState.idSheet = sheet
            placed = true
        } finally {
            // Also when the screen went meanwhile: a page nobody listed must not turn up when the scan is picked up again.
            if (!placed) files.forEach(::deleteInBackground)
        }
        return true
    }

    /** The side photos go into a sub-folder (kept, not deleted) so a scan picked up again lists only the ID page(s). */
    suspend fun stashSides(captured: List<Uri>) {
        val crops = captured.map { quads[it.toString()] }
        withContext(NonCancellable + Dispatchers.IO) {
            stashIdSides(sessionDir, *captured.map { File(it.path.orEmpty()) }.toTypedArray())
            if (captured.size in 1..2) writeIdSideCrops(sessionDir, crops)
        }
    }

    /** S18: the previewed layout was accepted: the page(s) exactly as shown, then the review or saving as before. */
    fun composeIdPages(request: IdPreviewRequest, sheet: IdShare.Sheet) {
        scanState.processing = true
        status = resources.getString(R.string.scan_status_id_composing)
        scope.launch {
            val ok = try {
                putOnIdPages(request.sides, sheet, request.uris).also { if (it && !request.relayout) stashSides(request.uris) }
            } finally {
                scanState.processing = false
            }
            when {
                // "Card layout": the earlier page is replaced on the review, which stays open.
                request.relayout && ok -> {
                    request.uris.forEach { old ->
                        quads.remove(old.toString()); filters.remove(old.toString()); adjustments.remove(old.toString())
                        deleteInBackground(File(old.path.orEmpty()))
                    }
                    withContext(Dispatchers.IO) { writeIdSideCrops(sessionDir, request.crops) }
                    scanState.openReviewAt(pages.indexOfFirst { it.toString() == scanState.idComposite }.coerceAtLeast(0))
                }
                request.relayout -> Toast.makeText(context, R.string.id_layout_failed, Toast.LENGTH_LONG).show()
                ok -> if (request.save) saveReviewed() else reviewOrSave()
                else -> {
                    reviewNotice = resources.getString(R.string.scan_status_id_compose_failed)
                    scanState.openReviewAt(pages.lastIndex)
                }
            }
        }
    }

    // The copies question was answered: the front and the back go side by side on one page, once or twice, and on to the
    // review. It follows the saved answer, so a screen turn or a restart in the middle makes the page again.
    LaunchedEffect(scanState.idCopies) {
        val copies = scanState.idCopies
        if (copies == 0) return@LaunchedEffect
        if (idAsksForCopies()) {
            scanState.processing = true
            status = resources.getString(R.string.scan_status_id_composing)
            val captured = cardPages()
            val ok = try {
                // A side shot a moment ago may still be finding its crop (up to a second with edge detection on);
                // without it that side would go onto the page as the whole photo, desk and all.
                captured.forEach { idCropJobs.remove(it.toString())?.join() }
                val photos = withContext(Dispatchers.IO) { captured.map { idSidePhotoNow(sessionDir, File(it.path.orEmpty())) } }
                val sides = straightenedSides(photos, captured.map { quads[it.toString()] })
                val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, copies = copies, edges = false)
                sides != null && putOnIdPages(sides, sheet, captured).also { made ->
                    if (made) stashSides(captured)
                    withContext(NonCancellable + Dispatchers.Default) { sides.forEach { it.recycle() } }
                }
            } finally {
                scanState.processing = false
            }
            if (!ok) {
                // The two sides stay as two pages rather than losing the capture, and are shown for a look.
                scanState.endIdFinish()
                idPageFailedFor = captured
                reviewNotice = resources.getString(R.string.scan_status_id_compose_failed)
                scanState.openReviewAt(pages.lastIndex)
                return@LaunchedEffect
            }
        }
        val next = scanState.endIdFinish()
        if (scanState.idComposite != null) { if (next == IdFinish.SAVE) saveReviewed() else reviewOrSave() }
    }

    /** "Card layout" on the review: the preview again, with the kept side photos, starting from what the page shows. */
    fun openCardLayout() {
        scope.launch {
            var sides: List<Bitmap>? = null
            val all = pages.toList()
            // The card's own page(s) only: cards scanned before it stay as they are.
            val composed = all.firstOrNull { it.toString() == scanState.idComposite }
            val shown = listOfNotNull(composed) + separateIdPages(all, composed, scanState.bookHalves, scanState.idSealed)
            var files = emptyList<File>()
            var crops = emptyList<CropQuad?>()
            scanState.holdProcessing {
                val (photos, kept) = withContext(Dispatchers.IO) { idSidePhotos(sessionDir) to idSideCrops(sessionDir) }
                sides = photos?.let { found ->
                    files = found
                    crops = found.mapIndexed { i, f -> kept.getOrNull(i) ?: quads[Uri.fromFile(File(sessionDir, f.name)).toString()] }
                    straightenedSides(found, crops)
                }
            }
            val ready = sides
            if (ready == null) Toast.makeText(context, R.string.id_layout_failed, Toast.LENGTH_LONG).show()
            else if (pages.toList() == all) idPreview = IdPreviewRequest(
                shown, ready, save = false, passport = false, relayout = true,
                sheet = scanState.idSheet ?: if (ready.size < 2) null else IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, edges = false),
                photos = files, crops = crops,
            )
        }
    }

    fun finishScan(save: Boolean = false) {
        (earlierDeletes.drain() + listOfNotNull(pendingDelete)).forEach { deleteInBackground(File(it.uri.path.orEmpty())) }
        pendingDelete = null
        if (scanState.completed || pages.isEmpty() || scanState.processing) return
        if (waitsForSplits { finishScan(save) }) return
        // Both sides of an ID card: once or twice on the page is asked first; the answer makes the page (above).
        if (idAsksForCopies()) {
            scanState.askIdCopies(if (save) IdFinish.SAVE else IdFinish.REVIEW)
            return
        }
        // One side or a passport goes onto its page before the review, so what is reviewed is what gets saved.
        if (idCardNeedsComposing(scanState.scanMode == ScanMode.ID_CARD, scanState.idKind, scanState.idComposite != null, cardPages().size, retakeOfPage != null)) {
            scanState.processing = true
            status = resources.getString(R.string.scan_status_id_composing)
            val captured = cardPages()
            scope.launch {
                // A side shot a moment ago may still be finding its crop (up to a second with edge detection on);
                // without it that side would go onto the page as the whole photo, desk and all.
                captured.forEach { idCropJobs.remove(it.toString())?.join() }
                // S18: the straightened side(s), for the A4 preview; the page is drawn from these once it is accepted.
                // A photo from the gallery has no crop yet: the card is looked for on it, as for both sides (F886).
                val sides = straightenedSides(captured.map { File(it.path.orEmpty()) }, captured.map { quads[it.toString()] })
                scanState.processing = false
                if (sides == null) {
                    // The pages stay as they are rather than losing the capture, and are shown for a look.
                    reviewNotice = resources.getString(R.string.scan_status_id_compose_failed)
                    scanState.openReviewAt(pages.lastIndex)
                } else {
                    idPreview = IdPreviewRequest(
                        captured, sides, save, scanState.idKind == IdCardKind.PASSPORT,
                        photos = captured.map { File(it.path.orEmpty()) }, crops = captured.map { quads[it.toString()] },
                    )
                }
            }
            return
        }
        // R102: a single-side ID card (or passport) shot a moment ago may still be finding its crop; review or saving
        // before it lands would take the whole photo, desk and all, as the page (the race Both sides already waited out).
        if (scanState.scanMode == ScanMode.ID_CARD && pages.any { it.toString() in idCropJobs }) {
            scanState.processing = true
            status = resources.getString(R.string.scan_status_checking_pages)
            val waiting = pages.toList().map { it.toString() }
            scope.launch {
                awaitCropJobs(idCropJobs, waiting)
                scanState.processing = false
                if (save) saveReviewed() else reviewOrSave()
            }
            return
        }
        if (save) saveReviewed() else reviewOrSave()
    }


    // Capture feedback: a quick white flash, then the photo shrinks into the page counter, which gives a bounce.
    val flash = remember { Animatable(0f) }
    val flight = remember { Animatable(0f) }
    val counterPulse = remember { Animatable(1f) }
    var flyingPage by remember { mutableStateOf<Bitmap?>(null) }
    var screenOrigin by remember { mutableStateOf(Offset.Zero) }
    // F1022: where the flash button is, whether its tip is up, and whether the page strip's hand is (one hand at a time).
    var flashButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var flashTipShown by remember { mutableStateOf(false) }
    var pagesHandShown by remember { mutableStateOf(false) }
    var screenSize by remember { mutableStateOf(IntSize.Zero) }
    /** Height of the bottom control panel (portrait), so the viewfinder can stay clear of it. */
    var panelHeightPx by remember { mutableIntStateOf(0) }
    var counterCenter by remember { mutableStateOf<Offset?>(null) }

    fun flyIntoCounter(photo: File) {
        scope.launch {
            val thumb = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(photo.absolutePath, 480) }.getOrNull() }
                ?: return@launch
            flyingPage = thumb
            flight.snapTo(0f)
            flight.animateTo(1f, tween(durationMillis = 480, delayMillis = 120, easing = FastOutSlowInEasing))
            flyingPage = null
            counterPulse.snapTo(1.25f)
            counterPulse.animateTo(1f, spring(dampingRatio = 0.4f))
        }
    }

    fun capturePage(auto: Boolean = false) {
        val capture = imageCapture ?: return
        // A retake replaces a page, so it is allowed at the page limit. Not while Done is saving or once the scan is
        // finished: such a shot was never imported and silently lost (F293). A two-page book shot needs room for both
        // halves, or 99 pages plus a spread made 101; the page shot in place of a saved one is never cut in two.
        val takesSpreads = scanState.scanMode == ScanMode.BOOK && scanState.bookLayout != 0 && retakeOfPage == null
        if (scanState.capturing || scanState.processing || scanState.completed) return
        if (!retaking && pages.size + (if (takesSpreads) 2 else 1) > pageLimit) {
            // The shutter is on while there is room for one page: said, as a shutter that does nothing looks broken (F886).
            status = resources.getQuantityString(R.plurals.scan_pick_skipped_limit, 1, 1, pageLimit)
            return
        }
        // The page this shot replaces, fixed now: a retake cancelled with Back while the shutter ran used to be added
        // as an extra page, and the index alone can point at another page by the time the photo arrives.
        val retakeTarget: Uri? = if (retaking) pages[scanState.retakeIndex] else null
        scanState.capturing = true
        // A shutter shot counts as captured for auto-capture too, or it took the same page again a moment later (F602).
        if (!auto) analyzer.noteCaptured()
        ShutterTrace.begin(ShutterTrace.TO_REVIEW)
        ShutterTrace.begin(ShutterTrace.TO_PAGE)
        status = resources.getString(R.string.scan_status_capturing)
        val previewQuadAtCapture = shownQuad?.copy()
        // F1013: the white blink comes when the photo is taken, not when the shutter is pressed: focus and flash can take a second, and
        // a card turned over at the blink was saved as the front with its back on it.
        val blink: () -> Unit = {
            scope.launch {
                flash.snapTo(0.8f)
                flash.animateTo(0f, tween(MotionTokens.MEDIUM_MS))
            }
        }

        val id = UUID.randomUUID().toString()
        val raw = File(sessionDir, "raw_$id.jpg")
        // Made here, before the shutter: queued behind analysis frames it could come too late for CameraX to write the
        // photo, or be refused outright once the screen's executor was shut down. An existing folder costs nothing.
        sessionDir.mkdirs()
        // The photo in raw is final (the sharpest of a burst, T71): the page is added as before.
        fun onPhotoSaved() {
                    ShutterTrace.end(ShutterTrace.TO_PAGE)
                    // The screen was closed while the shutter was running; launching on its cancelled
                    // scope would skip the cleanup below, so drop the raw file here.
                    if (disposed.get()) {
                        // A rotation recreated the screen while the shutter ran: hand the photo to the new
                        // composition (same session folder) instead of losing the page.
                        val rotating = (context as? Activity)?.isChangingConfigurations == true
                        // Review m3: a screen only covered (or recreated by the system) keeps its session, so keep
                        // this page too; it goes only with the session.
                        val sessionDeleted = shouldDeleteCaptureSession(
                            scanState.completed, rotating, discardRequested.get(), lifecycleOwner.lifecycle.currentState,
                            activityDestroyedWithoutFinishing(context.findActivity())
                        )
                        if (keepShotFinishedAfterDispose(rotating, scanState.completed, sessionDeleted) && raw.exists()) {
                            lateCaptures.update { it + (sessionId to (it[sessionId].orEmpty() + Uri.fromFile(raw).toString())) }
                        } else {
                            raw.delete()
                        }
                        return
                    }
                    // Keep the raw photo: cropping happens in the review step, from the full-size original.
                    val captured = Uri.fromFile(raw)
                    // The page this retake replaces, where it is now; gone (retake cancelled, page deleted) drops the shot.
                    val retakeAt = retakeTarget?.let { target -> pages.indexOf(target).takeIf { scanState.retakeIndex >= 0 } ?: -1 } ?: -1
                    if (scanState.completed || (retakeTarget != null && retakeAt < 0)) {
                        scanState.capturing = false
                        deleteInBackground(raw)
                        return
                    }
                    val replacing = retakeAt >= 0
                    if (replacing) {
                        val old = pages[retakeAt]
                        pages[retakeAt] = captured
                        quads.remove(old.toString())
                        filters.remove(old.toString())
                        adjustments.remove(old.toString())
                        if (old.scheme == "file") deleteInBackground(File(old.path.orEmpty()))
                    } else {
                        if (scanState.scanMode == ScanMode.ID_CARD) sealIdPage()
                        pages.add(captured)
                    }
                    scanState.capturing = false
                    // ID cards keep only what was inside the guide; other pages are outlined in the background so the
                    // review screen opens ready.
                    val viewW = previewView.width.toFloat()
                    val viewH = previewView.height.toFloat()
                    val density = previewView.resources.displayMetrics.density
                    val idMode = scanState.scanMode == ScanMode.ID_CARD
                    val idRatio = scanState.idKind.heightRatio
                    val idAbove = scanState.idKind.aboveShare
                    val detectsEdges = scanState.detectMode != DetectMode.NO_DETECT
                    val splitsSpread = takesSpreads && !replacing
                    val cropJob = scope.launch {
                        val guideCrop = if (!idMode) null else withContext(Dispatchers.Default) {
                            runCatching {
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeFile(raw.absolutePath, bounds)
                                val turned = ExifInterface(raw.absolutePath).rotationDegrees % 180 != 0
                                val (w, h) = if (turned) bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight
                                idCardCrop(viewW, viewH, w, h, density, idRatio, idAbove)
                            }.getOrNull()
                        }
                        // With edge detection off an ID card's crop is the guide, so it does not wait for the detector.
                        val detected = if (guideCrop != null && !detectsEdges) null else inspector.of(raw)?.first
                        // Prefer the capture's own detection if confident, else the outline the user saw when pressing the shutter.
                        val effectiveDetected = if (detected != null && !detected.isDefault) {
                            detected
                        } else if (previewQuadAtCapture != null && !previewQuadAtCapture.isDefault) {
                            previewQuadAtCapture
                        } else {
                            detected
                        }
                        // ID cards: the card's own outline when it lies inside the guide (a tight, straightened crop),
                        // else everything inside the guide as before. With edge detection off, always the guide.
                        val quad = when {
                            guideCrop == null -> effectiveDetected
                            detectsEdges -> IdCardOutline.choose(guideCrop, detected, previewQuadAtCapture) {
                                withContext(Dispatchers.Default) { runCatching { CardInGuide.find(raw, guideCrop) }.getOrNull() }
                            }
                            else -> guideCrop
                        }
                        // T78: a curved page (a book page, a bent receipt) gets its bend from its text lines; a flat page or one
                        // without readable lines stays as it is. Not for ID cards, nor a two-page spread (its halves get it below).
                        val shown = if (quad != null && !idMode && detectsEdges && !splitsSpread) proposedCurve(raw, quad) else quad
                        if (shown != null && quads[captured.toString()] == null && pages.contains(captured)) quads[captured.toString()] = shown
                        // Book mode, two pages: the spread is cut out and split at the spine into two pages (R29). S6: the cut
                        // goes down the gutter's shadow when a clear one lies within 10 % of the middle, else at the middle.
                        if (splitsSpread && quad != null && pages.contains(captured)) {
                            val leftFile = File(sessionDir, "raw_${id}_left.jpg")
                            val rightFile = File(sessionDir, "raw_${id}_right.jpg")
                            // Photos by name only once they take the spread's place: cut short before that, also while it waits
                            // below, a scan picked up again would list the halves beside the spread (F971).
                            val parts = listOf(leftFile, rightFile).map { File(sessionDir, "${it.name}.part") }
                            try {
                            val cutAt = withContext(Dispatchers.Default) { runCatching { BookGutter.splitAtSpine(raw, quad, parts[0], parts[1]) }.getOrNull() }
                            // While the spread itself is being taken again it stays whole, or the new shot would replace one half of
                            // it; given up, it is cut after all (F886).
                            snapshotFlow { splits.joining || pages.getOrNull(scanState.retakeIndex) != captured }.first { it }
                            val at = pages.indexOf(captured)
                            // Saved meanwhile: the import holds the spread photo itself, which must not be swapped or deleted (F293).
                            // Done and Save wait for this (waitsForSplits), so then the pages may change although they are held.
                            if (cutAt != null && at >= 0 && (!scanState.processing || splits.joining) && !scanState.completed &&
                                parts[0].renameTo(leftFile) && parts[1].renameTo(rightFile)
                            ) {
                                val halves = BookSpread.ordered(Uri.fromFile(leftFile), Uri.fromFile(rightFile), leftFirst = BookSpread.leftFirst(scanState.bookLayout))
                                pages.removeAt(at)
                                pages.addAll(at, halves)
                                scanState.shiftAfterSplit(at)
                                quads.remove(captured.toString())
                                halves.forEach { quads[it.toString()] = CropQuad.DEFAULT }
                                // T78: each half's bend from its own text lines (near the spine the lines curve most).
                                halves.forEach { half ->
                                    val proposed = proposedCurve(File(half.path.orEmpty()), CropQuad.DEFAULT)
                                    if (proposed.isCurved && quads[half.toString()] == CropQuad.DEFAULT) {
                                        autoChanged += half.toString() // R3: not an Undo-chip change
                                        quads[half.toString()] = proposed
                                    }
                                }
                                scanState.bookHalves = scanState.bookHalves + halves.map { it.toString() }
                                // The live split line follows the cuts made so far (no gutter search on camera frames).
                                scanState.bookSplitPreview = BookGutter.previewFraction(scanState.bookSplitPreview, cutAt)
                                status = resources.getString(R.string.scan_status_spread_split, at + 1, at + 2)
                                // The spread photo is kept in the session's spreads folder until the scan is saved or
                                // discarded (it goes with the session folder), with a record of which half each page is,
                                // so a bad cut can be made again later. Not moved, it is deleted as before. Runs even if the
                                // screen closes meanwhile, so the spread never stays beside the pages as a loose photo.
                                withContext(NonCancellable + Dispatchers.IO) {
                                    val kept = runCatching { BookSpreadStore.keep(sessionDir, raw, leftFile, rightFile, cutAt, quad) }.getOrDefault(false)
                                    if (!kept) raw.delete()
                                }
                            } else {
                                leftFile.delete(); rightFile.delete()
                            }
                            } finally { parts.forEach(File::delete) }
                        }
                    }
                    if (idMode) idCropJobs[captured.toString()] = cropJob
                    if (splitsSpread) splits.started(captured.toString(), cropJob)
                    // U2: the last side of an ID card (or the last page of a passport) finishes the scan by itself, after a
                    // short confirmation: no "tap Done". Not for a retake, which already finishes on its own below.
                    val idAutoFinishNow = !replacing && retakeOfPage == null &&
                        idAutoFinish(scanState.scanMode == ScanMode.ID_CARD, pages.size, pageLimit)
                    status = when {
                        replacing -> resources.getString(R.string.scan_status_page_retaken, retakeAt + 1)
                        idAutoFinishNow -> resources.getString(idAutoFinishStatusRes(scanState.idKind))
                        scanState.scanMode == ScanMode.ID_CARD && scanBothSides && cardPages().size == 1 -> resources.getString(R.string.scan_status_front_saved)
                        scanState.scanMode == ScanMode.ID_CARD && scanState.idKind == IdCardKind.PASSPORT && pages.size < pageLimit ->
                            resources.getString(R.string.scan_status_passport_saved, IdCardKind.PASSPORT_MAX_PAGES)
                        scanState.scanMode == ScanMode.ID_CARD && pages.size == pageLimit -> resources.getString(R.string.scan_status_id_ready)
                        else -> resources.getString(R.string.scan_status_page_captured, pages.size)
                    }
                    if (replacing) {
                        // Straight back to the page that was retaken, so it can be checked at once.
                        scanState.reviewIndex = retakeAt
                        scanState.retakeIndex = -1
                        scanState.reviewing = true
                    } else if (retakeOfPage != null) finishScan() else {
                        flyIntoCounter(raw)
                        if (idAutoFinishNow) {
                            scope.launch {
                                delay(idFinishDelayMs)
                                // Done, a quit or the review may have taken over meanwhile; only the same full set goes on.
                                if (idAutoFinish(scanState.scanMode == ScanMode.ID_CARD, pages.size, pageLimit) &&
                                    !scanState.completed && !scanState.processing && !scanState.reviewing && !scanState.capturing
                                ) finishScan()
                            }
                        }
                    }
                }

        val flashMayFire = FlashSupport.captureFlashMode(scanState.flashMode, scanState.hasFlash) != ImageCapture.FLASH_MODE_OFF
        // After a photo the camera never answered: binding again makes CameraX drop it. No shutter until that is done.
        fun rebindCamera() {
                    imageCapture = null
                    retryTrigger++
        }

        fun onPhotoFailed(exception: ImageCaptureException) {
                    val steps = stepsAfterFailedShot(exception, shotTimeouts[0], flashMayFire)
                    if (exception is ShotTimedOut) shotTimeouts[0]++
                    if (steps.flashOff) scanState.photoFlashOffForThisScan()
                    if (steps.rebind) rebindCamera()
                    scanState.capturing = false
                    // The shot failed, so the page was not captured: let auto-capture try it again, except on a full phone,
                    // where it would fire again and again: auto-capture goes off for this scan (the saved setting stays).
                    if (steps.rearm) analyzer.rearm()
                    else if (scanState.detectMode == DetectMode.AUTO) scanState.detectMode = DetectMode.MANUAL
                    // A half-written file must not be mistaken for a page later.
                    deleteInBackground(raw)
                    status = when (exception.imageCaptureError) {
                        ImageCapture.ERROR_FILE_IO -> resources.getString(R.string.scan_error_save_photo)
                        ImageCapture.ERROR_CAMERA_CLOSED -> resources.getString(R.string.scan_error_camera_closed)
                        else -> resources.getString(R.string.scan_error_capture_retry)
                    }
        }

        // T71: focus and meter on the page first (a short wait at most), then the photo; a blurred photo gets up to two
        // more within the burst budget and the sharpest is kept. Not cancelled with the screen: a photo that was taken
        // is always handed on (onPhotoSaved keeps it across a rotation or deletes it).
        val focusPage = previewQuadAtCapture?.takeIf { !it.isDefault }
        val frame = detection
        scope.launch(NonCancellable) {
            val camera = boundCamera
            val now = SystemClock.uptimeMillis()
            val tappedRecently = now - lastTapFocusAt[0] < PreShutterFocus.HOLD_SECONDS * 1000
            if (camera != null && focusPage != null && frame != null && !tappedRecently && !disposed.get()) {
                val centre = PreShutterFocus.pageCentre(focusPage)
                val onView = PreShutterFocus.toView(centre, frame.frameWidth, frame.frameHeight, previewView.width.toFloat(), previewView.height.toFloat())
                if (onView != null && PreShutterFocus.needed(lastShutterFocus[0], centre, now)) {
                    val focused = camera.cameraControl.focusBeforeShutter(previewView, onView.first, onView.second, mainExecutor)
                    lastShutterFocus[0] = PreShutterFocus.Done(centre.first, centre.second, SystemClock.uptimeMillis(), focused == true)
                }
            }
            // R149: a manual shutter waits at most ShutterSteadyWait.MAX_WAIT_MS for a steadier frame, then fires anyway.
            if (!auto) {
                val pressedAt = SystemClock.uptimeMillis()
                while (!disposed.get()) {
                    val t = SystemClock.uptimeMillis()
                    if (!shutterWait.shouldWait(t, t - pressedAt)) break
                    delay(20)
                }
            }
            val shotStart = SystemClock.uptimeMillis()
            shutterSound.play()
            capture.shootInto(raw, mainExecutor, blink)?.let { onPhotoFailed(it); return@launch }
            var lastShotMs = SystemClock.uptimeMillis() - shotStart
            val savedAt = SystemClock.uptimeMillis()
            val shots = mutableListOf(raw)
            val scores = mutableListOf<Double?>()
            // Only scored when a burst could follow: with the flash on, no time is spent reading the photo.
            val firstBlurry = !flashMayFire && !shutterSound.required && !disposed.get() &&
                SharpestOfBurst.needsSharper(photoSharpness(raw, previewQuadAtCapture).also { scores += it })
            if (firstBlurry) status = resources.getString(R.string.scan_status_sharper_photo)
            while (!disposed.get() && SharpestOfBurst.takeAnother(firstBlurry, shots.size - 1, SystemClock.uptimeMillis() - savedAt, lastShotMs, flashMayFire, shutterSound.required)) {
                val extra = File(sessionDir, "raw_${id}_burst${shots.size}.jpg")
                val started = SystemClock.uptimeMillis()
                val failure = capture.shootInto(extra, mainExecutor)
                if (failure != null) {
                    deleteInBackground(extra)
                    if (failure is ShotTimedOut) rebindCamera()
                    break
                }
                lastShotMs = SystemClock.uptimeMillis() - started
                shots += extra
                val score = photoSharpness(extra, previewQuadAtCapture)
                scores += score
                if ((score ?: 0.0) >= PageQuality.BLUR_LIMIT) break
            }
            if (shots.size > 1) {
                val best = SharpestOfBurst.sharpest(scores)
                // A rename replaces the first photo in one step; if it fails, the first photo simply stays.
                if (best != 0) withContext(Dispatchers.IO) { shots[best].renameTo(raw) }
                shots.drop(1).forEach { if (it.exists()) deleteInBackground(it) }
            }
            onPhotoSaved()
        }
    }

    LaunchedEffect(scanState.trySample) {
        if (!scanState.trySample) return@LaunchedEffect
        scanState.trySample = false
        if (pages.size >= pageLimit) return@LaunchedEffect
        val sample = File(sessionDir, "raw_sample_${UUID.randomUUID()}.jpg")
        val quad = withContext(Dispatchers.IO) {
            runCatching {
                sessionDir.mkdirs()
                val bitmap = renderSampleScanBitmap()
                try {
                    sample.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                } finally {
                    bitmap.recycle()
                }
                runCatching { OpenCvScanProcessor.detectCrop(sample) }.getOrNull()
            }
        }
        if (quad.isFailure || !sample.exists()) {
            deleteInBackground(sample)
            status = resources.getString(R.string.intro_doc_sample_failed)
            return@LaunchedEffect
        }
        val uri = Uri.fromFile(sample)
        pages.add(uri)
        quad.getOrNull()?.let { quads[uri.toString()] = it }
        status = resources.getString(R.string.intro_doc_sample_ready)
        scanState.openReviewAt(pages.lastIndex)
    }

    LaunchedEffect(scanState.focusPoint) {
        if (scanState.focusPoint != null) {
            delay(1.seconds)
            scanState.focusPoint = null
        }
    }

    LaunchedEffect(status) {
        if (status != null) {
            // A removal message stays as long as its Undo works (six seconds, see pendingDelete).
            delay(if (pendingDelete != null && status == undoStatus) 6.seconds else 3.seconds)
            status = null
        }
    }

    LaunchedEffect(autoCaptureActive) { if (!autoCaptureActive) countdownNumber = 0 }

    LaunchedEffect(autoCaptureSignal) {
        if (autoCaptureSignal > 0 && autoShotStarts(
                autoCapture, scanState.reviewing,
                shutterEnabled(scanState.barcodeMode, scanState.capturing, retaking, pages.size, pageLimit, imageCapture != null)
            )
        ) {
            scanState.markAutoHintSeen()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            // auto = true (F602): an automatic shot already waited for a steady, sharp frame; it used to take the
            // manual shutter's extra steady wait as well.
            capturePage(auto = true)
        } else if (autoCaptureSignal > 0) {
            // The gate disarmed when it signalled; this shot was dropped (already capturing, reviewing, page limit,
            // or the camera is being bound again after a photo it never answered), so
            // arm it again, or it would refuse the same page as "already taken" and no page would be saved.
            analyzer.rearm()
        }
    }

    // Re-keyed on `reviewing`: the camera is released while the review step is up, so the preview and
    // OpenCV analysis stop costing battery behind a screen that doesn't show them, and bound again after.
    // Saved, so a rotation (no transition) does not wait again.
    var enterSettled by rememberSaveable { mutableStateOf(false) }
    val motionEnabled = rememberMotionEnabled()
    // Counts binding requests. CameraX answers each one later on the main thread, and an answer to an out-of-date request
    // (the review step opened, HD toggled, a retry) must not bind the camera behind the screen that replaced it.
    val bindGeneration = remember { AtomicInteger() }
    // The one observer of the camera's state, so a rebind replaces it instead of piling up another.
    val cameraStateWatch = remember { CameraStateWatch() }
    // With two streams only, QR mode and page mode bind different streams, so a mode change binds again then.
    LaunchedEffect(permissionGranted, lifecycleOwner, scanState.reviewing, retryTrigger, scanState.hdCapture, cameraSetup, if (cameraSetup.allStreams) null else scanState.barcodeMode) {
        val generation = bindGeneration.incrementAndGet()
        val setup = cameraSetup
        val hdNow = scanState.hdCapture && setup.highResolution
        val qrOnly = scanState.barcodeMode
        if (!permissionGranted) return@LaunchedEffect
        val releaseCamera = {
            cameraStateWatch.stop()
            cameraProvider?.unbindAll()
            if (boundCamera != null) CameraReopen.onReleased()
            imageCapture = null
            boundCamera = null
            boundUseCases = emptyList()
        }
        if (scanState.reviewing) {
            releaseCamera()
            return@LaunchedEffect
        }
        val future = ProcessCameraProvider.getInstance(context.applicationContext)
        // Binding the camera holds the main thread for several frames. Done while the screen was still animating in,
        // it made the opening stutter (owner, 2026-11-16), so the first bind waits for the transition to finish.
        if (!enterSettled) {
            if (motionEnabled) delay(CameraEnterDuration + 20L)
            enterSettled = true
        }
        // Some Galaxy phones stop delivering frames when the camera is bound again before it has closed: release it now
        // and wait for the close (oem-camera-2, CameraReopen). Every other phone binds straight away, as before.
        if (CameraReopen.needsFullClose()) {
            if (boundCamera != null) releaseCamera()
            delay(CameraReopen.pauseMs())
        }
        future.addListener({
            // The screen may have been left, or this request replaced by a newer one, before the provider became ready.
            if (disposed.get() || generation != bindGeneration.get()) return@addListener
            runCatching {
                val provider = future.get()
                if (disposed.get()) {
                    provider.unbindAll()
                    return@addListener
                }
                if (generation != bindGeneration.get()) return@addListener
                cameraProvider = provider
                // The same 4:3 field of view for preview, capture and analysis, so what the overlay outlines is what is saved.
                val selector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()
                val preview = Preview.Builder().setResolutionSelector(selector).build().also { it.surfaceProvider = previewView.surfaceProvider }
                // Standard: about 12 MP, enough for the 3400 px the pipeline keeps, with no extra shutter lag, disk or
                // decode time. HD: up to about 48 MP where the sensor offers it (a closest-lower rule, so a 12 MP phone
                // stays at 12 MP), preferring resolution over capture rate, with the quality capture mode and quality 98.
                // The extra pixels are kept: the page is cut out of a larger photo, so small print stays sharp.
                val captureSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            // 4096x3072, not 4000x3000: the closest-lower rule skipped a 4096x3072 camera's full size and
                            // took 3456x2592, a third fewer pixels (measured on the owner's phone, see CaptureSizes).
                            if (hdNow) android.util.Size(CaptureSizes.HD_WIDTH, CaptureSizes.HD_HEIGHT)
                            else android.util.Size(CaptureSizes.STANDARD_WIDTH, CaptureSizes.STANDARD_HEIGHT),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .apply { if (hdNow) setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE) }
                    .build()
                val capture = ImageCapture.Builder()
                    .setResolutionSelector(captureSelector)
                    // Quality mode for every capture (2026-11-18; standard used the low-latency mode). In low-latency mode
                    // CameraX takes the frame without the focus and exposure pre-capture sequence and may skip the
                    // camera's multi-frame noise reduction, so a page caught while focus was still settling came out soft.
                    // Auto-capture already waits for a steady, sharp page, so the extra few hundred milliseconds cost
                    // little. Quality 97: at 95 the strokes of small print showed JPEG ringing after the filters.
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(if (hdNow) 98 else 97)
                    .build()
                // Live detection stays bounded at 4:3 1280x960 (or the nearest lower size the camera offers): the detector
                // scales every frame down to 900 px anyway, so a larger stream only costs conversion time and memory.
                // Capture keeps its own high-resolution selector, so this does not shrink saved pages.
                val analysisSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(android.util.Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(analysisSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, frameAnalyzer) }

                provider.unbindAll()
                if (disposed.get() || generation != bindGeneration.get()) return@addListener

                // Tablets and Chromebooks may only have a front or external camera; any camera beats none.
                val cameraSelector = when {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> CameraSelector.Builder().build()
                }
                // Two streams only (CameraSetup): the photo when scanning pages, the detection frames in QR mode.
                val useCases = when {
                    setup.allStreams -> listOf(preview, capture, analysis)
                    qrOnly -> listOf(preview, analysis)
                    else -> listOf(preview, capture)
                }
                val camera = provider.bindToLifecycle(lifecycleOwner, cameraSelector, *useCases.toTypedArray())
                scanState.frontCamera = camera.cameraInfo.lensFacing == CameraSelector.LENS_FACING_FRONT
                // R176: the outline is laid over the preview in the analysed frame's shape; if the two streams came out
                // in different shapes (both ask for 4:3, with fallback) the outline is offset. Said once in the log.
                if (analysis in useCases) {
                    val p = preview.resolutionInfo?.resolution
                    val a = analysis.resolutionInfo?.resolution
                    if (p != null && a != null && !OverlayMapping.sameShape(p.width, p.height, a.width, a.height)) {
                        Log.w("ScanProCamera", "Preview ${p.width}x${p.height} and analysis ${a.width}x${a.height} differ in shape; the outline may be offset")
                    }
                }
                // STANDARD_PHOTO exists only because HD was refused with three streams: not kept, so the next open tries HD again.
                CameraSetup.working = if (setup == CameraSetup.STANDARD_PHOTO) CameraSetup.FULL else setup
                // On a 12 MP camera HD asks for nothing more than standard: the switch would do nothing, so it goes.
                // An empty list means the camera could not be asked: keep the switch then. Gone too once this camera
                // has refused high-resolution photos (CameraSetup).
                val sizes = CaptureSizes.jpegSizes(provider, cameraSelector)
                scanState.hdOffered = CaptureSizes.hdOffer(sizes)
                Log.d(
                    "ScanProAnalyzer",
                    "Camera setup $setup, HD on=$hdNow offered=${scanState.hdOffered}; JPEG sizes (incl. high-res): ${CaptureSizes.describe(sizes)}; " +
                        "max-resolution mode: ${CaptureSizes.describe(CaptureSizes.maxResolutionSizes(provider, cameraSelector))}"
                )
                imageCapture = capture.takeIf { it in useCases }
                scanState.hasFlash = camera.cameraInfo.hasFlashUnit()
                boundCamera = camera
                boundUseCases = useCases
                cameraError = null
                // No detection frames, so nothing updates the guidance: say what to do instead of "point at a document".
                if (!setup.allStreams && !qrOnly) { liveHintShown = R.string.scan_guidance_no_live_outline; liveGuidance = resources.getString(R.string.scan_guidance_no_live_outline) }
                // Errors after binding (another app took the camera, device policy, a fold closing) arrive here.
                val openTracker = CameraOpenTracker()
                cameraStateWatch.watch(camera.cameraInfo.cameraState, lifecycleOwner) { state ->
                    if (openTracker.onState(state.type == CameraState.Type.OPEN)) cameraOpenTick++
                    val error = state.error
                    // The camera's driver refused these streams although CameraX accepted them: try the same setup once
                    // more (a passing stream error), then bind a smaller one (R109, CameraErrorRecovery).
                    val step = error?.let { errorRecovery.onStateError(setup, hdNow && (setup.allStreams || !qrOnly), it.code) }
                    if (step != null && step != CameraErrorRecovery.Step.ShowError && generation == bindGeneration.get() && !disposed.get()) {
                        Log.w("ScanProCamera", "Camera error ${error?.code} on setup $setup: $step")
                        cameraStateWatch.stop()
                        when (step) {
                            CameraErrorRecovery.Step.RetrySame -> retryTrigger++
                            is CameraErrorRecovery.Step.StepDown -> cameraSetup = step.setup
                            CameraErrorRecovery.Step.DropHd -> scanState.hdCapture = false
                            else -> Unit
                        }
                        return@watch
                    }
                    cameraError = if (error == null) null else when (error.code) {
                        CameraState.ERROR_CAMERA_IN_USE,
                        CameraState.ERROR_MAX_CAMERAS_IN_USE -> resources.getString(R.string.scan_error_camera_in_use)
                        CameraState.ERROR_CAMERA_DISABLED -> resources.getString(R.string.scan_error_camera_disabled)
                        CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> resources.getString(R.string.scan_error_camera_dnd)
                        CameraState.ERROR_STREAM_CONFIG -> resources.getString(R.string.scan_error_camera_stream)
                        else -> if (error.type == CameraState.ErrorType.CRITICAL) resources.getString(cameraErrorText(R.string.scan_error_camera_stopped, offerCompat)) else null
                    }
                }
                camera.cameraInfo.zoomState.value?.let { scanState.maxZoomRatio = it.maxZoomRatio }
                val exposureState = camera.cameraInfo.exposureState
                if (exposureState.isExposureCompensationSupported) {
                    scanState.exposureMin = exposureState.exposureCompensationRange.lower
                    scanState.exposureMax = exposureState.exposureCompensationRange.upper
                    scanState.exposureIndex = exposureState.exposureCompensationIndex.coerceIn(scanState.exposureMin, scanState.exposureMax)
                    val step = exposureState.exposureCompensationStep
                    darkRoom = DarkRoomExposure(DarkRoomExposure.stepsPerEv(step.numerator, step.denominator), scanState.exposureMin, scanState.exposureMax)
                } else {
                    darkRoom = null
                    scanState.exposureMin = 0
                    scanState.exposureMax = 0
                    scanState.exposureIndex = 0
                }
            }.onFailure { failure ->
                // No stream combination this camera supports (CameraSetup): try a smaller setup before giving up.
                val smaller = if (CameraSetup.canStepDownFrom(failure)) setup.next(hdNow) else null
                if (smaller == null && hdNow && !qrOnly && CameraSetup.canStepDownFrom(failure) && generation == bindGeneration.get() && !disposed.get()) {
                    // The smallest setup refused HD's size: HD off (the switch stays, R191) and bind again.
                    Log.w("ScanProCamera", "Camera refused HD on setup $setup, HD off", failure)
                    scanState.hdCapture = false
                } else if (smaller != null && generation == bindGeneration.get() && !disposed.get()) {
                    Log.w("ScanProCamera", "Camera refused setup $setup, trying $smaller", failure)
                    cameraSetup = smaller
                } else {
                    cameraError = resources.getString(cameraErrorText(R.string.scan_error_camera_open, offerCompat))
                }
            }
        }, mainExecutor)
    }

    // Volume keys take a photo while this screen can; presses arrive from the activity.
    // The screen is not restarted on rotation, so the camera must be told the new rotation (see followDisplayRotation).
    DisposableEffect(boundUseCases) {
        val stop = if (boundUseCases.isEmpty()) ({}) else followDisplayRotation(context, previewView, boundUseCases)
        onDispose(stop)
    }
    DisposableEffect(scanState.reviewing, scanState.barcodeMode, permissionGranted) {
        HardwareShutter.active = permissionGranted && !scanState.reviewing && !scanState.barcodeMode
        onDispose { HardwareShutter.active = false }
    }
    val shutterPresses by HardwareShutter.presses.collectAsState()
    LaunchedEffect(shutterPresses) {
        if (shutterPresses > 0 && HardwareShutter.active && !scanState.capturing && (retaking || pages.size < pageLimit)) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            capturePage()
        }
    }

    // 17: a level bubble from the accelerometer, so an oblique angle shows before the capture.
    var tilt by remember { mutableStateOf(Offset.Zero) }
    val levelShowing = scanState.showLevel && permissionGranted && !scanState.barcodeMode && !scanState.reviewing && scanState.scanMode != ScanMode.ID_CARD
    DisposableEffect(levelShowing) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accelerometer = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            private var sx = 0f
            private var sy = 0f
            override fun onSensorChanged(event: SensorEvent) {
                // Degrees of lean along each axis; smoothed so the bubble glides.
                val x = Math.toDegrees(atan2(event.values[0].toDouble(), event.values[2].toDouble().coerceAtLeast(0.01))).toFloat()
                val y = Math.toDegrees(atan2(event.values[1].toDouble(), event.values[2].toDouble().coerceAtLeast(0.01))).toFloat()
                sx += (x - sx) * 0.2f
                sy += (y - sy) * 0.2f
                tilt = Offset(sx, sy)
            }
            // Only the readings matter for the bubble level; a change in the sensor's accuracy needs no reaction.
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { /* the level only needs the readings */ }
        }
        // Registered only while the bubble is on screen: at SENSOR_DELAY_UI the callback runs dozens of
        // times a second, which is pure waste while nothing shows the readings.
        if (levelShowing && accelerometer != null) sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensors?.unregisterListener(listener) }
    }

    DisposableEffect(Unit) {
        onDispose {
            scanState.overflowOpen = false
            disposed.set(true)
            bindGeneration.incrementAndGet()
            cameraStateWatch.stop()
            cameraProvider?.unbindAll()
            if (boundCamera != null) CameraReopen.onReleased()
            analysisExecutor.shutdownNow()
            barcodeAnalyzer.close()
            // Leaving without Done discards the session's captures. A rotation recreates the screen
            // with the same saved pages, so keep the files then.
            val changingConfigurations = (context as? Activity)?.isChangingConfigurations == true
            // Review M1: the system destroying the activity (saved state restores the pages) is not a leave.
            val activityRecreating = activityDestroyedWithoutFinishing(context.findActivity())
            // R332: edits made in the last moment before leaving (the write waits for them to settle) are written now, when
            // the pages stay on disk to be picked up again: kept for Undo, or the screen closed without Done or Discard.
            val deleting = !discardDeferred.get() && !releaseClaimOnDispose(scanState.completed, changingConfigurations, retakeOfPage == null && !appending) &&
                shouldDeleteCaptureSession(scanState.completed, changingConfigurations, discardRequested.get(), lifecycleOwner.lifecycle.currentState, activityRecreating)
            if (!deleting && !scanState.completed && !changingConfigurations) {
                SessionReviewWriter.write(
                    sessionDir,
                    sessionReviewStateOf(
                        pages.toList(), quads.toMap(), filters.toMap(), adjustments.toMap(), scanState,
                        sessionFilter = sessionFilter,
                        fallbackFilter = defaultFilter ?: scanState.scanMode.defaultFilter,
                        fallbackAdjustments = newPageAdjustments,
                        googlePageKeys = googlePageKeys,
                    )
                )
            }
            // Up to a hundred large JPEGs: not on the main thread during the exit animation.
            if (discardDeferred.get()) {
                // The Undo holder claimed the session when Discard was chosen; this screen lets go of it.
                ScanSessionClaims.release(sessionId, ScanSessionClaims.SCREEN)
            } else if (releaseClaimOnDispose(scanState.completed, changingConfigurations, retakeOfPage == null && !appending)) {
                // Done: the saving work holds the folder now (claimed when it was queued), so a scan whose save fails is
                // listed under "Unsaved scans" instead of staying held by this screen until the process ends.
                ScanSessionClaims.release(sessionId, ScanSessionClaims.SCREEN)
            } else if (shouldDeleteCaptureSession(scanState.completed, changingConfigurations, discardRequested.get(), lifecycleOwner.lifecycle.currentState, activityRecreating)) {
                Thread {
                    sessionDir.deleteRecursively()
                    ScanSessionClaims.release(sessionId, ScanSessionClaims.SCREEN)
                }.start()
            }
            analyzer.close()
        }
    }

    // Photos finished by the previous incarnation of this screen while it was being rotated.
    LaunchedEffect(sessionId) {
        lateCaptures.collect { waiting ->
            val late = waiting[sessionId] ?: return@collect
            lateCaptures.update { it - sessionId }
            late.map(Uri::parse).forEach { uri ->
                when {
                    pages.contains(uri) -> Unit
                    pages.size < pageLimit -> pages.add(uri)
                    // No room for it any more: a photo nobody will see must not stay in the session folder.
                    else -> uri.path?.let { deleteInBackground(File(it)) }
                }
            }
        }
    }

    // Clear out old sessions (once per app process): empty ones after a day, never-saved scans after 30 days.
    LaunchedEffect(Unit) {
        if (!oldSessionsCleaned) {
            oldSessionsCleaned = true
            withContext(Dispatchers.IO) {
                // The shared sweep: scans never saved are kept 30 days (problem 8), sessions a screen holds are left alone.
                CacheCleaner.sweepSessions(scannerSessionRoot(context), System.currentTimeMillis(), TrashClock.jumpedAhead(context))
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Granted in Settings and came back: the panel must go without a tap.
                permissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(scanState.flashMode, boundCamera, scanState.hasFlash, cameraOpenTick) {
        // torchEnabled follows flashMode and hasFlash, this effect's keys, so Torch applies the moment it is picked.
        // cameraOpenTick re-applies it when the same camera opens again (flash-2); enableTorch is idempotent.
        if (scanState.hasFlash) boundCamera?.cameraControl?.enableTorch(torchEnabled)
        imageCapture?.flashMode = FlashSupport.captureFlashMode(scanState.flashMode, scanState.hasFlash)
    }

    // snapshotFlow, not effect keys: a pinch changes the zoom every frame, and re-keying the effect on it
    // cancelled and restarted a coroutine per frame. One effect per camera now watches the values instead.
    // cameraOpenTick as for the torch: a camera that opens again starts at 1x and no exposure change, while the zoom chip
    // and the slider still showed what was chosen (F886).
    LaunchedEffect(boundCamera, cameraOpenTick) {
        val camera = boundCamera ?: return@LaunchedEffect
        snapshotFlow { scanState.zoomRatio.coerceIn(1f, scanState.maxZoomRatio) }.collectLatest { camera.cameraControl.setZoomRatio(it) }
    }

    LaunchedEffect(boundCamera, cameraOpenTick) {
        val camera = boundCamera ?: return@LaunchedEffect
        snapshotFlow { Triple(scanState.exposureIndex, scanState.exposureMin, scanState.exposureMax) }.collectLatest { (index, min, max) ->
            if (min < max) camera.cameraControl.setExposureCompensationIndex(index.coerceIn(min, max))
        }
    }

    // The page strip's thumbnails are kept here, above the review's early return, not in the strip: the strip leaves
    // the screen whenever the review opens and moves to the side panel when the phone turns, and each time it rendered
    // every thumbnail again from the full photos while the camera was starting up.
    val stripThumbnails = remember { capturedStripCache() }

    // Another kind of scan was tapped with pages taken (F1004): a [ScanMode] name or [WANTED_QR], until the sheet is answered.
    var wantedMode by rememberSaveable { mutableStateOf<String?>(null) }
    wantedMode?.takeIf { pages.isNotEmpty() && !scanState.reviewing }?.let { wanted ->
        val target = ScanMode.entries.firstOrNull { it.name == wanted }
        ModeSwitchSheet(
            modeName = stringResource(target?.labelRes ?: R.string.scan_qr_code), pages = pages.size,
            onSave = {
                wantedMode = null
                val route = quitSaveRoute(
                    idCardNeedsComposing(scanState.scanMode == ScanMode.ID_CARD, scanState.idKind, scanState.idComposite != null, cardPages().size, retakeOfPage != null),
                    scanState.scanMode == ScanMode.ID_CARD && pages.any { it.toString() in idCropJobs }
                )
                if (route == QuitSaveRoute.FINISH_FIRST) finishScan(save = true) else saveReviewed()
            },
            onDelete = {
                wantedMode = null
                (earlierDeletes.drain() + listOfNotNull(pendingDelete)).forEach { deleteInBackground(File(it.uri.path.orEmpty())) }
                pendingDelete = null
                undoStatus = null
                val keys = pages.map { it.toString() }.toSet()
                pages.clear()
                keys.forEach { quads.remove(it); filters.remove(it); adjustments.remove(it); quality.remove(it) }
                scanState.idComposite = null
                scanState.bookHalves = emptyList()
                // Every photo of the session, a card's two sides kept beside its page included.
                sessionDir.listFiles { f -> f.isFile && f.extension.equals("jpg", ignoreCase = true) }?.forEach(::deleteInBackground)
                if (target == null) scanState.selectQrMode() else scanState.selectScanMode(target)
                status = resources.getString(if (target == null) R.string.scan_hint_qr else modeHint(target, scanState.idKind))
            },
            onDismiss = { wantedMode = null }
        )
    }

    // "Discard these pages?" when leaving with pages not saved; shown over the camera and over the review.
    val quitDialog: @Composable () -> Unit = {
        if (scanState.confirmQuit) {
            val count = pages.size
            val undoable = onDiscardForUndo != null && retakeOfPage == null && !appending && pages.isNotEmpty()
            val saveAction = {
                scanState.confirmQuit = false
                // An ID card needs Done's preparation (both sides onto one page, crops found) before it is saved.
                val route = quitSaveRoute(
                    idCardNeedsComposing(scanState.scanMode == ScanMode.ID_CARD, scanState.idKind, scanState.idComposite != null, cardPages().size, retakeOfPage != null),
                    scanState.scanMode == ScanMode.ID_CARD && pages.any { it.toString() in idCropJobs }
                )
                if (route == QuitSaveRoute.FINISH_FIRST) finishScan(save = true) else saveReviewed()
            }
            val discardAction = {
                scanState.confirmQuit = false
                if (undoable) {
                    // The pages are deleted only when the Undo message on the next screen runs out.
                    (earlierDeletes.drain() + listOfNotNull(pendingDelete)).forEach { deleteInBackground(File(it.uri.path.orEmpty())) }
                    pendingDelete = null
                    discardDeferred.set(true)
                    onDiscardForUndo!!(sessionId, pages.size)
                    (boundUseCases.firstOrNull { it is ImageAnalysis } as? ImageAnalysis)?.clearAnalyzer()
                    onClose()
                } else closeScreen()
            }
            // S10: save (filled) or discard (red outline); swiping the sheet away keeps scanning.
            DecisionSheet(
                title = stringResource(R.string.scan_quit_title),
                body = pluralStringResource(R.plurals.scan_quit_body_pages, count, count),
                header = if (undoable) ({ Text(stringResource(R.string.scan_quit_undo_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }) else null,
                actions = listOf(
                    DecisionAction(pluralStringResource(R.plurals.scan_quit_save_pages, count, count), DecisionStyle.PRIMARY, "quit_save", saveAction),
                    DecisionAction(stringResource(R.string.scan_quit_discard), DecisionStyle.DESTRUCTIVE, "quit_discard", discardAction)
                ),
                onDismiss = { scanState.confirmQuit = false }
            )
        }
    }

    // Asked every time a two-sided ID card is finished, over the camera or the review.
    if (scanState.idFinish != null && scanState.idCopies == 0 && idAsksForCopies()) {
        IdCopiesDialog(
            onChoose = scanState::answerIdCopies,
            onDismiss = { if (scanState.closeIdCopies()) status = resources.getString(R.string.scan_status_id_ready) }
        )
    }

    // S18: the ID page preview; Save draws exactly what it shows.
    idPreview?.let { request ->
        IdPreviewDialog(
            sides = request.sides,
            state = request.state,
            confirmLabel = stringResource(if (request.relayout) R.string.common_apply else R.string.id_preview_save),
            onConfirm = { chosen -> idPreview = null; composeIdPages(request, chosen.sheet) },
            onClose = { idPreview = null },
            onCropSide = if (request.photos.size == request.sides.size) ({ side -> request.cropping = side }) else null,
        )
        // F1008: a side's own crop, on its photo; the page is drawn again with it at once.
        request.cropping?.let { side ->
            val photo = request.photos[side]
            CropEditorDialog(
                sourcePath = photo.absolutePath,
                initial = request.crops.getOrNull(side) ?: CropQuad.DEFAULT,
                onDismiss = { request.cropping = null },
                onConfirm = { crop ->
                    request.cropping = null
                    scope.launch {
                        val cut = withContext(Dispatchers.Default) {
                            runCatching { ImageProcessor.cropSourceToBitmap(photo, crop, IdShare.SCAN_SIDE_MAX) }.getOrNull()
                        }
                        if (cut == null) Toast.makeText(context, R.string.id_layout_failed, Toast.LENGTH_LONG).show()
                        else {
                            request.recrop(side, crop, cut)
                            quads[Uri.fromFile(File(sessionDir, photo.name)).toString()] = crop
                        }
                    }
                },
            )
        }
    }

    // Photos from another app being copied in: a plain progress screen, not the camera or its permission panel.
    if (importingIncoming) {
        IncomingImportProgress()
        return
    }
    // The Google AI Scanner's pages being checked ("If needed"), then saved or shown in the review: the same progress
    // screen, not the camera. Back still asks whether to discard them.
    if (googlePagesSettling(incomingFromGoogle, googleSettling, scanState.reviewing)) {
        IncomingImportProgress(stringResource(R.string.scan_status_checking_pages))
        quitDialog()
        return
    }

    // Pages already taken (restored after the system closed the app, which also takes back a one-time camera
    // permission) go to the review, which needs no camera: the permission panel used to hide them, Back did nothing
    // and its Cancel deleted every page without asking.
    if (!permissionGranted && pages.isEmpty()) {
        val activity = context.findActivity()
        val askable = activity == null || cameraPermissionAskable(
            askedBefore = permissionRefused,
            rationale = ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        )
        PermissionPanel(
            askable = askable,
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onFallback = if (offerCompat) onFallbackScanner else null,
            onClose = onClose
        )
        return
    }

    if ((scanState.reviewing || !permissionGranted) && pages.isNotEmpty()) {
        val reviewBackToCamera = reviewBackOpensCamera(
            cameraAllowed = permissionGranted,
            // Also a Google scan picked up again from Unsaved scans.
            fromGoogle = incomingFromGoogle || resumedReview.value?.googlePages.orEmpty().isNotEmpty(),
            onlyGooglePages = pages.all { it.toString() in googlePageKeys }
        )
        // Every page came from Google's scanner: Add page and Retake open it again, not the ScanAnyTime camera.
        val reviewViaGoogle = reviewReopensGoogleScanner(
            allPagesFromGoogle = pages.all { it.toString() in googlePageKeys },
            canAskGoogle = onGoogleScanForReview != null
        )
        // Macrobenchmark only: marks the review as shown (a trace section, no behaviour).
        LaunchedEffect(Unit) { ShutterTrace.end(ShutterTrace.TO_REVIEW) }
        // W2-A: the two side photos of a composed ID card are kept in the session folder, so either can be shot again alone.
        val idSidesKept by produceState(false, scanState.idComposite, scanState.processing) {
            value = scanState.idComposite != null && withContext(Dispatchers.IO) { idSidesOnFile(sessionDir) }
        }
        val composedKey = scanState.idComposite
        val onRetakeIdSide: ((Boolean) -> Unit)? = if (!reviewViaGoogle && scanState.idKind == IdCardKind.BOTH_SIDES && idSidesKept && composedKey != null &&
            pages.getOrNull(scanState.reviewIndex)?.toString() == composedKey
        ) { front ->
            scope.launch {
                // I2: Done and Save are held (the review's "processing") while the pages are swapped, so a save cannot run
                // on a list that is half changed.
                scanState.holdProcessing {
                    val composedFile = File(Uri.parse(composedKey).path.orEmpty())
                    // I1: the composed page goes in this same IO step, before the pages change on screen and not on a
                    // background thread afterwards.
                    val sideCrops = withContext(Dispatchers.IO) { idSideCrops(sessionDir) }
                    val sides = withContext(Dispatchers.IO) { restoreIdSidesDroppingComposite(sessionDir, composedFile) }
                        ?: return@holdProcessing
                    // A scan picked up again knows the sides' crops only from the file kept beside them.
                    sides.forEachIndexed { i, side -> Uri.fromFile(side).toString().let { if (quads[it] == null) sideCrops[i]?.let { crop -> quads[it] = crop } } }
                    val composed = pages.firstOrNull { it.toString() == composedKey }
                    // S18: with separate pages the back's own page goes too; the next Done asks about copies again.
                    val extraIdPages = separateIdPages(pages, composed, scanState.bookHalves, scanState.idSealed)
                    // The two sides are the pages again (front, back) and the next shot replaces the chosen one in place;
                    // Done puts the pair on one page as before.
                    val at = pages.indexOf(composed).coerceAtLeast(0)
                    pages.removeAll(listOfNotNull(composed) + extraIdPages)
                    pages.addAll(at.coerceIn(0, pages.size), sides.map { Uri.fromFile(it) })
                    if (composed != null) {
                        quads.remove(composed.toString()); filters.remove(composed.toString()); adjustments.remove(composed.toString())
                    }
                    scanState.idComposite = null
                    scanState.bookHalves = scanState.bookHalves - extraIdPages.map { it.toString() }.toSet()
                    extraIdPages.forEach { deleteInBackground(File(it.path.orEmpty())) }
                    scanState.retakeIndex = at + if (front) 0 else 1
                    status = resources.getString(if (front) R.string.ux3_review_status_retake_front else R.string.ux3_review_status_retake_back)
                    scanState.reviewing = false
                }
            }
            Unit
        } else null
        // The pages the ID card is on (one, or two with separate pages): "Card layout" lays the kept sides out again.
        val shownPage = pages.getOrNull(scanState.reviewIndex)
        val onCardLayout: (() -> Unit)? = if (onRetakeIdSide != null ||
            (idSidesKept && composedKey != null && scanState.idKind == IdCardKind.BOTH_SIDES && shownPage in separateIdPages(pages, null, scanState.bookHalves, scanState.idSealed)) ||
            (idSidesKept && !reviewViaGoogle && composedKey != null && scanState.idKind == IdCardKind.ONE_SIDE && shownPage?.toString() == composedKey)
        ) ::openCardLayout else null
        // Keyed on the ID page: once the sides are one page, or that page is laid out again, the review starts afresh on it.
        androidx.compose.runtime.key(composedKey) {
        ScanReviewScreen(
            pages = pages,
            quads = quads,
            filters = filters,
            adjustments = adjustments,
            autoChanged = autoChanged,
            newPageAdjustments = newPageAdjustments,
            forText = scanState.scanMode == ScanMode.TEXT,
            quality = quality,
            onCropEdited = { key -> quality[key]?.let { if (PageIssue.CHECK_EDGES in it) quality[key] = it - PageIssue.CHECK_EDGES } },
            defaultFilter = sessionFilter ?: defaultFilter ?: scanState.scanMode.defaultFilter,
            onDefaultFilterChange = { sessionFilter = it },
            index = scanState.reviewIndex,
            processing = scanState.processing,
            onIndexChange = { scanState.reviewIndex = it },
            onAdd = {
                if (reviewViaGoogle) onGoogleScanForReview?.invoke(GoogleReviewRequest.Append((pageLimit - pages.size).coerceAtLeast(1)))
                else scanState.leaveReviewForCamera()
            },
            // Without the camera there is nothing to go back to (Back did nothing here): it asks to discard instead, as
            // closing the camera does. Photos from another app are often reviewed this way, with the camera never allowed.
            // The same for the Google AI Scanner's pages while none was shot here: Back asks, it does not open a camera
            // the person never used.
            onBack = { if (reviewBackToCamera) scanState.leaveReviewForCamera() else requestClose() },
            backToCamera = reviewBackToCamera,
            // Both sides not on their page yet (the review opened from the strip, or after one side was shot again): the
            // same question and page as the camera's Done.
            onDone = { if (idAsksForCopies() && idPageFailedFor != pages.toList()) finishScan() else saveReviewed() },
            notice = reviewNotice,
            onNoticeShown = { reviewNotice = null },
            saveAnyway = openedForFlagged && pages.any { quality[it.toString()].orEmpty().isNotEmpty() },
            onRetakeIdSide = onRetakeIdSide,
            onCardLayout = onCardLayout,
            onRetake = retake@{
                if (reviewViaGoogle) {
                    // The review stays: Google's scanner opens over it, and cancelling there comes back to it as it was. It used to
                    // be closed here, which showed the app's own camera instead.
                    onGoogleScanForReview?.invoke(GoogleReviewRequest.Retake(scanState.reviewIndex.coerceIn(0, pages.lastIndex)))
                    return@retake
                } else if (scanState.idComposite != null && pages.getOrNull(scanState.reviewIndex)?.toString() == scanState.idComposite) {
                    // The composed ID page can only be shot again as a whole: both sides, front first.
                    val composed = pages[scanState.reviewIndex]
                    val extraIdPages = separateIdPages(pages, composed, scanState.bookHalves, scanState.idSealed)
                    scanState.bookHalves = scanState.bookHalves - extraIdPages.map { it.toString() }.toSet()
                    extraIdPages.forEach { deleteInBackground(File(it.path.orEmpty())) }
                    pages.removeAll(listOf(composed) + extraIdPages)
                    quads.remove(composed.toString())
                    deleteInBackground(File(composed.path.orEmpty()))
                    scanState.idComposite = null
                    scanState.retakeIndex = -1
                    status = resources.getString(R.string.scan_status_id_retake)
                } else {
                    scanState.retakeIndex = scanState.reviewIndex.coerceIn(0, pages.lastIndex)
                    status = resources.getString(R.string.scan_status_retaking_page, scanState.retakeIndex + 1)
                }
                scanState.reviewing = false
            },
            name = scanState.documentName,
            suggestedName = suggestedName.takeIf { namingOffered },
            // A page shot again for a saved document keeps that document's name.
            onNameChange = if (retakeOfPage == null && !appending) ({ scanState.documentName = it }) else null,
            folder = scanState.documentFolder,
            folders = folders,
            suggestedFolder = suggestedFolder.takeIf { namingOffered },
            onFolderChange = if (retakeOfPage == null && !appending) ({
                scanState.documentFolder = it
                saveDefaultsApplied = true
                prefs.edit { putString(LAST_SAVE_FOLDER_KEY, it) }
            }) else null,
            saveAsImages = scanState.saveAsImages,
            onSaveAsImagesChange = if (imagesFormatOffered()) ({
                scanState.saveAsImages = it
                prefs.edit { putBoolean(LAST_SAVE_AS_IMAGES_KEY, it) }
            }) else null,
            onRotated = { turned ->
                // The inspector keeps one result per file, found on the photo the way up it was then, and Save falls
                // back to its outline for a page that has none yet (a gallery pick not shown in the review): drop it
                // for the turned photos, and find it again now on the turned photo so Save need not wait for it.
                val stale = turned.mapTo(HashSet()) { File(it.path.orEmpty()).absolutePath }
                inspector.retain(pages.mapTo(HashSet()) { File(it.path.orEmpty()).absolutePath } - stale)
                scope.launch {
                    turned.forEach { page ->
                        if (pages.contains(page) && quads[page.toString()] == null) inspector.of(File(page.path.orEmpty()))
                    }
                }
                // Their strip thumbnails go too: a page with no outline yet, or uncropped, keeps its key when turned.
                val turnedKeys = turned.map { "$it#" }
                stripThumbnails.snapshot().keys
                    .filter { k -> turnedKeys.any { k.startsWith(it) } }
                    .forEach { stripThumbnails.remove(it) }
            }
        )
        }
        quitDialog()
        return
    }

    // The camera is dark whatever the app theme: light clock and battery until it goes (or the review takes its place).
    LightBarIcons()
    // The scanner's chrome uses the dark theme's surfaces whatever the app theme, so the preview reads as the content.
    val scanLine = ScanProTheme.colors.scanLine
        // The hint / Undo chip. Portrait: in the dark band above the viewfinder, where the live guidance pill sits (that
        // pill is hidden while a hint shows), so it neither covers the outline nor resizes the frame. Landscape: in the panel.
        val statusChip: @Composable (Modifier) -> Unit = { modifier ->
        Surface(
            shape = RoundedCornerShape(50),
            // Dark like the guidance pill: it can sit over the camera image on shorter screens.
            color = Color.Black.copy(alpha = 0.6f),
            modifier = modifier
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp).semantics { liveRegion = LiveRegionMode.Polite }
                )
                pendingDelete?.takeIf { status == undoStatus }?.let { deleted ->
                    // Undo puts the page back where it was, with its outline, filter and sliders.
                    TextButton(onClick = {
                        val at = deleted.index.coerceAtMost(pages.size)
                        pages.add(at, deleted.uri)
                        scanState.shiftRetakeAfterInsert(at)
                        val key = deleted.uri.toString()
                        deleted.quad?.let { quads[key] = it }
                        deleted.filter?.let { filters[key] = it }
                        deleted.adjustments?.let { adjustments[key] = it }
                        if (deleted.wasComposite) {
                            // With another card begun meanwhile it comes back as a finished page.
                            if (cardPages().isEmpty() && scanState.idComposite == null) scanState.idComposite = key
                            else { scanState.bookHalves = scanState.bookHalves + key; scanState.idSealed = scanState.idSealed + key }
                        }
                        // The removal before this one (D04) can be undone next, with its own message.
                        pendingDelete = earlierDeletes.pop()
                        status = pendingDelete?.let { resources.getString(R.string.scan_status_page_removed, it.index + 1) }
                            ?: resources.getString(R.string.scan_status_page_restored, at + 1)
                        if (pendingDelete != null) undoStatus = status
                    }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text(stringResource(R.string.common_undo), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
    Box(
        Modifier
            .fillMaxSize()
            .background(CameraBackdrop)
            .onGloballyPositioned { screenOrigin = it.positionInRoot(); screenSize = it.size }
    ) {
        // Pinch to zoom. A touch that ever had two fingers down is a pinch, not a tap to focus.
        val twoFingers = remember { BooleanArray(1) }
        val pinchDetector = remember(context) {
            ScaleGestureDetector(
                context,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        scanState.zoomRatio = (scanState.zoomRatio * detector.scaleFactor).coerceIn(1f, scanState.maxZoomRatio.coerceAtLeast(1f))
                        return true
                    }
                }
            )
        }
        // The viewfinder shows the whole 4:3 frame, and the page outline is drawn over that same frame, so both live in
        // one box that stops above the control panel. Before, the panel was drawn over the bottom of the frame and hid
        // the bottom edge and corners of the outline. The top of the frame stays where it was and the frame shrinks a
        // little to end above the panel (FIT_CENTER keeps the whole frame, so nothing is cropped). So that this leaves no
        // black bars at the sides, the box may rise a little under the hint chips ([portraitPreviewInsets]).
        // Landscape: the panel is on the right, and the box ends where it starts.
        val density = LocalDensity.current
        val previewInsets: PreviewInsets =
            if (landscape || screenSize.width == 0 || panelHeightPx == 0) PreviewInsets.NONE else {
                // The hint chip is not in the portrait panel (it sits above the viewfinder), so the panel's height is steady.
                portraitPreviewInsets(screenSize.width, screenSize.height, panelHeightPx, with(density) { PREVIEW_MAX_RISE.toPx() })
                    .grownTo(WindowInsets.statusBars.getTop(density) + with(density) { CAMERA_HINT_MIN_TOP.toPx() }, screenSize.width, screenSize.height, panelHeightPx)
            }
        // The hints lie on the picture, just inside its top edge, and below the buttons in every layout ([cameraHintTop]).
        val statusBarTop = WindowInsets.statusBars.getTop(density)
        val hintTop = if (landscape || screenSize.width == 0) CAMERA_HINT_MIN_TOP else with(density) {
            cameraHintTop(cameraPictureTop(screenSize.width, screenSize.height, previewInsets).toDp(), statusBarTop.toDp())
        }
        // The thumbnails float above the panel; in a very short window they would lie on Close and the other buttons.
        val stripFits = with(density) { pageStripFits(screenSize.height.toDp(), panelHeightPx.toDp(), statusBarTop.toDp()) }
        val stripTipFits = with(density) { pageStripFits(screenSize.height.toDp(), panelHeightPx.toDp(), statusBarTop.toDp(), withTip = true) }
        val previewTop by androidx.compose.animation.core.animateDpAsState(with(density) { previewInsets.top.toDp() }, tween(MotionTokens.SMALL_MS), label = "previewTop")
        val previewBottom by androidx.compose.animation.core.animateDpAsState(with(density) { previewInsets.bottom.toDp() }, tween(MotionTokens.SMALL_MS), label = "previewBottom")
        // One box for the camera image and everything drawn in its coordinates (page outline, QR outlines): both use this
        // same modifier, so the outlines can never drift from the image (code review 2026-12-16).
        // On a tall phone the box is a little wider than the screen ([grownTo]); what lies beyond the sides is still photographed.
        val previewSide by androidx.compose.animation.core.animateFloatAsState(previewInsets.side, tween(MotionTokens.SMALL_MS), label = "previewSide")
        val previewArea = Modifier.fillMaxSize().padding(top = previewTop, bottom = previewBottom, end = panelClearance).widerBy { previewSide }
        Box(previewArea) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = previewAlpha },
                update = { view ->
                    view.setOnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) twoFingers[0] = false
                        if (event.pointerCount > 1) twoFingers[0] = true
                        pinchDetector.onTouchEvent(event)
                        if (event.action == MotionEvent.ACTION_UP && !twoFingers[0]) {
                            // Report the tap as a click for accessibility services.
                            view.performClick()
                            scanState.focusPoint = Offset(event.x, event.y)
                            lastTapFocusAt[0] = SystemClock.uptimeMillis()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            boundCamera?.let { camera ->
                                val point = view.meteringPointFactory.createPoint(event.x, event.y)
                                val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                camera.cameraControl.startFocusAndMetering(action)
                            }
                        }
                        true
                    }
                }
            )

            // Not over an ID card's guide, which lines the card up already (F1009).
            if (scanState.showGrid && !scanState.reviewing && scanState.scanMode != ScanMode.ID_CARD) ThirdsGrid()
            if (!scanState.barcodeMode && scanState.detectMode != DetectMode.NO_DETECT) {
                // ID card mode (2026-11-19, it had no outline): the card is outlined once it is seen inside the guide,
                // and that outline is what the capture keeps. Anything else found in the frame is not drawn.
                val idMode = scanState.scanMode == ScanMode.ID_CARD
                val idRatio = scanState.idKind.heightRatio
                val idAbove = scanState.idKind.aboveShare
                DocumentBoundaryOverlay(
                    // Lambdas read while drawing: a new detection redraws the overlay, not the whole screen (PLAN-perf-2).
                    detection = { detection },
                    quad = {
                        val outline = shownQuad
                        val frame = detection
                        if (!idMode || outline == null || frame == null) outline else {
                            val guide = idCardCrop(
                                previewView.width.toFloat(), previewView.height.toFloat(), frame.frameWidth, frame.frameHeight,
                                previewView.resources.displayMetrics.density, idRatio, idAbove
                            )
                            outline.takeIf { guide != null && IdCardOutline.fits(guide, it) }
                        }
                    },
                    stable = stable,
                    mirrored = scanState.frontCamera
                )
            }
            if (scanState.scanMode == ScanMode.BOOK && scanState.bookLayout != 0 && !scanState.barcodeMode && !scanState.reviewing) {
                val tracking = scanState.detectMode != DetectMode.NO_DETECT
                BookSplitGuide(
                    detection = { if (tracking) detection else null },
                    quad = { if (tracking) shownQuad else null },
                    accent = scanLine,
                    leftFirst = BookSpread.leftFirst(scanState.bookLayout),
                    mirrored = scanState.frontCamera,
                    splitAt = { scanState.bookSplitPreview ?: 0.5f }
                )
            }
            if (scanState.scanMode == ScanMode.ID_CARD) {
                // Which side is next, and how many there are: "Front · 1 of 2", then "Back · 2 of 2".
                val idLabel = when {
                    scanState.idKind == IdCardKind.PASSPORT && cardPages().isNotEmpty() && pages.size < pageLimit ->
                        stringResource(R.string.scan_id_passport_add_page, cardPages().size + 1, IdCardKind.PASSPORT_MAX_PAGES)
                    scanState.idKind == IdCardKind.PASSPORT -> stringResource(R.string.scan_id_passport_page)
                    scanBothSides -> {
                        val back = if (retaking) scanState.retakeIndex > pages.indexOfFirst { !isIdPage(it) } else cardPages().isNotEmpty()
                        stringResource(
                            R.string.scan_id_side_step,
                            stringResource(if (back) R.string.scan_id_side_back else R.string.scan_id_side_front),
                            if (back) 2 else 1,
                            2
                        )
                    }
                    // One side: nothing to tell apart, so only what to do.
                    else -> stringResource(R.string.scan_id_fit_inside)
                }
                // Both sides are taken: no side is next any more.
                if (pages.size < pageLimit || retaking) IdCardFrame(label = idLabel, kind = scanState.idKind)
            }
            scanState.focusPoint?.let { point ->
                Box(
                    Modifier
                        .offset { IntOffset((point.x - 32.dp.toPx()).toInt(), (point.y - 32.dp.toPx()).toInt()) }
                        .size(64.dp)
                        .border(2.dp, Color(0xFF22D3EE), RoundedCornerShape(4.dp))
                )
            }
        }

        // QR viewfinder and tappable code outlines (2026-11-18): in the same padded box as the camera image, so the
        // outlines land on the codes when the preview is inset (landscape panel, short phones), and before the zoom pill
        // and status chip so the dimming layer is no longer drawn over them.
        Box(previewArea) {
            if (scanState.barcodeMode && foundCode == null) {
                QrViewfinder(
                    hint = stringResource(
                        when {
                            qrProblem != null -> qrProblem
                            qrBatch -> R.string.qrscan_batch_on
                            outlinedFrame != null -> R.string.qr_pick_one_hint
                            else -> R.string.scan_qr_point
                        }
                    ),
                    motion = rememberMotionEnabled()
                )
            }
            outlinedFrame?.let { frame ->
                if (scanState.barcodeMode && foundCode == null && !qrBatch) {
                    QrCodeOutlines(frame, mirrored = scanState.frontCamera) { picked ->
                        barcodeAnalyzer.pause()
                        codeFeedback()
                        outlinedFrame = null
                        foundCode = picked
                        qrScans.record(picked)
                    }
                }
            }
        }
        if (!scanState.reviewing && scanState.maxZoomRatio > 1.05f) {
            ZoomPill(
                zoomRatio = { scanState.zoomRatio },
                maxZoomRatio = scanState.maxZoomRatio,
                onZoomChange = { scanState.zoomRatio = it },
                // F511: portrait puts the pill bottom-centre just above the panel (and above the page thumbnails once
                // there are any), as camera apps do; at the right edge it sat on the ID card guide's corner and the
                // book frame. Landscape keeps it at the edge beside the side panel.
                modifier = if (landscape) Modifier.align(Alignment.CenterEnd).padding(end = 12.dp + panelClearance) else
                    Modifier.align(Alignment.BottomCenter).padding(
                        bottom = with(LocalDensity.current) { panelHeightPx.toDp() } + 12.dp + (if (pages.isNotEmpty() && stripFits) 84.dp else 0.dp)
                    )
            )
        }
        if (status != null && !landscape) {
            statusChip(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = hintTop, start = 16.dp, end = 16.dp))
        }
        if (levelShowing) {
            // The lean is handed over as a lambda and read while drawing, so a sensor reading never
            // recomposes this screen, only redraws the bubble.
            LevelBubble(tilt = { tilt }, accent = scanLine, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = hintTop, end = 16.dp + panelClearance))
        }

        foundCode?.let { code ->
            val scanAgain = {
                lastClosedRaw = code.raw
                lastClosedAt = SystemClock.elapsedRealtime()
                foundCode = null
                outlinedFrame = null
                barcodeAnalyzer.resume()
            }
            BarcodeResultSheet(code, onScanAgain = scanAgain, onDismiss = scanAgain)
        }
        if (showBatch && scanState.barcodeMode && foundCode == null) {
            QrBatchSheet(
                codes = batchCodes,
                onPick = { picked ->
                    showBatch = false
                    barcodeAnalyzer.pause()
                    foundCode = picked
                },
                onClear = {
                    batchCodes.clear()
                    showBatch = false
                },
                onDismiss = { showBatch = false }
            )
        }
        if (pictureCodes.isNotEmpty()) {
            QrCodeChooserSheet(
                codes = pictureCodes,
                onPick = { picked ->
                    pictureCodes = emptyList()
                    foundCode = picked
                    qrScans.record(picked)
                },
                onDismiss = {
                    pictureCodes = emptyList()
                    barcodeAnalyzer.resume()
                }
            )
        }

        // Hint pill with the retake label under it, clear of the level bubble (R61; see CameraHintStack).
        CameraHintStack(
            showPill = hintPillShown(scanState.barcodeMode, hasStatus = status != null, scanState.detectMode) && !flashTipShown,
            levelShowing = levelShowing,
            panelClearance = panelClearance,
            retakeLabel = retakeOfPage?.takeIf { status == null }?.let { stringResource(R.string.scan_retaking_page, it + 1) },
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            top = hintTop
        ) {
            // In low light the hint is the button: one tap turns the torch on (only on a camera with a flash unit).
            val dark = detection?.isDark == true && FlashSupport.darkHint(torchEnabled, scanState.hasFlash)
            // A tilted page remains capturable: the geometric hint is advice, not an auto-capture veto.
            // `stable` alone (F1044): the page is ready while it is steady, and one blurred frame must not change the hint for a blink.
            val found = stable
            CameraHintPill(tapTurnsOnTorch = dark, found = found, onTurnOnTorch = { scanState.setFlash(FlashMode.TORCH) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                    val state = detection
                    // In manual mode, do not announce auto-capture; a tilted page gets an advisory rather than "ready".
                    // flash-3: with the torch already on (or no flash unit) "tap for flash" would offer a tap that does nothing.
                    val guidance = edgeGuidanceRes(talkBackOn, state?.isDark == true, liveEdgeDirection)?.let { stringResource(it) }
                        ?: autoGuidanceRes(found, autoCaptureActive, scanState.autoHintDue, liveHintShown)?.let { stringResource(it) }
                        ?: FlashSupport.shownGuidance(
                            liveGuidance, stringResource(R.string.scan_guidance_more_light),
                            stringResource(R.string.scan_guidance_more_light_no_flash), torchEnabled, scanState.hasFlash
                        )
                    val ready = found
                    val hintIcon = when {
                        ready -> Icons.Default.TaskAlt
                        state?.isDark == true -> Icons.Default.Bolt
                        state?.quad != null && PageQuality.isGlare(state.glareShare) -> Icons.Default.WbSunny
                        state?.isSkewed == true -> Icons.Default.Rotate90DegreesCw
                        state?.quad != null -> Icons.Default.CenterFocusWeak
                        else -> Icons.Default.DocumentScanner
                    }
                    GuidancePillRow(hintIcon, guidance)
                }
            }
        }
        cameraError?.let { problem ->
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp).widthIn(max = 420.dp),
                shape = RoundedCornerShape(16.dp),
                color = CameraGlass
            ) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(problem, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { cameraError = null; retryTrigger++ }) { Text(stringResource(R.string.common_retry), color = Color.White) }
                        if (offerCompat) TextButton(onClick = onFallbackScanner) { Text(stringResource(R.string.scan_compat_scanner), color = scanLine) }
                    }
                }
            }
        }
        quitDialog()

        CameraTopBar(
            onClose = requestClose,
            modifier = Modifier.cameraTopBarPadding(panelClearance),
            // Auto or Manual capture: here before and after the first page (it used to sit where the Done button appears,
            // so it vanished mid-scan). The page count is on the Done button and on the page strip; it is not repeated here.
            detectSwitch = if (!scanState.barcodeMode && scanState.detectMode != DetectMode.NO_DETECT) ({
                DetectModeChip(
                    auto = autoCapture, onLabel = onLabel, offLabel = offLabel,
                    onClick = { scanState.changeDetectMode(if (autoCapture) DetectMode.MANUAL else DetectMode.AUTO) }
                )
            }) else null
        ) {
            // HD capture switch: lit mint while on. A scanner has no use for it on a barcode.
            if (!scanState.barcodeMode && scanState.hdOffered) {
                val hdLabel = stringResource(R.string.scan_hd_capture)
                val hdOnMessage = stringResource(R.string.scan_hd_on)
                val hdOffMessage = stringResource(R.string.scan_hd_off)
                CameraBarButton(
                    onClick = {
                        if (!CameraSetup.hdToggleAllowed(scanState.capturing, scanState.processing)) return@CameraBarButton
                        scanState.hdCapture = !scanState.hdCapture
                        if (scanState.hdCapture && cameraSetup == CameraSetup.STANDARD_PHOTO) cameraSetup = CameraSetup.FULL
                        prefs.edit { putBoolean("hd", scanState.hdCapture) }
                        status = if (scanState.hdCapture) hdOnMessage else hdOffMessage
                    },
                    on = scanState.hdCapture, onColor = scanLine, onContentColor = Color(0xFF062B1F),
                    modifier = Modifier.semantics {
                        contentDescription = hdLabel
                        stateDescription = if (scanState.hdCapture) onLabel else offLabel
                    }
                ) {
                    Text(
                        "HD",
                        style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
            // Google AI ML Kit Scanner quick-access switch
            if (!scanState.barcodeMode && offerCompat) {
                val aiScannerLabel = stringResource(R.string.scan_google_ai_button)
                CameraBarButton(onClick = onFallbackScanner) { Icon(Icons.Rounded.AutoAwesome, contentDescription = aiScannerLabel) }
            }
            if (scanState.barcodeMode) {
                onOpenQrGenerator?.let { open ->
                    CameraBarButton(onClick = open) { Icon(Icons.Default.QrCode, contentDescription = stringResource(R.string.qr_create_code)) }
                }
                onOpenQrHistory?.let { open ->
                    CameraBarButton(onClick = open) { Icon(Icons.Default.History, contentDescription = stringResource(R.string.qr_history_title)) }
                }
            }
            FlashCycleButton(scanState.flashMode, scanState.hasFlash, onClick = { scanState.setFlash(FlashSupport.next(scanState.flashMode, scanState.hasFlash, qrOnly = scanState.barcodeMode)) }, modifier = Modifier.onGloballyPositioned { flashButton = it.boundsInRoot() }, qrOnly = scanState.barcodeMode)
            Box {
                CameraBarButton(onClick = { scanState.overflowOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.scan_more_options))
                }
                DropdownMenu(expanded = scanState.overflowOpen, onDismissRequest = { scanState.overflowOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (scanState.showAdjustments) R.string.scan_hide_zoom_exposure else R.string.scan_zoom_exposure)) },
                        onClick = { scanState.showAdjustments = !scanState.showAdjustments; scanState.overflowOpen = false }
                    )
                    @Composable
                    fun SwitchItem(@StringRes label: Int, on: Boolean, onToggle: () -> Unit) {
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            trailingIcon = { androidx.compose.material3.Switch(checked = on, onCheckedChange = null) },
                            modifier = Modifier.semantics { stateDescription = if (on) onLabel else offLabel },
                            onClick = onToggle
                        )
                    }
                    if (!scanState.barcodeMode && scanState.scanMode != ScanMode.ID_CARD) {
                        SwitchItem(R.string.scan_detect_edges, scanState.detectMode != DetectMode.NO_DETECT) {
                            scanState.toggleDetectEdges()
                        }
                    }
                    // Also here, not only on the pill that the page count replaces: so it can be changed mid-batch.
                    if (!scanState.barcodeMode && scanState.detectMode != DetectMode.NO_DETECT) {
                        SwitchItem(R.string.scan_detection_mode, autoCapture) {
                            scanState.changeDetectMode(if (autoCapture) DetectMode.MANUAL else DetectMode.AUTO)
                        }
                    }
                    if (!scanState.barcodeMode && scanState.hdOffered) {
                        SwitchItem(R.string.scan_hd_capture, scanState.hdCapture) { if (!CameraSetup.hdToggleAllowed(scanState.capturing, scanState.processing)) return@SwitchItem; scanState.hdCapture = !scanState.hdCapture; if (scanState.hdCapture && cameraSetup == CameraSetup.STANDARD_PHOTO) cameraSetup = CameraSetup.FULL; prefs.edit { putBoolean("hd", scanState.hdCapture) } }
                    }
                    if (scanState.barcodeMode) {
                        SwitchItem(R.string.qrscan_batch, qrBatch) { qrBatch = !qrBatch; outlinedFrame = null; prefs.edit { putBoolean("qr_batch", qrBatch) } }
                        SwitchItem(R.string.qrscan_beep, qrBeep) {
                            qrBeep = !qrBeep
                            prefs.edit { putBoolean("qr_beep", qrBeep) }
                            if (qrBeep) beeper.beep() // a sample, so the person hears what they turned on
                        }
                        SwitchItem(R.string.qrscan_vibrate, qrVibrate) { qrVibrate = !qrVibrate; prefs.edit { putBoolean("qr_vibrate", qrVibrate) } }
                    }
                    SwitchItem(R.string.scan_show_grid, scanState.showGrid) { scanState.toggleGrid() }
                    SwitchItem(R.string.scan_show_level, scanState.showLevel) { scanState.toggleLevel() }
                    if (offerCompat) DropdownMenuItem(
                        text = { Text(stringResource(R.string.scan_compat_scanner)) },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                        onClick = { scanState.overflowOpen = false; onFallbackScanner() }
                    )
                }
            }
        }

        // F1022: dim, and the flash off: where the light is, once. Over the top bar, whose flash button the hand taps.
        FlashTipHost(
            detection,
            allowed = scanState.hasFlash && scanState.flashMode == FlashMode.OFF && !scanState.barcodeMode && !scanState.reviewing && !scanState.processing &&
                scanState.introMode == null && !scanState.overflowOpen && cameraError == null && !pagesHandShown,
            button = flashButton?.translate(-screenOrigin),
            onShowing = { flashTipShown = it },
            onTurnOn = { scanState.setFlash(FlashMode.TORCH) }
        )

        // Floating thumbnail strip in portrait: floats above the bottom panel so it never expands the panel
        // or shrinks the 4:3 camera viewfinder.
        if (!landscape && pages.isNotEmpty() && stripFits) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = with(LocalDensity.current) { panelHeightPx.toDp() } + 8.dp
                    )
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // P7: once ever, after the first page: a hand on the thumbnail shows what a tap and a hold do (F1005).
                var cameraTipClosed by rememberSaveable { mutableStateOf(false) }
                val handShown = !cameraTipClosed && stripTipFits && rememberScanTipDue(context, SCAN_TIP_CAMERA)
                DisposableEffect(handShown) { pagesHandShown = handShown; onDispose { pagesHandShown = false } }
                if (handShown) {
                    HintTimeout { cameraTipClosed = true }
                    HintLabel(stringResource(R.string.scan_tip_camera_pages), onEnd = { cameraTipClosed = true })
                }
                Box {
                CapturedStrip(
                    pages = pages,
                    quads = quads,
                    filters = filters,
                    adjustments = adjustments,
                    newPageAdjustments = newPageAdjustments,
                    quality = quality,
                    // The same fallback the save uses, so a thumbnail shows the look the page will get.
                    sessionFilter = sessionFilter ?: defaultFilter ?: scanState.scanMode.defaultFilter,
                    cache = stripThumbnails,
                    onOpen = { index ->
                        cameraTipClosed = true
                        // Not while a shot is in flight: the review unbinds the camera and that page would be lost (audit A2).
                        if (canOpenReview(scanState.capturing)) {
                            scanState.openReviewAt(index)
                        }
                    },
                    onDelete = { index ->
                        cameraTipClosed = true
                        val uri = pages.getOrNull(index) ?: return@CapturedStrip
                        val key = uri.toString()
                        pendingDelete?.let { earlierDeletes.push(it) }
                        pendingDelete = PendingDelete(uri, index, quads[key], filters[key], adjustments[key], scanState.idComposite == key)
                        quads.remove(key); filters.remove(key); adjustments.remove(key)
                        scanState.forgetCompositeIfRemoved(key)
                        pages.removeAt(index)
                        // The page being retaken keeps its place: deleting one before it used to make the next shot
                        // overwrite (and delete) the page after it (F293).
                        scanState.shiftRetakeAfterRemoval(index)
                        status = resources.getString(R.string.scan_status_page_removed, index + 1)
                        undoStatus = status
                    }
                )
                if (handShown) GestureHand(HandMove.TAP_THEN_HOLD, Modifier.matchParentSize(), handSize = 34.dp, at = { Offset(minOf(it.width / 2f, with(density) { 36.dp.toPx() }), it.height / 2f) })
                }
              }
            }
        }

        Column(
            modifier = (
                if (landscape) {
                    // A tall panel on the right edge; the mode list in it scrolls when the screen is short.
                    Modifier.align(Alignment.CenterEnd).cameraSidePanel(sidePanelWidth)
                } else {
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .onSizeChanged { panelHeightPx = it.height }
                        .background(CameraPanel, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .navigationBarsPadding()
                }
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // In landscape, captured pages stay inside the side panel where vertical height is unconstrained.
            if (landscape && pages.isNotEmpty()) {
                CapturedStrip(
                    pages = pages,
                    quads = quads,
                    filters = filters,
                    adjustments = adjustments,
                    newPageAdjustments = newPageAdjustments,
                    quality = quality,
                    // The same fallback the save uses, so a thumbnail shows the look the page will get.
                    sessionFilter = sessionFilter ?: defaultFilter ?: scanState.scanMode.defaultFilter,
                    cache = stripThumbnails,
                    onOpen = { index ->
                        // Not while a shot is in flight: the review unbinds the camera and that page would be lost (audit A2).
                        if (canOpenReview(scanState.capturing)) {
                            scanState.openReviewAt(index)
                        }
                    },
                    onDelete = { index ->
                        val uri = pages.getOrNull(index) ?: return@CapturedStrip
                        val key = uri.toString()
                        pendingDelete?.let { earlierDeletes.push(it) }
                        pendingDelete = PendingDelete(uri, index, quads[key], filters[key], adjustments[key], scanState.idComposite == key)
                        quads.remove(key); filters.remove(key); adjustments.remove(key)
                        scanState.forgetCompositeIfRemoved(key)
                        pages.removeAt(index)
                        // The page being retaken keeps its place: deleting one before it used to make the next shot
                        // overwrite (and delete) the page after it (F293).
                        scanState.shiftRetakeAfterRemoval(index)
                        status = resources.getString(R.string.scan_status_page_removed, index + 1)
                        undoStatus = status
                    }
                )
                Spacer(Modifier.height(8.dp))
            }
            if (status != null && landscape) {
                statusChip(Modifier)
                Spacer(Modifier.height(8.dp))
            }

            if (scanState.showAdjustments) {
                if (scanState.maxZoomRatio > 1.05f) {
                    ZoomSliderRow(zoomRatio = { scanState.zoomRatio }, maxZoomRatio = scanState.maxZoomRatio, onZoomChange = { scanState.zoomRatio = it })
                }
                if (scanState.exposureMin < scanState.exposureMax) {
                    ExposureSliderRow(
                        index = { scanState.exposureIndex }, min = scanState.exposureMin, max = scanState.exposureMax,
                        onChange = { scanState.setExposureByUser(it) }
                    )
                }
            }

            // Mode tabs. Receipt, Whiteboard and Book live in the overflow menu under "Docs".
            // Book mode adds One page / Two pages (left first) / Two pages, right first (R29).
            if (scanState.scanMode == ScanMode.BOOK) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val canChange = pages.isEmpty() && retakeOfPage == null
                    ModeTab(stringResource(R.string.scan_book_one_page), selected = scanState.bookLayout == 0, enabled = canChange) {
                        if (canChange) scanState.chooseBookOnePage()
                    }
                    ModeTab(stringResource(R.string.intro_book_two_pages), selected = scanState.bookLayout != 0, enabled = canChange) {
                        if (canChange) scanState.chooseBookTwoPages()
                    }
                    if (scanState.bookLayout != 0) {
                        // A | B or B | A: which half is saved first. The letters in the viewfinder swap with it.
                        val leftFirst = BookSpread.leftFirst(scanState.bookLayout)
                        val orderText = stringResource(if (leftFirst) R.string.intro_book_order_left_first else R.string.intro_book_order_right_first)
                        val (a, b) = bookHalfLetters(leftFirst)
                        BookOrderSwapButton(
                            letters = "$a | $b",
                            orderText = orderText,
                            enabled = retakeOfPage == null,
                            onClick = {
                                scanState.swapBookOrder()
                                status = resources.getString(
                                    if (BookSpread.leftFirst(scanState.bookLayout)) R.string.intro_book_order_left_first
                                    else R.string.intro_book_order_right_first
                                )
                            },
                        )
                    }
                    CameraGridToggle(
                        showGrid = scanState.showGrid, gridLabel = gridLabel, onLabel = onLabel, offLabel = offLabel,
                        onClick = { scanState.toggleGrid() },
                    )
                }
            }
            // ID cards add a One side / Both sides / Passport row; the mode tabs stay, so a wrong tap is undone with another tap.
            if (scanState.scanMode == ScanMode.ID_CARD) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IdCardKind.entries.forEach { kind ->
                        ModeTab(stringResource(kind.labelRes), selected = scanState.idKind == kind, enabled = pages.isEmpty() && retakeOfPage == null) {
                            if (pages.isEmpty() && retakeOfPage == null) {
                                scanState.selectIdKind(kind)
                                status = resources.getString(modeHint(ScanMode.ID_CARD, kind))
                            }
                        }
                    }
                }
            }
            // Every mode in one strip that scrolls sideways; the chosen one is underlined.
            // Tapping a mode says what it does. With pages taken, Document, Book and Extract text go on in the same scan;
            // the other modes start a scan of their own and ask about this one first (F1004).
            val retaking = retakeOfPage != null || scanState.retakeIndex >= 0
            fun switchTo(target: ScanMode?, hint: String, locked: String) {
                when (modeSwitch(scanState.scanMode.takeIf { !scanState.barcodeMode }, target, pages.size, retaking, scanState.capturing)) {
                    ModeSwitch.GO -> { if (target == null) scanState.selectQrMode() else scanState.selectScanMode(target); status = hint }
                    ModeSwitch.ASK -> wantedMode = target?.name ?: WANTED_QR
                    ModeSwitch.STAY -> Unit
                    ModeSwitch.LOCKED -> status = locked
                }
            }
            val modeLockedMessage = stringResource(R.string.scan_mode_locked)
            val modeTabs: @Composable () -> Unit = {
                CAMERA_SCAN_MODES.forEach { mode ->
                    ModeTab(stringResource(mode.labelRes), selected = !scanState.barcodeMode && scanState.scanMode == mode, enabled = !retaking) {
                        // The ID card hint depends on the option chosen (One side, Both sides, Passport).
                        switchTo(mode, resources.getString(modeHint(mode, scanState.idKind)), modeLockedMessage)
                    }
                }
                val qrHint = stringResource(R.string.scan_hint_qr)
                ModeTab(stringResource(R.string.scan_qr_code), selected = scanState.barcodeMode, enabled = !retaking) { switchTo(null, qrHint, modeLockedMessage) }
            }
            if (landscape) {
                // Down the side panel, filling what the controls below leave free.
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).selectableGroup().padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) { modeTabs() }
            } else {
                CameraModeStrip { modeTabs() }
            }

            val takePhotoDescription = stringResource(R.string.scan_take_photo)
            // A FlowRow, not a Row: in the narrow landscape panel the gallery button, the shutter and the
            // Auto/Manual pill do not fit side by side, and the pill used to be squeezed to "Ma" (R44). It now
            // moves to a second line, centred, when there is not room.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (landscape) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(if (landscape) Modifier.fillMaxWidth() else Modifier.width(104.dp), contentAlignment = if (landscape) Alignment.Center else Alignment.CenterStart) {
                    val importLabel = stringResource(if (scanState.barcodeMode) R.string.scan_qr_from_image else R.string.scan_import_photos)
                    BottomPill(
                        onClick = {
                            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            // A phone without a photo picker says so instead of closing the scanner (R108).
                            if (scanState.barcodeMode) codePicker.launchOrExplain(context, request) else photoPicker.launchOrExplain(context, request)
                        },
                        modifier = Modifier.semantics { contentDescription = importLabel }
                    ) { Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = Color.White) }
                }

                // Outer ring fills clockwise as the page settles and turns solid mint once it is steady; the
                // inner disc is the button.
                // Driven from a coroutine and read only while drawing: `steadiness` changes with every camera frame, and
                // reading it here during composition recomposed the whole camera screen about 25 times a second.
                val ringProgress = remember { Animatable(0f) }
                // With every side taken there is nothing to count for.
                val idFull by rememberUpdatedState(scanState.scanMode == ScanMode.ID_CARD && !retaking && pages.size >= pageLimit)
                LaunchedEffect(Unit) {
                    snapshotFlow { if (idFull) 0f to true else (if (stable) 1f else steadiness) to (steadiness == 0f) }.collectLatest { (target, resetting) ->
                        ringProgress.animateTo(target, if (resetting) tween(MotionTokens.MEDIUM_MS) else spring(stiffness = 700f))
                    }
                }
                // QR codes are read live, so there is no shutter in QR mode: just the viewfinder, like Lens.
                if (scanState.barcodeMode) {
                    // Batch scan on or off, where the shutter sits in the other modes (codes are read live, no shutter).
                    val batchLabel = stringResource(R.string.qrscan_batch)
                    Surface(
                        onClick = {
                            qrBatch = !qrBatch
                            outlinedFrame = null
                            prefs.edit { putBoolean("qr_batch", qrBatch) }
                        },
                        shape = CircleShape,
                        color = if (qrBatch) TorchOn else Color.White.copy(alpha = 0.12f),
                        contentColor = if (qrBatch) Color(0xFF2B2000) else Color.White,
                        modifier = Modifier
                            .size(72.dp)
                            .semantics {
                                contentDescription = batchLabel
                                stateDescription = if (qrBatch) onLabel else offLabel
                                role = Role.Switch
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.DynamicFeed, contentDescription = null, modifier = Modifier.size(30.dp))
                        }
                    }
                } else {
                val countdownMotion = rememberMotionEnabled()
                val countdownFill = remember { Animatable(0f) }
                LaunchedEffect(countdownNumber > 0, countdownMotion) {
                    if (countdownNumber > 0 && countdownMotion) {
                        countdownFill.snapTo(0f)
                        countdownFill.animateTo(1f, tween(AutoCountdown.STEPS * AutoCountdown.STEP_MS.toInt(), easing = LinearEasing))
                    } else countdownFill.snapTo(0f)
                }
                val shutterScale by androidx.compose.animation.core.animateFloatAsState(if (scanState.capturing) 0.86f else 1f, spring(stiffness = 900f), label = "shutter")
                Box(
                    Modifier
                        .size(72.dp)
                        .graphicsLayer { scaleX = shutterScale; scaleY = shutterScale }
                        .drawBehind {
                            val strokeWidth = 4.dp.toPx()
                            val inset = strokeWidth / 2
                            drawCircle(Color.White.copy(alpha = 0.35f), radius = size.minDimension / 2 - inset, style = Stroke(strokeWidth))
                            val counting = countdownNumber
                            if (counting > 0) {
                                // The countdown's own fill replaces the steadiness ring: full over 3, 2, 1.
                                val filled = if (countdownMotion) countdownFill.value else (AutoCountdown.STEPS + 1 - counting) / AutoCountdown.STEPS.toFloat()
                                drawArc(
                                    color = scanLine,
                                    startAngle = -90f,
                                    sweepAngle = 360f * filled.coerceIn(0f, 1f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                                    style = Stroke(strokeWidth, cap = StrokeCap.Round)
                                )
                            } else if (ringProgress.value > 0f) {
                                drawArc(
                                    color = scanLine,
                                    startAngle = -90f,
                                    sweepAngle = 360f * ringProgress.value,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                                    style = Stroke(strokeWidth, cap = StrokeCap.Round)
                                )
                            }
                        }
                        .padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        onClick = {
                            if (imageCapture != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                capturePage()
                            }
                        },
                        enabled = shutterEnabled(scanState.barcodeMode, scanState.capturing, retaking, pages.size, pageLimit, imageCapture != null),
                        shape = CircleShape,
                        // Dimmed in QR mode: codes are read live, there is nothing to capture.
                        // Also dimmed when it can't take a page (both ID card sides taken, or the page limit): it used to
                        // look live and do nothing.
                        color = if (scanState.barcodeMode) Color.White.copy(alpha = 0.25f)
                            else if (!scanState.capturing && !retaking && pages.size >= pageLimit) Color.White.copy(alpha = 0.35f)
                            else if (imageCapture == null) Color.White.copy(alpha = 0.35f)
                            else Color.White,
                        // The shutter has no visible label, so screen readers need one.
                        modifier = Modifier.fillMaxSize().semantics { contentDescription = takePhotoDescription }
                    ) {}
                    ShutterCountdownNumber(countdownNumber, countdownMotion)
                }
                }

                Box(if (landscape) Modifier.fillMaxWidth() else Modifier.width(104.dp), contentAlignment = if (landscape) Alignment.Center else Alignment.CenterEnd) {
                    if (pages.isNotEmpty()) {
                        // "Done" and the page count, in words (it was a tick and a bare number); tapping it finishes the scan.
                        CameraDonePill(
                            count = pages.size,
                            onClick = { finishScan() },
                            enabled = !scanState.capturing && (cardPages().isEmpty() || doneEnabledInIdMode(scanState.scanMode, scanState.idKind, cardPages().size, pageLimit - pages.count(::isIdPage))),
                            color = scanLine,
                            modifier = Modifier
                                .onGloballyPositioned { counterCenter = it.boundsInRoot().center }
                                .graphicsLayer { scaleX = counterPulse.value; scaleY = counterPulse.value }
                        )
                    } else if (scanState.barcodeMode && qrBatch && batchCodes.isNotEmpty()) {
                        // The collected codes; tapping the count opens the list.
                        val countLabel = stringResource(R.string.qrscan_batch_count, batchCodes.size)
                        BottomPill(
                            onClick = { showBatch = true },
                            color = TorchOn,
                            contentColor = Color(0xFF2B2000),
                            modifier = Modifier.semantics { contentDescription = countLabel }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("${batchCodes.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Drawn last so it sits above the controls; neither layer takes touches.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = flash.value }.background(Color.White))
        flyingPage?.let { photo ->
            val start = Offset(screenSize.width / 2f, screenSize.height / 2f)
            val end = counterCenter?.minus(screenOrigin) ?: Offset(screenSize.width * 0.85f, screenSize.height * 0.9f)
            Image(
                photo.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.6f)
                    .aspectRatio(photo.width.toFloat() / photo.height.toFloat())
                    .graphicsLayer {
                        val t = flight.value
                        translationX = (end.x - start.x) * t
                        translationY = (end.y - start.y) * t
                        val scale = 1f - 0.88f * t
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.3f * t
                    }
                    .border(3.dp, Color.White)
            )
        }
    }
}

/**
 * Photos shared from another app being copied in: the shared loading state with a label on black, so the first
 * screen after sharing says what is happening instead of showing a bare spinner (e2e-ux-4).
 */
@Composable
internal fun IncomingImportProgress(label: String = stringResource(R.string.scan_importing_photos)) {
    LightBarIcons()
    Box(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        ScanProLoading(
            loading = true,
            kind = LoadingKind.Task,
            modifier = Modifier.testTag("incoming_import_loading"),
            label = label,
            onDark = true
        )
    }
}

/** Whether the shutter can take a page: false while the camera is rebinding (no ImageCapture yet), so a tap is not silent. */
internal fun shutterEnabled(
    barcodeMode: Boolean,
    capturing: Boolean,
    retaking: Boolean,
    pageCount: Int,
    pageLimit: Int,
    imageCaptureBound: Boolean
): Boolean = imageCaptureBound && !barcodeMode && !capturing && (retaking || pageCount < pageLimit)

/** Whether auto-capture's signal takes a photo now. If not, the gate must be armed again: it disarmed when it signalled. */
internal fun autoShotStarts(autoCapture: Boolean, reviewing: Boolean, shutterReady: Boolean): Boolean =
    autoCapture && !reviewing && shutterReady

/** How far the portrait viewfinder may rise under the hint chips so its 4:3 frame fills the width (no black side bars). */
internal val PREVIEW_MAX_RISE = 56.dp

/**
 * The top and bottom space, in px, around the portrait viewfinder: it ends above the control panel ([panelHeight] px),
 * and where the 4:3 frame is shrunk to fit (FIT_CENTER keeps the whole frame) it would leave black bars at the sides,
 * so the box rises, by at most [maxRise] px, until it is as tall as the full-width frame, and the frame then fills the
 * width. The page outline is drawn in the same box, so it follows. Where the screen is too short the box rises as far
 * as it may and the bars that remain are narrower. (0, 0) where the frame fits as it is.
 */
internal fun portraitPreviewInsets(width: Int, height: Int, panelHeight: Int, maxRise: Float): PreviewInsets {
    val frameHeight = width * 4f / 3f
    val limit = height - panelHeight.toFloat()
    val naturalTop = (height - frameHeight) / 2f
    if (naturalTop + frameHeight <= limit) return PreviewInsets.NONE
    val top = maxOf(limit - frameHeight, naturalTop - maxRise).coerceAtLeast(0f)
    return PreviewInsets(top = top, bottom = panelHeight.toFloat())
}

/** The most the viewfinder grows past the whole frame: at 12 % some 5 % of the frame lies beyond each side. */
private const val PREVIEW_MAX_GROWTH = 1.12f

/**
 * F1019: on a tall phone the full-width 4:3 frame left a black band under the buttons. The frame now grows from the panel up to
 * them ([buttonsBottom] px from the top), its sides running off the screen. Unchanged where there is no such band.
 */
internal fun PreviewInsets.grownTo(buttonsBottom: Float, width: Int, height: Int, panelHeight: Int): PreviewInsets {
    val frameHeight = width * 4f / 3f
    val limit = height - panelHeight.toFloat()
    val room = minOf(limit - buttonsBottom, frameHeight * PREVIEW_MAX_GROWTH)
    if (room <= frameHeight) return this
    return PreviewInsets(top = limit - room, bottom = panelHeight.toFloat(), side = (room * 3f / 4f - width) / 2f)
}

/** Lays the content [side] px wider than its place on both sides, in the middle of it. */
private fun Modifier.widerBy(side: () -> Float) = layout { content, space ->
    val more = side().roundToInt().coerceAtLeast(0)
    val placed = content.measure(androidx.compose.ui.unit.Constraints.fixed(space.maxWidth + 2 * more, space.maxHeight))
    layout(space.maxWidth, space.maxHeight) { placed.place(-more, 0) }
}

/** Space in px above and below the viewfinder box ([portraitPreviewInsets]). */
internal data class PreviewInsets(val top: Float, val bottom: Float, /** How far the box reaches past the screen on each side. */ val side: Float = 0f) {
    companion object {
        val NONE = PreviewInsets(0f, 0f)
    }
}

/**
 * S18: straightened ID sides waiting in the preview for a place instead of [uris]; [save] is whether Done meant "save
 * now", [relayout] that the card is on its page already and is laid out again, starting from [sheet].
 */
private class IdPreviewRequest(
    val uris: List<Uri>, sides: List<Bitmap>, val save: Boolean, passport: Boolean,
    sheet: IdShare.Sheet? = null, val relayout: Boolean = false,
    /** Each side's photo and its crop, so a side can be cropped by hand on the preview (F1008). */
    val photos: List<File> = emptyList(), crops: List<CropQuad?> = emptyList(),
) {
    var sides by mutableStateOf(sides)
        private set
    var crops by mutableStateOf(List(sides.size) { crops.getOrNull(it) })
        private set
    /** The side whose crop is open. */
    var cropping by mutableStateOf<Int?>(null)

    fun recrop(side: Int, crop: CropQuad, cut: Bitmap) {
        sides = sides.toMutableList().also { it[side] = cut }
        crops = crops.toMutableList().also { it[side] = crop }
    }
    val state = IdPreviewState(sides = sides.size, passport = passport, initialSheet = sheet)
}

/** The hints an ID card replaces with [cardHintRes]. */
private val CARD_HINTS = setOf(R.string.scan_guidance_point_at_document, R.string.scan_guidance_move_closer, R.string.scan_guidance_ready)

/** ID card mode's hint: hold still once the card is outlined in the borders, else fit it in them. */
internal fun cardHintRes(inGuide: Boolean): Int = if (inGuide) R.string.scan_id_hold_still else R.string.scan_id_fit_inside

/** S18: the back's own page of an ID card saved as separate pages (cut out like a book half, named "id_"). */
private fun separateIdPages(pages: List<Uri>, composed: Uri?, cutOut: List<String>, sealed: List<String>): List<Uri> = pages.filter {
    it != composed && it.toString() in cutOut && it.toString() !in sealed && isIdPage(it)
}

/** A page an ID card was put on, as opposed to a photo of a side: those files are named "id_". */
internal fun isIdPage(page: Uri): Boolean = page.path.orEmpty().substringAfterLast('/').startsWith("id_")
