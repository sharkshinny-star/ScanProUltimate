package com.example.scanpro.scanner.ui

import com.example.scanpro.core.util.DeviceMemory
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.imaging.BookSpread
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.cameraMode
import com.example.scanpro.model.MAX_SCAN_SESSION_PAGES
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.scanner.decodeIdSheet
import com.example.scanpro.scanner.encodeIdSheet

/**
 * C3 (2026-12-12): the camera screen's UI state, moved out of [CameraScannerScreen] into a plain state holder
 * (Android's "plain state holder class" pattern), so the screen reads as wiring and the state rules can be tested
 * without a camera. Side effects (camera binding, the analyser, coroutines, haptics, navigation) stay in the screen.
 *
 * What [CameraScannerScreen] kept in `rememberSaveable` is written by [saver] and nothing else: the other fields start
 * again from their first values after a rotation or process death, exactly as their `remember` did.
 */
@Stable
internal class CameraScannerState(
    /** scanner_prefs: the camera choices that are remembered between scans are written here as they change. */
    private val prefs: ScannerPrefs,
    initialFolder: String = "",
    /** Mode to open in: a [ScanMode] name, "QR", or empty for the usual document mode. */
    initialMode: String = "",
    /** The detect mode a new screen opens in ([firstDetectMode]); a restored one gets its saved mode instead. */
    startDetectMode: DetectMode = DetectMode.MANUAL,
    /**
     * Installed and never updated since ([isFreshInstall]): only then does a low-memory phone start with HD off (W6-C,
     * R3-m6); an existing user keeps HD on until they switch it off. The default is saved when applied ([firstHdCapture]).
     */
    freshInstall: Boolean = false,
) {

    // Capture and review flow.

    /** A shot is in flight (shutter pressed, photo not yet in [pages]). Not saved. */
    var capturing by mutableStateOf(false)

    /** Saving or preparing the pages (Done, fast save, the ID card composite). Not saved. */
    var processing by mutableStateOf(false)

    /**
     * Runs [block] with [processing] held, so Done and Save cannot start meanwhile (I2: retaking one side of an ID card swaps
     * the pages in the background). Not run, and false returned, when something else is already processing; [processing] is
     * released however [block] ends.
     */
    suspend fun holdProcessing(block: suspend () -> Unit): Boolean {
        if (processing) return false
        processing = true
        try { block() } finally { processing = false }
        return true
    }

    /** The pages were handed over; the session folder is no longer this screen's to delete. Not saved. */
    var completed by mutableStateOf(false)

    /** The review step after capture: crop, rotate, reorder and add pages before saving. Saved. */
    var reviewing by mutableStateOf(false)

    /** The page the review shows. Saved. */
    var reviewIndex by mutableIntStateOf(0)

    /** Page the next capture replaces, when the review step asked to retake one; -1 otherwise. Saved. */
    var retakeIndex by mutableIntStateOf(-1)

    /**
     * Set when the review was left to add a page or to go back to the camera: the next Done returns to it rather
     * than saving at once, whatever "Check pages before saving" says. Saved.
     */
    var returnToReview by mutableStateOf(false)

    /** Closing with captured pages would discard them, so the screen asks first. Saved. */
    var confirmQuit by mutableStateOf(false)

    /** The name typed on the review screen; blank leaves it to the automatic title. Saved. */
    var documentName by mutableStateOf("")

    /** The Save step's "Images (JPG)" choice: each page also goes into a folder as a picture. PDF (false) is the default. Saved. */
    var saveAsImages by mutableStateOf(false)

    /** The folder chosen on the review screen; starts as the folder Files was showing. Saved. */
    var documentFolder by mutableStateOf(initialFolder)

    // Camera controls: flash, detect mode, grid and level, HD, zoom, exposure, the overflow menu.

    /**
     * One flash control for the photo flash and the torch together, in the top bar where CamScanner, Adobe Scan and
     * Lens keep theirs (R31): Off, Auto and On fire with the shutter; Torch is a steady light for dark rooms.
     * Remembered between scans, like the detect mode. (A separate torch switch used to write a flag this screen's
     * flash effect never watched, so the torch button often did nothing until the camera restarted.) Saved.
     */
    var flashMode by mutableStateOf(
        runCatching { FlashMode.valueOf(prefs.getString("flash", null).orEmpty()) }.getOrDefault(FlashMode.OFF)
    )

    /** flash-1: false on a camera with no flash unit (front-only tablets); set when the camera binds. Not saved. */
    var hasFlash by mutableStateOf(true)

    /** How the live preview helps: Auto captures by itself, Manual only outlines the page, No detect does neither. Saved. */
    var detectMode by mutableStateOf(startDetectMode)

    /**
     * The first time Auto locks on to a page, the guidance says what is happening (once, until the first auto
     * capture). Not saved.
     */
    var autoHintDue by mutableStateOf(!prefs.getBoolean(AUTO_HINT_SEEN, false))

    /** Grid and spirit level are off unless switched on in the menu: the live outline is guidance enough. Not saved. */
    var showGrid by mutableStateOf(prefs.getBoolean("grid", false))
    var showLevel by mutableStateOf(prefs.getBoolean("level", false))

    /**
     * HD capture: the sensor's high-resolution mode and higher-quality capture. On by default for crisp scans, except
     * on a low-memory phone (W6-C, [DeviceMemory.hdCaptureDefault]); one tap away in the top bar either way. The user's
     * choice is saved when the switch is used and then wins.
     */
    var hdCapture by mutableStateOf(firstHdCapture(prefs, freshInstall, DeviceMemory.isLow))

    /**
     * Whether this camera has photos clearly larger than the standard 12 MP (CaptureSizes.offersHd); the HD switch is
     * offered only then. Unknown (true) until the camera is bound. Not saved.
     */
    var hdOffered by mutableStateOf(true)

    /** The bound camera faces the front (a tablet or Chromebook with no back camera): its preview is mirrored (R176). */
    var frontCamera by mutableStateOf(false)

    /** The top bar's overflow menu is open. Saved. */
    var overflowOpen by mutableStateOf(false)

    /** The zoom and exposure sliders are shown. Saved. */
    var showAdjustments by mutableStateOf(false)

    /** Where the user tapped to focus, until the focus ring has been shown. Not saved. */
    var focusPoint by mutableStateOf<Offset?>(null)
    var zoomRatio by mutableFloatStateOf(1f)
    var maxZoomRatio by mutableFloatStateOf(1f)
    var exposureIndex by mutableIntStateOf(0)
    var exposureMin by mutableIntStateOf(0)
    var exposureMax by mutableIntStateOf(0)

    /** T71: the user moved the exposure slider, so the dark-room exposure leaves it alone from then on. Not saved. */
    var exposureByUser by mutableStateOf(false)

    // Modes: Document, ID card, Book, Text or QR, and what each mode keeps.

    /** The scan mode (Document while QR is on). Saved, so captured pages keep their mode after a rotation. */
    var scanMode by mutableStateOf(ScanMode.entries.firstOrNull { it.name == initialMode }?.cameraMode ?: ScanMode.DOCUMENT)

    /** QR mode reads codes from the same camera frames instead of looking for a page. Saved. */
    var barcodeMode by mutableStateOf(initialMode == ScanProDestinations.CAMERA_QR)

    /**
     * Both sides by default: the owner's ID cards are two-sided and both belong on one page (front left, back right). The
     * last choice (one side, both sides or passport) is remembered, and picking the ID card mode no longer resets it.
     * Saved.
     */
    var idKind by mutableStateOf(
        IdCardKind.entries.firstOrNull { it.name == prefs.getString("id_kind", null) } ?: IdCardKind.BOTH_SIDES
    )

    /** The one page both sides were put on ([IdShare]), once Done was tapped after the second side. Saved. */
    var idComposite by mutableStateOf<String?>(null)

    /** Pages of ID cards finished before the one being shot now (F1007): kept as they are, never laid out again. Saved. */
    var idSealed by mutableStateOf<List<String>>(emptyList())

    /** How the sides lie on [idComposite], so "Card layout" opens on what the page shows. Saved. */
    var idSheet by mutableStateOf<IdShare.Sheet?>(null)

    /**
     * Set while a two-sided ID card is being finished: "two copies?" shows until [idCopies] is chosen, then the page is
     * made. Both saved, so a turn or a restart asks again, or makes the page again, instead of losing the answer.
     */
    var idFinish by mutableStateOf<IdFinish?>(null)
        private set

    /** The answer: 1 or 2 copies, 0 while none was given. */
    var idCopies by mutableIntStateOf(0)
        private set

    /** Shows the copies question; a second Done while it shows (or its page is being made) changes nothing. */
    fun askIdCopies(then: IdFinish) {
        if (idFinish != null) return
        idFinish = then
        idCopies = 0
    }

    /** Takes the first answer only, so a double tap cannot make two pages. */
    fun answerIdCopies(copies: Int) {
        if (idFinish != null && idCopies == 0) idCopies = copies.coerceIn(1, 2)
    }

    /** Back or a tap outside: both sides stay as they are and nothing is made. False once an answer was given. */
    fun closeIdCopies(): Boolean {
        if (idFinish == null || idCopies != 0) return false
        idFinish = null
        return true
    }

    /** The page is made (or cannot be): what comes next, and the question is over. */
    fun endIdFinish(): IdFinish {
        val next = idFinish ?: IdFinish.REVIEW
        idFinish = null
        idCopies = 0
        return next
    }

    /**
     * Book mode (R29): 0 one page per shot, 1 two pages left first, 2 two pages right first; and the halves made so far,
     * which fast save trusts like the ID composite (they are cut out already). Both saved.
     */
    var bookLayout by mutableIntStateOf(1)
    var bookHalves by mutableStateOf(listOf<String>())

    /**
     * Where the live two-page split line is drawn, as a share of the spread's width: predicted from the cuts made so far
     * (BookGutter.previewFraction), null (the middle) until the first spread is split. Not saved: after a rotation or
     * a restart the line starts at the middle again.
     */
    var bookSplitPreview by mutableStateOf<Float?>(null)

    /**
     * First-use explainer for Document, ID Card and Book modes: shown once per mode, ever. It used to come back in
     * every camera session until a "Don't remind me again" box was ticked (owner, 2026-11-16: "should show only first
     * time"). Settings > Show introductions again brings them back. Both saved.
     */
    var introShownFor by mutableStateOf(listOf<String>())
    var introMode by mutableStateOf<String?>(null)

    /** "Try now" on the Document explainer: the built-in sample page goes through the normal review. Not saved. */
    var trySample by mutableStateOf(false)

    /**
     * How many pages this session takes: one for a retake of a saved page, two for both sides of an ID card, up to four
     * for a passport (the data page, then "Add page" for the first and last pages that embassies ask for).
     */
    fun pageLimit(retakeOfPage: Int?, cardsDone: Int = 0): Int = when {
        retakeOfPage != null -> 1
        // Cards already on their pages ([cardsDone]) leave room for one more (F1007).
        scanMode == ScanMode.ID_CARD -> (cardsDone + when (idKind) {
            IdCardKind.BOTH_SIDES -> 2
            IdCardKind.PASSPORT -> IdCardKind.PASSPORT_MAX_PAGES
            IdCardKind.ONE_SIDE -> 1
        }).coerceAtMost(MAX_SCAN_SESSION_PAGES)
        else -> MAX_SCAN_SESSION_PAGES
    }

    /** A mode tab: leaves QR for [mode]. */
    fun selectScanMode(mode: ScanMode) {
        barcodeMode = false
        scanMode = mode
    }

    /** The QR tab: codes are read from Document's camera frames. */
    fun selectQrMode() {
        barcodeMode = true
        scanMode = ScanMode.DOCUMENT
    }

    /** One side, both sides or passport; remembered between scans. */
    fun selectIdKind(kind: IdCardKind) {
        idKind = kind
        prefs.edit { putString("id_kind", kind.name) }
    }

    fun chooseBookOnePage() {
        bookLayout = 0
    }

    /** Two pages per shot; the order (left or right first) is kept if one was already chosen. */
    fun chooseBookTwoPages() {
        if (bookLayout == 0) bookLayout = 1
    }

    /** A | B becomes B | A and back; one page per shot stays as it is. */
    fun swapBookOrder() {
        bookLayout = BookSpread.swapped(bookLayout)
    }

    /** The page with this key was removed: if it was the ID composite, the next Done composes again. */
    fun forgetCompositeIfRemoved(key: String) {
        if (idComposite == key) idComposite = null
    }

    /**
     * Shows the current mode's first-use explainer if it has not been shown before (here or in an earlier session).
     * F512: Passport has its own explainer (the photo page); the ID card one shows the card's two sides, and One side has
     * its own (one card, scanned once), so each option's first-use picture matches what it does.
     */
    fun offerIntro() {
        val idCard = scanMode == ScanMode.ID_CARD
        val passport = idCard && idKind == IdCardKind.PASSPORT
        val oneSide = idCard && idKind == IdCardKind.ONE_SIDE
        val key = when {
            passport -> PASSPORT_INTRO_KEY
            oneSide -> ID_ONE_SIDE_INTRO_KEY
            else -> scanMode.introPrefKey()
        }
        val name = when {
            passport -> PASSPORT_INTRO
            oneSide -> ID_ONE_SIDE_INTRO
            else -> scanMode.name
        }
        if (key != null && name !in introShownFor && !prefs.getBoolean(key, false)) {
            introShownFor = introShownFor + name
            introMode = name
            // Remembered as soon as it is shown, so leaving the app or the camera with it open does not bring it back.
            prefs.edit { putBoolean(key, true) }
        }
    }

    /** "Try now" on the explainer: it closes and the sample page is scanned. */
    fun tryIntroSample() {
        introMode = null
        trySample = true
    }

    /** Picks a flash setting and remembers it between scans. */
    fun setFlash(mode: FlashMode) {
        flashMode = mode
        prefs.edit { putString("flash", mode.name) }
    }

    /** Turns the photo flash off for this scan only: the saved choice is back on the next scan. The torch stays as it is. */
    fun photoFlashOffForThisScan() {
        if (flashMode != FlashMode.TORCH) flashMode = FlashMode.OFF
    }

    /** Picks a detect mode and remembers it between scans. */
    fun changeDetectMode(mode: DetectMode) {
        detectMode = mode
        prefs.edit { putString("detect", detectMode.name) }
    }

    /** The menu's "Detect edges" switch: No detect, or back to Manual. Remembered between scans. */
    fun toggleDetectEdges() {
        detectMode = if (detectMode == DetectMode.NO_DETECT) DetectMode.MANUAL else DetectMode.NO_DETECT
        prefs.edit { putString("detect", detectMode.name) }
    }

    fun toggleGrid() {
        showGrid = !showGrid
        prefs.edit { putBoolean("grid", showGrid) }
    }

    fun toggleLevel() {
        showLevel = !showLevel
        prefs.edit { putBoolean("level", showLevel) }
    }

    /** The first automatic capture: the one-time Auto explanation is not shown again. */
    fun markAutoHintSeen() {
        if (autoHintDue) {
            autoHintDue = false
            prefs.edit { putBoolean(AUTO_HINT_SEEN, true) }
        }
    }

    /** The exposure slider moved: the dark-room exposure leaves it alone from then on (T71). */
    fun setExposureByUser(index: Int) {
        exposureByUser = true
        exposureIndex = index
    }

    /** Whether the next capture replaces a page of the [pageCount] taken so far. */
    fun isRetaking(pageCount: Int): Boolean = retakeIndex in 0 until pageCount

    /** Opens the review on page [index]. */
    fun openReviewAt(index: Int) {
        reviewIndex = index
        reviewing = true
    }

    /** "Add page" or Back on the review: to the camera, and the next Done comes back to the review. */
    fun leaveReviewForCamera() {
        retakeIndex = -1
        returnToReview = true
        reviewing = false
    }

    /** Back while retaking a page: the retake is dropped and the review shows again. */
    fun backToReviewFromRetake() {
        retakeIndex = -1
        reviewing = true
    }

    /**
     * The page at [index] was removed from the strip. The page being retaken keeps its place: deleting one before it
     * used to make the next shot overwrite (and delete) the page after it (F293).
     */
    fun shiftRetakeAfterRemoval(index: Int) {
        retakeIndex = when {
            retakeIndex == index -> -1
            retakeIndex > index -> retakeIndex - 1
            else -> retakeIndex
        }
    }

    /** A removed page came back (Undo) at [index]: the page being retaken moves along with the pages after it. */
    fun shiftRetakeAfterInsert(index: Int) {
        if (retakeIndex >= index) retakeIndex++
    }

    /** The page at [index] became two (a book spread was cut): what points at a page after it moves along (F886). */
    fun shiftAfterSplit(index: Int) {
        shiftRetakeAfterInsert(index + 1)
        if (reviewIndex > index) reviewIndex++
    }

    companion object {
        private const val REVIEWING = "reviewing"
        private const val REVIEW_INDEX = "reviewIndex"
        private const val RETAKE_INDEX = "retakeIndex"
        private const val RETURN_TO_REVIEW = "returnToReview"
        private const val CONFIRM_QUIT = "confirmQuit"
        private const val DOCUMENT_NAME = "documentName"
        private const val SAVE_AS_IMAGES = "saveAsImages"
        private const val DOCUMENT_FOLDER = "documentFolder"
        private const val FLASH_MODE = "flashMode"
        private const val DETECT_MODE = "detectMode"
        private const val OVERFLOW_OPEN = "overflowOpen"
        private const val SHOW_ADJUSTMENTS = "showAdjustments"
        private const val SCAN_MODE = "scanMode"
        private const val BARCODE_MODE = "barcodeMode"
        private const val ID_KIND = "idKind"
        private const val ID_COMPOSITE = "idComposite"
        private const val ID_SHEET = "idSheet"
        private const val ID_SEALED = "idSealed"
        private const val ID_FINISH = "idFinish"
        private const val ID_COPIES = "idCopies"
        private const val BOOK_LAYOUT = "bookLayout"
        private const val BOOK_HALVES = "bookHalves"
        private const val INTRO_SHOWN_FOR = "introShownFor"
        private const val INTRO_MODE = "introMode"

        /** The keys [saver] writes: exactly the fields the screen kept in `rememberSaveable` before C3. */
        internal val SAVED_KEYS: Set<String> = setOf(
            REVIEWING, REVIEW_INDEX, RETAKE_INDEX, RETURN_TO_REVIEW, CONFIRM_QUIT, DOCUMENT_NAME, SAVE_AS_IMAGES, DOCUMENT_FOLDER,
            FLASH_MODE, DETECT_MODE, OVERFLOW_OPEN, SHOW_ADJUSTMENTS,
            SCAN_MODE, BARCODE_MODE, ID_KIND, ID_COMPOSITE, ID_SEALED, ID_SHEET, ID_FINISH, ID_COPIES, BOOK_LAYOUT, BOOK_HALVES, INTRO_SHOWN_FOR, INTRO_MODE,
        )

        /**
         * Saves what survives rotation and process death. [fresh] makes the holder the restored values are put into,
         * so the unsaved fields start from their first values, as they did with `remember`.
         */
        fun saver(fresh: () -> CameraScannerState): Saver<CameraScannerState, Any> = mapSaver(
            save = { state ->
                mapOf(
                    REVIEWING to state.reviewing,
                    REVIEW_INDEX to state.reviewIndex,
                    RETAKE_INDEX to state.retakeIndex,
                    RETURN_TO_REVIEW to state.returnToReview,
                    CONFIRM_QUIT to state.confirmQuit,
                    DOCUMENT_NAME to state.documentName,
                    SAVE_AS_IMAGES to state.saveAsImages,
                    DOCUMENT_FOLDER to state.documentFolder,
                    FLASH_MODE to state.flashMode.name,
                    DETECT_MODE to state.detectMode.name,
                    OVERFLOW_OPEN to state.overflowOpen,
                    SHOW_ADJUSTMENTS to state.showAdjustments,
                    SCAN_MODE to state.scanMode.name,
                    BARCODE_MODE to state.barcodeMode,
                    ID_KIND to state.idKind.name,
                    ID_COMPOSITE to state.idComposite,
                    ID_SEALED to ArrayList(state.idSealed),
                    ID_SHEET to state.idSheet?.let(::encodeIdSheet),
                    ID_FINISH to state.idFinish?.name,
                    ID_COPIES to state.idCopies,
                    BOOK_LAYOUT to state.bookLayout,
                    BOOK_HALVES to ArrayList(state.bookHalves),
                    INTRO_SHOWN_FOR to ArrayList(state.introShownFor),
                    INTRO_MODE to state.introMode,
                )
            },
            restore = { saved ->
                fresh().apply {
                    reviewing = saved[REVIEWING] as Boolean
                    reviewIndex = saved[REVIEW_INDEX] as Int
                    retakeIndex = saved[RETAKE_INDEX] as Int
                    returnToReview = saved[RETURN_TO_REVIEW] as Boolean
                    confirmQuit = saved[CONFIRM_QUIT] as Boolean
                    documentName = saved[DOCUMENT_NAME] as String
                    saveAsImages = saved[SAVE_AS_IMAGES] as? Boolean ?: false
                    documentFolder = saved[DOCUMENT_FOLDER] as String
                    flashMode = FlashMode.valueOf(saved[FLASH_MODE] as String)
                    detectMode = DetectMode.valueOf(saved[DETECT_MODE] as String)
                    overflowOpen = saved[OVERFLOW_OPEN] as Boolean
                    showAdjustments = saved[SHOW_ADJUSTMENTS] as Boolean
                    scanMode = ScanMode.valueOf(saved[SCAN_MODE] as String)
                    barcodeMode = saved[BARCODE_MODE] as Boolean
                    idKind = IdCardKind.valueOf(saved[ID_KIND] as String)
                    idComposite = saved[ID_COMPOSITE] as String?
                    idSealed = (saved[ID_SEALED] as? List<*>).orEmpty().map { it as String }
                    idSheet = (saved[ID_SHEET] as? String)?.let(::decodeIdSheet)
                    idFinish = IdFinish.entries.firstOrNull { it.name == saved[ID_FINISH] }
                    idCopies = saved[ID_COPIES] as? Int ?: 0
                    bookLayout = saved[BOOK_LAYOUT] as Int
                    bookHalves = (saved[BOOK_HALVES] as List<*>).map { it as String }
                    introShownFor = (saved[INTRO_SHOWN_FOR] as List<*>).map { it as String }
                    introMode = saved[INTRO_MODE] as String?
                }
            }
        )
    }
}

