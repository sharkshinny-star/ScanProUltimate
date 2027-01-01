package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.core.text.isOutOfSpace
import com.example.scanpro.data.copyStreamCapped
import com.example.scanpro.data.prefs.ScannerPrefs

import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.IdCardComposer
import com.example.scanpro.scanner.OverlayMapping
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.cachedThumbnail
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.safeDrawingPadding
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.camera.core.Camera
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.indication
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.camera.core.CameraState
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.example.scanpro.core.designsystem.IdCardArt
import com.example.scanpro.core.designsystem.IdCardOneSideArt
import com.example.scanpro.core.designsystem.IllustratedDialog
import com.example.scanpro.core.designsystem.OpenBookArt
import com.example.scanpro.core.designsystem.PassportArt
import com.example.scanpro.core.designsystem.SampleDocumentArt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.scanpro.core.designsystem.MainButton

/** Scanner chrome colours: the dark theme's surfaces, used whatever the app theme. */
internal val CameraBackdrop = Color(0xFF0B0D14)
internal val CameraPanel = Color(0xFF14161F)
internal val CameraGlass = Color(0xFF0F1118).copy(alpha = 0.72f)
/**
 * A camera button that is off, or has no on state: one slate fill and a thin light edge, so it reads as a button on the
 * near-black bar and over a bright picture alike. [CameraGlass], used before, was near-black on near-black: beside the
 * lit "Auto" the others looked missing (owner's screenshots). The edge is at least 3:1 against the bar and the panel.
 */
internal val CameraButtonOff = Color(0xFF2C313E)
internal val CameraButtonEdge = Color(0xFF9AA1B2)
/** The design's accents: amber for the torch, the underline and Auto; green for "document found". */
internal val TorchOn = Color(0xFFFFD54A)
internal val HintFound = Color(0xFF14804F)

/**
 * The page outline is blue everywhere it is drawn (owner, 2026-11-18): over the live camera, in the review and in the
 * crop editor. The lighter blue is the outline while the page is still being found; the full blue once it is steady.
 */
internal val PageOutlineBlue = Color(0xFF2979FF)
internal val PageOutlineBlueSoft = Color(0xFF82B1FF)

/** scanner_prefs key: the camera permission was refused at least once, so a missing rationale means "don't ask again". */
internal const val CAMERA_PERM_ASKED_KEY = "camera_perm_asked"

/** Stores the outcome of the camera permission dialog: a refusal is remembered, a grant clears an old refusal. */
internal fun recordCameraPermissionResult(prefs: SharedPreferences, granted: Boolean) {
    prefs.edit().apply { if (granted) remove(CAMERA_PERM_ASKED_KEY) else putBoolean(CAMERA_PERM_ASKED_KEY, true) }.apply()
}

/**
 * Whether the system permission dialog can still appear: never refused before, or Android still offers a rationale
 * (refused once). Refused before with no rationale means a permanent refusal, so the panel leads to Settings.
 */
internal fun cameraPermissionAskable(askedBefore: Boolean, rationale: Boolean): Boolean = !askedBefore || rationale

/** Camera permission missing: ask again, open Settings, or (with Google Play services, [onFallback] not null) the compatibility scanner. */
@Composable
internal fun PermissionPanel(askable: Boolean, onRequest: () -> Unit, onFallback: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    val openSettings = {
        // A locked-down phone (kiosk mode, some work profiles) can refuse this screen; that must not close the app.
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    // Scrolls, clear of the system bars (2026-11-18): in landscape or at a large font the last buttons were cut off.
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Card(Modifier.padding(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(12.dp))
                // A heading, so TalkBack heading navigation finds this first-run screen.
                Text(stringResource(R.string.scan_permission_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Text(stringResource(if (askable) R.string.scan_permission_body else R.string.scan_permission_denied_body))
                Spacer(Modifier.height(16.dp))
                // After "Don't ask again" the system dialog no longer appears; settings is the only way back.
                if (askable) MainButton(onClick = onRequest, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_allow)) }
                else MainButton(onClick = openSettings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_open_settings)) }
                if (askable) TextButton(onClick = openSettings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_open_settings)) }
                // Still offered after a remembered refusal: the flag can be stale (permission reset to "Ask every time"
                // in Settings, or a one-time grant expired), and then this brings the system dialog back.
                else TextButton(onClick = onRequest, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_allow)) }
                if (onFallback != null) OutlinedButton(onClick = onFallback, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(stringResource(R.string.scan_permission_use_compat)) }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}

