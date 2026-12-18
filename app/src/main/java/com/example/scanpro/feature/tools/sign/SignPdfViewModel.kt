package com.example.scanpro.feature.tools.sign

import com.example.scanpro.feature.tools.edit.target
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SignPdfEngine
import com.example.scanpro.imaging.SignPlacement
import com.example.scanpro.imaging.StampGesture
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.core.text.isOutOfSpace
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** What the Sign PDF screen shows. [visible] false means the tool is not open. */
data class SignUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    /** Set when the file needs a password to open; [wrongPassword] when the last one given did not work. */
    val passwordFor: Uri? = null,
    val wrongPassword: Boolean = false,
    val failed: Boolean = false,
    /** With [failed]: the phone is full, which is what the screen should say instead of a general failure. */
    val noSpace: Boolean = false,
    val file: File? = null,
    val sourceName: String = "",
    val pageCount: Int = 0,
    val wasProtected: Boolean = false,
    /** The file already carries a digital signature, which the saved copy will no longer validate (F215). */
    val digitallySigned: Boolean = false,
    val page: Int = 0,
    val placements: List<SignPlacement> = emptyList(),
    /** Index into [placements] of the stamp being edited, or -1. */
    val selected: Int = -1,
    /** Why the last signature or text could not be added (a string resource), until the message is closed. */
    val stampError: Int? = null
)

/**
 * Holds the Sign PDF session (a working copy of the PDF and the stamps placed so far) outside the screen, so
 * turning the phone loses nothing. Passwords are used once to make the working copy and never stored. Everything
 * here is app-private cache and is deleted when the tool is closed.
 */