/**
 * U2 (F395), U1 (UX3): the detect mode a new camera screen opens in. Anyone who has used the camera keeps their saved
 * choice; a new install (or a screen-reader phone) with none starts in Auto, an update with none keeps Manual, the
 * earlier default ([initialDetectMode]). The default is saved the first time, so a later update cannot flip it.
 */
internal fun firstDetectMode(prefs: ScannerPrefs, freshInstall: Boolean, touchExploration: Boolean = false): DetectMode {
    val saved = prefs.getString("detect", null)
    val name = initialDetectMode(saved, freshInstall = freshInstall, known = DetectMode.entries.map { it.name }, touchExploration = touchExploration)
    if (saved != name) prefs.edit { putString("detect", name) }
    return DetectMode.valueOf(name)
}

/**
 * The camera screen's state holder, kept across rotation and process death for the fields [CameraScannerState.saver]
 * saves. [prefs] is the screen's scanner_prefs. [initialMode] and [initialFolder] are only first values: as with the
 * `rememberSaveable` calls they replace, a later change is ignored.
 */
@Composable
internal fun rememberCameraScannerState(
    prefs: ScannerPrefs,
    context: Context,
    initialMode: String,
    initialFolder: String,
): CameraScannerState {
    val freshInstall = remember(context) { isFreshInstall(context) }
    val saver = remember(prefs) { CameraScannerState.saver(fresh = { CameraScannerState(prefs, freshInstall = freshInstall) }) }
    return rememberSaveable(saver = saver) {
        // Only for a new screen: a restored one keeps its saved mode and never reads or writes the default.
        CameraScannerState(
            prefs,
            initialFolder = initialFolder,
            initialMode = initialMode,
            startDetectMode = firstDetectMode(prefs, freshInstall, isTouchExplorationOn(context)),
            freshInstall = freshInstall,
        )
    }
}

/**
 * HD capture when the camera opens: the saved choice when there is one; else off on a low-memory phone that is a fresh
 * install ([DeviceMemory.hdCaptureDefault]); else on (what every earlier version did, so an update changes nothing).
 */
internal fun startingHdCapture(saved: Boolean?, lowMemory: Boolean, freshInstall: Boolean = true): Boolean =
    saved ?: if (lowMemory && freshInstall) DeviceMemory.hdCaptureDefault(low = true) else initialHdCapture(null)

/** [startingHdCapture] from the saved prefs; a low-memory default that was applied is saved, so a later update cannot flip it. */
internal fun firstHdCapture(prefs: ScannerPrefs, freshInstall: Boolean, lowMemory: Boolean): Boolean {
    val saved = if (prefs.contains("hd")) prefs.getBoolean("hd", true) else null
    val value = startingHdCapture(saved, lowMemory, freshInstall)
    if (saved == null && value != initialHdCapture(null)) prefs.edit { putBoolean("hd", value) }
    return value
}