/** Waits for, and forgets, the crop job of every page in [keys] that has one still registered in [jobs]. */
internal suspend fun awaitCropJobs(jobs: MutableMap<String, Job>, keys: List<String>) {
    keys.forEach { jobs.remove(it)?.join() }
}

/** The two-page Book shots still being cut into their two pages, by the shot's page; Done and Save wait for them. */
internal class SpreadSplits {
    private val jobs = HashMap<String, Job>()

    /** True while Done or Save waits in [join]: the cut pages may land then, although the pages are held. */
    var joining by mutableStateOf(false)
        private set

    fun started(page: String, job: Job) { jobs[page] = job }

    /** Whether one of [pages] is still being cut. */
    fun pending(pages: List<String>): Boolean = pages.any { jobs[it]?.isActive == true }

    suspend fun join(pages: List<String>) {
        joining = true
        try { awaitCropJobs(jobs, pages) } finally { joining = false }
    }
}

/** File deletes happen off the main thread; the UI never waits on the disk. */
internal fun deleteInBackground(file: File) {
    Thread { file.delete() }.start()
}

/** Preference key that silences a mode's first-use explainer; null for modes without one. Book keeps its original key. */
internal fun ScanMode.introPrefKey(): String? = when (this) {
    // F512: new keys for Book and ID card, so the explainers (now with a Passport one) show once more after this update.
    ScanMode.BOOK -> "book_intro_v2_off"
    ScanMode.ID_CARD -> "idcard_intro_v2_off"
    ScanMode.DOCUMENT -> "document_intro_off"
    else -> null
}

/** F512: Passport (ID card mode) has its own first-use explainer: the photo page, not a card's two sides. */
internal const val PASSPORT_INTRO_KEY = "passport_intro_off"
/** The intro shown for Passport, stored where a [ScanMode] name would be. */
internal const val PASSPORT_INTRO = "PASSPORT"

/** ID card, One side: a card scanned once, with no flip and no back, so it has its own first-use explainer. */
internal const val ID_ONE_SIDE_INTRO_KEY = "id_one_side_intro_off"
internal const val ID_ONE_SIDE_INTRO = "ID_ONE_SIDE"

/** Settings > Show introductions again (F146): the mode explainers show again even where "Don't remind me again" was ticked. */
internal fun resetScanIntros(context: Context) {
    val keys = ScanMode.entries.mapNotNull { it.introPrefKey() } + PASSPORT_INTRO_KEY + ID_ONE_SIDE_INTRO_KEY
    ScannerPrefs(context).remove(keys)
}

/**
 * What a scan mode does, for someone using it for the first time (F146, rebuilt 2026-11-16 with clear pictures). Document
 * mode is "How to scan": the built-in sample page on a desk, with Skip and Try now ([onTry] runs the sample through the
 * normal review); without [onTry] the main button is Start now. ID card shows a card's front and back; Book an open
 * book with the A / B halves the viewfinder shows. Each shows once (remembered the moment it appears), with no tick box.
 */