@HiltViewModel
class SignPdfViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: SignatureLibrary,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(restore() ?: SignUiState())

    // B09: what a stamp is kept inside. Page shapes (height / width) are noted as pages are drawn; stamp shapes are
    // read from each picture's header once. Until both are known a stamp is only kept centred on the page, as before.
    private val pageAspects = ConcurrentHashMap<Int, Float>()
    private val stampAspects = ConcurrentHashMap<String, Float>()

    private fun stampAspect(file: File): Float? = stampAspects[file.absolutePath] ?: run {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) (bounds.outHeight.toFloat() / bounds.outWidth).also { stampAspects[file.absolutePath] = it } else null
    }

    private fun fitted(p: SignPlacement): SignPlacement {
        val page = pageAspects[p.pageIndex] ?: return p
        val stamp = stampAspect(p.imageFile) ?: return p
        return fitStamp(p, stamp, page)
    }
    val state: StateFlow<SignUiState> = _state.asStateFlow()

    init {
        // Kept in the saved state as it changes, so the stamps placed so far come back after the system closed the
        // app in the background (R94: Sign PDF closed and every stamp was lost). Not for a file that had a password:
        // the result is locked again with the password typed, which is held in memory only and never stored.
        viewModelScope.launch {
            _state.collect { st ->
                val file = st.file
                if (!st.visible || file == null || st.wasProtected || st.loading) {
                    saved.remove<String>(KEY_FILE)
                    return@collect
                }
                saved[KEY_FILE] = file.absolutePath
                saved[KEY_NAME] = st.sourceName
                saved[KEY_PAGES] = st.pageCount
                saved[KEY_SIGNED] = st.digitallySigned
                saved[KEY_PAGE] = st.page
                saved[KEY_STAMPS] = ArrayList(st.placements.map { it.imageFile.absolutePath })
                saved[KEY_TEXTS] = ArrayList(st.placements.map { it.text.orEmpty() })
                saved[KEY_TEXT_INFO] = st.placements.flatMap { listOf(it.textArgb, if (it.textBold) 1 else 0) }.toIntArray()
                saved[KEY_GEOMETRY] = st.placements.flatMap {
                    listOf(it.pageIndex.toFloat(), it.centerX, it.centerY, it.widthFraction, it.rotationDegrees)
                }.toFloatArray()
            }
        }
    }

    /** The session saved before the system closed the app, when its working copy and stamp pictures are still there. */
    private fun restore(): SignUiState? {
        val path = saved.get<String>(KEY_FILE) ?: return null
        val file = File(path).takeIf { it.isFile } ?: return null
        val stamps = saved.get<ArrayList<String>>(KEY_STAMPS).orEmpty()
        val geometry = saved.get<FloatArray>(KEY_GEOMETRY) ?: FloatArray(0)
        if (geometry.size != stamps.size * 5) return null
        val texts = saved.get<ArrayList<String>>(KEY_TEXTS).orEmpty()
        val info = saved.get<IntArray>(KEY_TEXT_INFO) ?: IntArray(0)
        val placements = stamps.mapIndexedNotNull { i, stamp ->
            val image = File(stamp).takeIf { it.isFile } ?: return@mapIndexedNotNull null
            val g = i * 5
            val words = texts.getOrNull(i)?.takeIf { it.isNotEmpty() && info.size > i * 2 + 1 }
            SignPlacement(
                geometry[g].toInt(), image, geometry[g + 1], geometry[g + 2], geometry[g + 3], geometry[g + 4],
                words, if (words != null) info[i * 2] else 0xFF111111.toInt(), words != null && info[i * 2 + 1] == 1
            )
        }
        val pages = saved.get<Int>(KEY_PAGES) ?: return null
        return SignUiState(
            visible = true,
            file = file,
            sourceName = saved.get<String>(KEY_NAME).orEmpty(),
            pageCount = pages,
            digitallySigned = saved.get<Boolean>(KEY_SIGNED) ?: false,
            page = (saved.get<Int>(KEY_PAGE) ?: 0).coerceIn(0, (pages - 1).coerceAtLeast(0)),
            placements = placements
        )
    }

    /** Signatures kept earlier, newest first. */
    val savedSignatures: StateFlow<List<File>> = library.items

    private var openJob: Job? = null

    private fun stampDir(): File = File(context.cacheDir, "sign_stamps").also { it.mkdirs() }

    private fun newStampFile(): File = File(stampDir(), "stamp_${System.nanoTime()}.png")

    /** Opens [uri] for signing; [password] is given on the second try for a protected file. */
    fun open(uri: Uri, password: String? = null) {
        openJob?.cancel()
        deleteWorkingFiles(_state.value.file)
        _state.value = SignUiState(visible = true, loading = true)
        openJob = viewModelScope.launch {
            try {
                val copy = SignPdfEngine.prepare(context, uri, password)
                if (copy == null) {
                    _state.value = SignUiState(visible = true, passwordFor = uri)
                    return@launch
                }
                val pages = try {
                    withContext(Dispatchers.IO) { countPages(copy.file) }
                } catch (error: Exception) {
                    copy.file.delete()
                    throw error
                }
                val name = withContext(Dispatchers.IO) { PdfToolsEngine.sourceBaseName(context, uri) }
                val signed = withContext(Dispatchers.IO) { SignPdfEngine.hasDigitalSignature(copy.file) }
                _state.value = SignUiState(
                    visible = true,
                    file = copy.file,
                    sourceName = name,
                    pageCount = pages,
                    wasProtected = copy.wasProtected,
                    digitallySigned = signed
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: InvalidPasswordException) {
                _state.value = SignUiState(visible = true, passwordFor = uri, wrongPassword = true)
            } catch (error: Exception) {
                _state.value = SignUiState(visible = true, failed = true, noSpace = isOutOfSpace(error))
            }
        }
    }

    private fun countPages(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }

    /** Closes the tool and removes the working copy and every stamp picture. */
    fun close() {
        openJob?.cancel()
        deleteWorkingFiles(_state.value.file)
        _state.value = SignUiState()
    }

    private fun deleteWorkingFiles(file: File?) {
        file?.delete()
        File(context.cacheDir, "sign_stamps").deleteRecursively()
    }

    fun showPage(index: Int) {
        _state.update { s ->
            if (s.pageCount == 0) s else s.copy(page = index.coerceIn(0, s.pageCount - 1), selected = -1)
        }
    }

    /** A signature drawn just now; kept in the library for next time when [keep] is true. */
    fun addDrawnSignature(signature: Bitmap, keep: Boolean) {
        val target = _state.value.target()
        viewModelScope.launch(Dispatchers.IO) {
            val stamp = newStampFile()
            if (!makeStamp(stamp, target) { ImageProcessor.saveSignature(signature, stamp) }) return@launch
            // Keeping it for next time is an extra: if that fails, the signature is still placed and the screen says why.
            if (keep) {
                try {
                    library.save(signature)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    reportStampError(error, target)
                }
            }
            addPlacement(stamp, SIGNATURE_WIDTH, target)
        }
    }

    /** A signature from the library, copied so deleting it from the library later cannot break this session. */
    fun addSavedSignature(saved: File) {
        val target = _state.value.target()
        viewModelScope.launch(Dispatchers.IO) {
            val stamp = newStampFile()
            if (makeStamp(stamp, target) { saved.copyTo(stamp, overwrite = true) }) addPlacement(stamp, SIGNATURE_WIDTH, target)
        }
    }

    /**
     * The look of the PDF's own text near where a new stamp goes: a screen font of its family (serif, monospaced, sans)
     * and its weight, so the dialog's preview and the stamp's picture look roughly like what is saved. Plain sans when
     * the page has no text or cannot be read.
     */
    suspend fun matchedLook(): Pair<Typeface, Boolean> = withContext(Dispatchers.IO) {
        val s = _state.value
        val file = s.file ?: return@withContext Typeface.DEFAULT to false
        try {
            PdfToolsEngine.loadPdf(file).use { doc ->
                val page = doc.getPage(s.page.coerceIn(0, doc.numberOfPages - 1))
                val (w, h) = com.example.scanpro.imaging.PdfTextLayerMath.shownSize(page.cropBox.width, page.cropBox.height, page.rotation)
                val spans = com.example.scanpro.imaging.PdfTextEditor.spans(doc, s.page.coerceIn(0, doc.numberOfPages - 1)).filter { !it.invisible }
                // Where a new stamp starts (SIGNATURE/TEXT placement: centre 0.5, 0.8).
                val near = spans.minByOrNull { val dx = (it.left + it.right) / 2f - 0.5f * w; val dy = (it.top + it.bottom) / 2f - 0.8f * h; dx * dx + dy * dy }
                    ?: return@use Typeface.DEFAULT to false
                val family = com.example.scanpro.imaging.PdfTextEditor.familyOfName(near.fontName)
                val face = when (family) {
                    com.example.scanpro.imaging.PdfTextEditor.Family.SERIF -> Typeface.SERIF
                    com.example.scanpro.imaging.PdfTextEditor.Family.MONO -> Typeface.MONOSPACE
                    else -> Typeface.DEFAULT
                }
                Typeface.create(face, if (near.bold) Typeface.BOLD else Typeface.NORMAL) to near.bold
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Typeface.DEFAULT to false
        }
    }

    /**
     * A typed stamp, such as a date, drawn to a transparent picture so any script the phone can show is kept. With
     * [match] the saved copy gets the words as real text in the PDF's own font; the picture is the preview and fallback.
     */
    fun addText(
        text: String,
        color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF111111),
        typeface: Typeface? = Typeface.DEFAULT,
        match: Boolean = false
    ) {
        val clean = text.replace('\n', ' ').trim().take(MAX_TEXT_LENGTH)
        if (clean.isEmpty()) return
        val target = _state.value.target()
        viewModelScope.launch(Dispatchers.IO) {
            val look = if (match) matchedLook() else null
            val face = look?.first ?: typeface
            val stamp = newStampFile()
            val made = makeStamp(stamp, target) {
                val bitmap = textStampBitmap(clean, color.toArgb(), face)
                try {
                    ImageProcessor.saveSignature(bitmap, stamp)
                } finally {
                    bitmap.recycle()
                }
            }
            if (made) addPlacement(stamp, TEXT_WIDTH, target, if (match) Triple(clean, color.toArgb(), look?.second == true) else null)
        }
    }

    /** The page and working copy a stamp was asked for, so a slow build cannot land on another page or session. */
    private data class StampTarget(val file: File?, val page: Int)

    private fun SignUiState.target() = StampTarget(file, page)

    /**
     * Writes [stamp]'s picture with [write]; false when that failed. A full phone or a saved signature that has gone
     * used to reach the app's crash handler from these background jobs: now the part-written picture is deleted and
     * the screen says why.
     */
    private fun makeStamp(stamp: File, target: StampTarget, write: () -> Unit): Boolean = try {
        write()
        true
    } catch (cancelled: CancellationException) {
        stamp.delete()
        throw cancelled
    } catch (error: Exception) {
        stamp.delete()
        reportStampError(error, target)
        false
    }

    /** Says why a stamp could not be added, unless the session it was for has been closed or reopened meanwhile. */
    private fun reportStampError(error: Exception, target: StampTarget) {
        val message = outOfSpaceMessageRes(error) ?: R.string.err_could_not_save_signature
        _state.update { s -> if (s.visible && target.file != null && s.file == target.file) s.copy(stampError = message) else s }
    }

    /** The message about a signature or text that could not be added has been closed. */
    fun dismissStampError() {
        _state.update { it.copy(stampError = null) }
    }

    /** Adds the stamp to the page it was requested for; if the tool was closed or reopened meanwhile, deletes it. */
    private fun addPlacement(file: File, widthFraction: Float, target: StampTarget, matched: Triple<String, Int, Boolean>? = null) {
        var added = false
        _state.update { s ->
            added = false
            if (!s.visible || target.file == null || s.file != target.file) s
            else {
                added = true
                val placed = SignPlacement(target.page, file, 0.5f, 0.8f, widthFraction, 0f, matched?.first, matched?.second ?: 0xFF111111.toInt(), matched?.third ?: false)
                s.copy(placements = s.placements + placed, selected = s.placements.size)
            }
        }
        if (!added) file.delete()
    }

    fun select(index: Int) {
        _state.update { s -> if (index in s.placements.indices) s.copy(selected = index) else s.copy(selected = -1) }
    }

    /** Moves a stamp by a fraction of the page's width and height. */
    fun move(index: Int, dx: Float, dy: Float) = edit(index) {
        fitted(it.copy(centerX = (it.centerX + dx).coerceIn(0f, 1f), centerY = (it.centerY + dy).coerceIn(0f, 1f)))
    }

    fun resize(index: Int, widthFraction: Float) = edit(index) {
        fitted(it.copy(widthFraction = widthFraction.coerceIn(MIN_WIDTH, MAX_WIDTH)))
    }

    /**
     * Two fingers (or a TalkBack action) on stamp [index]: grows it by [zoom] and turns it by [twist] degrees from
     * [rawTurn], the angle before it clung to a quarter turn. True when the turn has just clung to one (a tick).
     */
    fun pinch(index: Int, zoom: Float, twist: Float, rawTurn: Float): Boolean {
        val now = _state.value.placements.getOrNull(index) ?: return false
        val step = StampGesture.step(
            StampGesture.Pose(now.centerX, now.centerY, now.widthFraction, now.rotationDegrees), rawTurn, 0f, 0f, zoom, twist, MIN_WIDTH, MAX_WIDTH
        )
        edit(index) { fitted(it.copy(widthFraction = step.pose.width, rotationDegrees = step.pose.rotation)) }
        return step.ticked
    }

    /** Turns a stamp; within a few degrees of straight or a quarter turn it snaps there, so 0 is easy to get back to. */
    fun rotate(index: Int, degrees: Float) = edit(index) { it.copy(rotationDegrees = snapRotation(degrees)) }

    /** A stamp taken off by [remove], kept so Undo can put it back where it was. */
    data class RemovedStamp(val file: File?, val index: Int, val placement: SignPlacement)

    /** Takes a stamp off; returns what Undo needs, or null when there was nothing to remove. The picture is kept. */
    fun remove(index: Int): RemovedStamp? {
        var removed: RemovedStamp? = null
        _state.update { s ->
            removed = null
            if (index !in s.placements.indices) s
            else {
                removed = RemovedStamp(s.file, index, s.placements[index])
                s.copy(placements = s.placements.filterIndexed { i, _ -> i != index }, selected = -1)
            }
        }
        return removed
    }

    /** Undo for [remove]: puts the stamp back at its place in the list, unless the session has changed since. */
    fun restoreRemoved(removed: RemovedStamp) {
        _state.update { s ->
            if (!s.visible || removed.file == null || s.file != removed.file || removed.placement in s.placements) s
            else {
                val at = removed.index.coerceIn(0, s.placements.size)
                s.copy(placements = s.placements.toMutableList().apply { add(at, removed.placement) }, selected = at)
            }
        }
    }

    /** Copies made by [copyToAllPages], kept so Undo can take them off again. */
    data class CopiedStamps(val file: File?, val image: File, val pages: Set<Int>)

    /**
     * Puts the same signature or text as stamp [index] on every other page that does not already carry it, at the same
     * place and size (kept whole on each page's shape). Returns the copies made; their pages are empty when every page
     * already had it.
     */
    suspend fun copyToAllPages(index: Int): CopiedStamps? {
        val start = _state.value
        val source = start.placements.getOrNull(index) ?: return null
        val file = start.file ?: return null
        // Copies land on pages not shown yet, so learn every page's shape first (B09 keeps a stamp whole on its page).
        withContext(Dispatchers.IO) { notePageAspects(file) }
        var copied: CopiedStamps? = null
        _state.update { s ->
            copied = null
            if (!s.visible || s.file != file || source !in s.placements) s
            else {
                val carrying = s.placements.filter { it.imageFile == source.imageFile }.map { it.pageIndex }.toSet()
                val copies = (0 until s.pageCount).filter { it !in carrying }.map { fitted(source.copy(pageIndex = it)) }
                copied = CopiedStamps(file, source.imageFile, copies.map { it.pageIndex }.toSet())
                if (copies.isEmpty()) s else s.copy(placements = s.placements + copies)
            }
        }
        return copied
    }

    /** Undo for [copyToAllPages]: takes the copies off again (moved ones too); the stamp copied from stays. */
    fun undoCopy(copied: CopiedStamps) {
        _state.update { s ->
            if (!s.visible || copied.file == null || s.file != copied.file || copied.pages.isEmpty()) s
            else {
                val kept = s.placements.filterNot { it.imageFile == copied.image && it.pageIndex in copied.pages }
                val stillSelected = s.placements.getOrNull(s.selected)?.let { kept.indexOf(it) } ?: -1
                s.copy(placements = kept, selected = stillSelected)
            }
        }
    }

    /** Notes the shape of every page of [file] not drawn yet; a page that cannot be read stays unknown (centred only). */
    private fun notePageAspects(file: File) {
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        if (pageAspects.containsKey(i)) continue
                        renderer.openPage(i).use { page -> if (page.width > 0) pageAspects[i] = page.height.toFloat() / page.width }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun edit(index: Int, change: (SignPlacement) -> SignPlacement) {
        _state.update { s ->
            if (index !in s.placements.indices) s
            else s.copy(placements = s.placements.mapIndexed { i, p -> if (i == index) change(p) else p })
        }
    }

    /** Page [index] of the working copy at [width] pixels wide, or null when it cannot be drawn. */
    suspend fun renderPage(file: File, index: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            file.setLastModified(System.currentTimeMillis())
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.openPage(index).use { page ->
                        if (page.width > 0) pageAspects[index] = page.height.toFloat() / page.width
                        val height = (width * page.height.toFloat() / page.width.toFloat()).toInt().coerceIn(1, MAX_PAGE_HEIGHT)
                        val bitmap = createBitmap(width, height)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    fun deleteSavedSignature(file: File) {
        viewModelScope.launch(Dispatchers.IO) { library.delete(file) }
    }

    override fun onCleared() {
        // The session is app-private cache; drop it with the screen's owner rather than leave pages around.
        deleteWorkingFiles(_state.value.file)
    }

    companion object {
        const val MIN_WIDTH = 0.05f
        const val MAX_WIDTH = 0.9f
        const val SIGNATURE_WIDTH = 0.35f
        const val TEXT_WIDTH = 0.3f

        /** [text] drawn on a transparent picture in [colorArgb] and [tf]: a typed signature, a date or initials stamp. */
        internal fun textStampBitmap(text: String, colorArgb: Int, tf: Typeface?): Bitmap {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorArgb
                textSize = TEXT_SIZE
                typeface = tf ?: Typeface.DEFAULT
            }
            val padding = TEXT_PADDING
            val metrics = paint.fontMetrics
            val width = ceil(paint.measureText(text)).toInt() + padding * 2
            val height = ceil(metrics.descent - metrics.ascent).toInt() + padding * 2
            val bitmap = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
            Canvas(bitmap).drawText(text, padding.toFloat(), padding - metrics.ascent, paint)
            return bitmap
        }


        /**
         * [p] kept whole on its page (B09): no wider than the page and no taller than it for a stamp shaped
         * [stampAspect] (height / width) on a page shaped [pageAspect], and its centre far enough in that no edge hangs
         * off. Before, the centre alone was kept on the page, so half a stamp dragged to an edge was cut off in the copy.
         */
        internal fun fitStamp(p: SignPlacement, stampAspect: Float, pageAspect: Float): SignPlacement {
            if (stampAspect <= 0f || pageAspect <= 0f) return p
            val width = p.widthFraction.coerceIn(MIN_WIDTH, minOf(MAX_WIDTH, pageAspect / stampAspect).coerceAtLeast(MIN_WIDTH))
            val halfW = width / 2f
            val halfH = width * stampAspect / pageAspect / 2f
            return p.copy(
                widthFraction = width,
                centerX = p.centerX.coerceIn(halfW.coerceAtMost(0.5f), (1f - halfW).coerceAtLeast(0.5f)),
                centerY = p.centerY.coerceIn(halfH.coerceAtMost(0.5f), (1f - halfH).coerceAtLeast(0.5f))
            )
        }
        /** How close (in degrees) a turn must come to straight or a quarter turn to snap to it. */
        private const val SNAP_DEGREES = StampGesture.SNAP_DEGREES

        /** [degrees] snapped to -180, -90, 0, 90 or 180 when within [SNAP_DEGREES] of one, otherwise unchanged. */
        internal fun snapRotation(degrees: Float): Float =
            floatArrayOf(-180f, -90f, 0f, 90f, 180f).firstOrNull { abs(degrees - it) <= SNAP_DEGREES } ?: degrees

        private const val MAX_TEXT_LENGTH = 80
        private const val MAX_PAGE_HEIGHT = 4000
        private const val TEXT_SIZE = com.example.scanpro.imaging.SignGeometry.TEXT_STAMP_SIZE
        private const val TEXT_PADDING = 16
        private const val KEY_FILE = "sign_file"
        private const val KEY_NAME = "sign_name"
        private const val KEY_PAGES = "sign_pages"
        private const val KEY_SIGNED = "sign_signed"
        private const val KEY_PAGE = "sign_page"
        private const val KEY_STAMPS = "sign_stamps"
        private const val KEY_GEOMETRY = "sign_geometry"
        private const val KEY_TEXTS = "sign_texts"
        private const val KEY_TEXT_INFO = "sign_text_info"
    }
}