@Composable
internal fun ScanIntroDialog(
    mode: ScanMode,
    onTry: (() -> Unit)? = null,
    passport: Boolean = false,
    /** ID card, One side: the picture shows one card scanned once; the text does not mention a back. */
    oneSide: Boolean = false,
    onStart: () -> Unit
) {
    val sample = mode != ScanMode.BOOK && mode != ScanMode.ID_CARD
    val (title, body) = when {
        passport -> R.string.scan_passport_intro_title to R.string.intro_passport_body
        oneSide -> R.string.scan_idcard_intro_title to R.string.intro_idcard_one_side_body
        else -> when (mode) {
        ScanMode.BOOK -> R.string.scan_book_intro_title to R.string.intro_book_body
        ScanMode.ID_CARD -> R.string.scan_idcard_intro_title to R.string.intro_idcard_body
        else -> R.string.intro_doc_title to R.string.intro_doc_body
        }
    }
    val frontLabel = stringResource(R.string.scan_id_side_front)
    val backLabel = stringResource(R.string.scan_id_side_back)
    IllustratedDialog(
        title = stringResource(title),
        body = stringResource(body),
        pictureHeight = 236.dp,
        illustration = {
            val art = Modifier.fillMaxSize()
            when {
                passport -> PassportArt(art)
                oneSide -> IdCardOneSideArt(frontLabel, art)
                else -> when (mode) {
                ScanMode.BOOK -> OpenBookArt(art)
                ScanMode.ID_CARD -> IdCardArt(frontLabel, backLabel, art)
                else -> SampleDocumentArt(art)
                }
            }
        },
        confirmText = stringResource(if (sample && onTry != null) R.string.intro_doc_try else R.string.scan_book_intro_start),
        onConfirm = { if (sample && onTry != null) onTry() else onStart() },
        dismissText = if (sample && onTry != null) stringResource(R.string.hint_skip) else null,
        buttonsInRow = sample && onTry != null,
        onDismiss = onStart
    )
}

/** What became of one photo picked from the gallery. */
internal sealed interface PickResult {
    data class Copied(val uri: Uri) : PickResult
    /** HEIC on Android 8 or older, which can't decode it. */
    data object Heic : PickResult
    /** Missing, unreadable or not an image. */
    data object Unreadable : PickResult
    /** The phone is full: this photo and those after it cannot be copied. */
    data object NoRoom : PickResult
}

/** Largest picked photo copied into a session (a real photo is far smaller). */
private const val MAX_PICK_BYTES = 200L * 1024 * 1024

/**
 * Copies a pick into the session folder: the picker's read grant ends with the process, so pages restored after
 * process death would otherwise be unreadable. A photo that can't be decoded is removed again and reported.
 */
internal fun copyPick(context: Context, uri: Uri, sessionDir: File): PickResult {
    val target = File(sessionDir, "pick_${UUID.randomUUID()}.jpg")
    try {
        copyStreamCapped(context.contentResolver.openInputStream(uri), target, MAX_PICK_BYTES)
    } catch (error: Throwable) {
        return if (isOutOfSpace(error)) PickResult.NoRoom else PickResult.Unreadable
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(target.absolutePath, bounds)
    if (bounds.outWidth > 0) {
        // A mirrored photo (a selfie, some gallery apps) is stood upright here, once, before any page is made from it.
        ImageProcessor.bakeMirroredOrientation(target)
        return PickResult.Copied(Uri.fromFile(target))
    }
    target.delete()
    // Picker URIs carry no extension and old decoders leave outMimeType null, so ask the provider for the type too.
    val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    val heic = listOfNotNull(bounds.outMimeType, type, uri.toString()).any { it.contains("hei", ignoreCase = true) }
    return if (heic) PickResult.Heic else PickResult.Unreadable
}

/** One line on the photos that were left out of a gallery pick, or null when every photo was added. */
internal fun skippedPicksMessage(resources: Resources, heic: Int, unreadable: Int, overLimit: Int, limit: Int, noRoom: Boolean = false): String? {
    val parts = buildList {
        if (noRoom) add(resources.getString(R.string.err_no_space))
        if (heic > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_heic, heic, heic))
        if (unreadable > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_unreadable, unreadable, unreadable))
        if (overLimit > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_limit, overLimit, overLimit, limit))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/** How long a changed live hint must hold before it replaces the one on screen. */
internal const val GUIDANCE_HOLD_MS = 400L
internal const val STABLE_RELEASE_MS = 300L
/** About the length of the camera's slide-up (see the navigation host): the first bind starts after it. */
private const val CAMERA_BIND_DELAY_MS = 240L

/** Raw photos whose shutter finished during a rotation, by scanner session id; the recreated screen adopts them. */
internal val lateCaptures = MutableStateFlow<Map<String, List<String>>>(emptyMap())

/**
 * Holds the single observer of a camera's state. Each bind of the camera used to add another observer to its own
 * LiveData and none was ever removed, so stale observers of earlier bindings kept writing the screen's error text.
 */
/**
 * flash-2: tells when a bound camera has just opened again. CameraX turns the torch off whenever the camera closes
 * (screen off, Home, another app or the flashlight tile taking it) and reopens the same camera on return, so nothing
 * re-keyed the flash effect and the button stayed amber with no light. Counts each change into OPEN once only, so a
 * repeated OPEN (LiveData re-delivers the last state when the screen starts again) cannot re-apply it in a loop.
 */
internal class CameraOpenTracker {
    private var open = false

    /** True only when the camera moves into OPEN from any other state. */
    fun onState(isOpen: Boolean): Boolean {
        val opened = isOpen && !open
        open = isOpen
        return opened
    }
}

internal class CameraStateWatch {
    private var data: LiveData<CameraState>? = null
    private var observer: Observer<CameraState>? = null

    fun watch(
        source: LiveData<CameraState>,
        owner: LifecycleOwner,
        onState: (CameraState) -> Unit
    ) {
        stop()
        val next = Observer<CameraState> { onState(it) }
        data = source
        observer = next
        source.observe(owner, next)
    }

    fun stop() {
        val old = observer
        if (old != null) data?.removeObserver(old)
        data = null
        observer = null
    }
}

/**
 * One page's review adjustments as a saved-state string: "v2|b|c|s|shadows|fingers|enhance|key". The key (the
 * page's address) goes last and may hold "|" itself. The enhance field is kept so strings saved by older builds still
 * read; it is always written and read as off now that the Enhance pass is gone (owner, 2026-12-18).
 */
internal fun encodeReviewAdjustments(key: String, v: PageAdjustments): String =
    "v2|${v.brightness}|${v.contrast}|${v.saturation}|${v.removeShadows}|${v.removeFingers}|false|$key"

internal fun decodeReviewAdjustments(entry: String): Pair<String, PageAdjustments>? {
    val v2 = entry.startsWith("v2|")
    val p = (if (v2) entry.removePrefix("v2|") else entry).split('|', limit = if (v2) 7 else 6)
    if (p.size != (if (v2) 7 else 6)) return null
    val b = p[0].toFloatOrNull() ?: return null
    val c = p[1].toFloatOrNull() ?: return null
    val s = p[2].toFloatOrNull() ?: return null
    return p.last() to PageAdjustments(b, c, s, p[3].toBoolean(), p[4].toBoolean()).normalized()
}

/**
 * A camera error message as the phone can act on it (T54-08): these point to the ML Kit scanner, which needs Google
 * Play services; without them the variant suggests trying again or importing photos instead.
 */
@StringRes
internal fun cameraErrorText(@StringRes withScanner: Int, scannerAvailable: Boolean): Int = when {
    scannerAvailable -> withScanner
    withScanner == R.string.scan_error_camera_open -> R.string.scan_error_camera_open_no_play
    withScanner == R.string.scan_error_camera_stopped -> R.string.scan_error_camera_stopped_no_play
    withScanner == R.string.scan_error_detector_unavailable -> R.string.scan_error_detector_unavailable_no_play
    else -> withScanner
}

