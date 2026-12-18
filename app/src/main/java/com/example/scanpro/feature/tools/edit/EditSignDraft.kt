package com.example.scanpro.feature.tools.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.R
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.SignPlacement
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A stamp picture made and waiting for the tap that puts it on the page. */
internal data class ArmedStamp(val file: File, val widthFraction: Float)

/**
 * What Edit PDF's Sign mode holds before Save (W2-C): the stamps placed on pages (movable and resizable until the
 * session writes them into a working copy), the stamp waiting for a tap, and the Undo and Redo steps. [initials] are
 * the letters the fill-and-sign stamps keep on this phone; blank when none were given yet.
 */
internal data class SignDraftState(
    val placements: List<SignPlacement> = emptyList(),
    /** Index into [placements] of the stamp being adjusted, or -1. */
    val selected: Int = -1,
    val undo: List<List<SignPlacement>> = emptyList(),
    val redo: List<List<SignPlacement>> = emptyList(),
    val armed: ArmedStamp? = null,
    val initials: String = "",
    /** Why the last stamp could not be made (a string resource), until the message is closed; 0 for none. */
    val error: Int = 0
) {
    val isEmpty: Boolean get() = placements.isEmpty()
}

/**
 * The Sign mode's changes, kept in the session's view model so turning the phone loses nothing. Pictures are written to
 * the session's own folder (so the session's cleanup removes them), and the stamps placed so far are mirrored into the
 * saved state. Stamps are applied by the Sign PDF engine ([com.example.scanpro.imaging.SignPdfEngine.stamp]) when the
 * mode is left or the file is saved, so what is drawn here is what the tool would have written. Signatures kept in the
 * library are the ones the Sign PDF tool keeps.
 */
internal class EditSignDraft(
    private val context: Context,
    private val saved: SavedStateHandle,
    private val scope: CoroutineScope,
    private val library: SignatureLibrary,
    /** The folder the stamp pictures go to; null when no session is open. */
    private val stampDir: () -> File?
) {
    private val _state = MutableStateFlow(SignDraftState())
    val state: StateFlow<SignDraftState> = _state.asStateFlow()

    /** Signatures saved for next time, newest first (the Sign PDF tool's own library). */
    val savedSignatures: StateFlow<List<File>> get() = library.items

    private val aspects = ConcurrentHashMap<String, Float>()

    // Between the first change of a drag or slider gesture and its end, one Undo step covers all of it.
    private var gesture = false

    init {
        saved.get<String>(KEY_DRAFT)?.let(SignSnapshot::decode)?.let { snap ->
            val kept = snap.placements.filter { it.imageFile.exists() }
            _state.value = SignDraftState(placements = kept)
            noteAspects(kept)
        }
        // A stamp made but not yet placed comes back too (m-d), while its picture is still in the session's folder.
        saved.get<String>(KEY_ARMED)?.let(::decodeArmed)?.takeIf { it.file.exists() }?.let { armed ->
            _state.update { it.copy(armed = armed) }
        }
        // The initials the fill-and-sign stamps keep, read off the main thread (it is a file).
        scope.launch(Dispatchers.IO) {
            val kept = context.getSharedPreferences(FillScanViewModel.PREFS, Context.MODE_PRIVATE)
                .getString(FillScanViewModel.KEY_INITIALS, "").orEmpty()
            // Typed meanwhile (before the file was read): what was typed wins.
            _state.update { if (it.initials.isEmpty()) it.copy(initials = kept) else it }
        }
    }

    // ---- making a stamp -------------------------------------------------------------------------------------------

    /** A signature drawn just now; kept in the library for next time when [keep] is true. */
    fun addDrawn(signature: Bitmap, keep: Boolean) {
        makeStamp(SignPdfViewModel.SIGNATURE_WIDTH) { stamp ->
            ImageProcessor.saveSignature(signature, stamp)
            // Keeping it for next time is an extra: if that fails, the signature is still usable and the screen says why.
            if (keep) runCatching { library.save(signature) }.onFailure { if (it is CancellationException) throw it else fail(it) }
        }
    }

    /** A signature from the library, copied so deleting it from the library later cannot break this session. */
    fun addSaved(file: File) {
        makeStamp(SignPdfViewModel.SIGNATURE_WIDTH) { stamp -> file.copyTo(stamp, overwrite = true) }
    }

    /** A typed signature or text, drawn to a transparent picture so any script the phone can show is kept. */
    fun addText(text: String, color: Color, typeface: Typeface?) {
        val clean = text.replace('\n', ' ').trim().take(MAX_TEXT_LENGTH)
        if (clean.isEmpty()) return
        makeStamp(SignPdfViewModel.TEXT_WIDTH) { stamp -> writeText(clean, color, typeface, stamp) }
    }

    /** The initials stamp: false when no initials were given yet (the screen asks for them first). */
    fun addInitials(): Boolean {
        val letters = _state.value.initials
        if (letters.isBlank()) return false
        makeStamp(INITIALS_WIDTH) { stamp -> writeText(letters, INK, Typeface.DEFAULT_BOLD, stamp) }
        return true
    }

    /** Today's date as a stamp. */
    fun addDate() {
        val today = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date())
        makeStamp(DATE_WIDTH) { stamp -> writeText(today, INK, Typeface.DEFAULT, stamp) }
    }

    /** A picture chosen from the phone (a photographed signature), as a stamp. */
    fun addPicture(uri: Uri) {
        makeStamp(SignPdfViewModel.SIGNATURE_WIDTH) { stamp ->
            val bitmap = PdfAddImageTools.loadPicture(context, uri, PICTURE_PIXELS) ?: throw PictureUnreadable()
            try {
                ImageProcessor.saveSignature(bitmap, stamp)
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** Kept on this phone with the fill-and-sign stamps' initials (the same preference). */
    fun setInitials(value: String) {
        val clean = value.trim().take(6)
        _state.update { it.copy(initials = clean) }
        scope.launch(Dispatchers.IO) {
            context.getSharedPreferences(FillScanViewModel.PREFS, Context.MODE_PRIVATE).edit().putString(FillScanViewModel.KEY_INITIALS, clean).apply()
        }
        if (clean.isNotEmpty()) addInitials()
    }

    fun deleteSaved(file: File) {
        scope.launch(Dispatchers.IO) { library.delete(file) }
    }

    private fun writeText(text: String, color: Color, typeface: Typeface?, stamp: File) {
        val bitmap = SignPdfViewModel.textStampBitmap(text, color.toArgb(), typeface)
        try {
            ImageProcessor.saveSignature(bitmap, stamp)
        } finally {
            bitmap.recycle()
        }
    }

    private fun makeStamp(width: Float, write: (File) -> Unit) {
        val folder = stampDir()
        if (folder == null) { _state.update { it.copy(error = R.string.err_could_not_save_signature) }; return }
        scope.launch(Dispatchers.IO) {
            val stamp = File(folder, "stamp_${System.nanoTime()}.png")
            try {
                folder.mkdirs()
                write(stamp)
                noteAspect(stamp)
                // On the main thread, with the saved state: the stamp waiting for its tap survives the app being ended (m-d).
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(armed = ArmedStamp(stamp, width), selected = -1) }
                    persist()
                }
            } catch (cancelled: CancellationException) {
                stamp.delete()
                throw cancelled
            } catch (error: Exception) {
                stamp.delete()
                fail(error)
            }
        }
    }

    private class PictureUnreadable : Exception()

    private fun fail(error: Throwable) {
        val message = when {
            error is PictureUnreadable -> R.string.add_image_err_picture
            else -> outOfSpaceMessageRes(error) ?: R.string.err_could_not_save_signature
        }
        _state.update { it.copy(error = message) }
    }

    fun dismissError() { _state.update { it.copy(error = 0) } }

    /** The stamp waiting for a tap is dropped (its picture stays with the session until it ends). */
    fun disarm() { _state.update { it.copy(armed = null) }; persist() }

    // ---- placing and adjusting ---------------------------------------------------------------------------------

    /** Puts the waiting stamp on [page] with its middle at ([x], [y]), fractions of the page; false when none was waiting. */
    fun place(page: Int, x: Float, y: Float, pageAspect: Float): Boolean {
        var placed = false
        _state.update { s ->
            val armed = s.armed ?: return@update s
            placed = true
            val one = fit(SignPlacement(page, armed.file, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), armed.widthFraction, 0f), pageAspect)
            val next = s.placements + one
            s.copy(placements = next, selected = next.lastIndex, undo = s.undo + listOf(s.placements), redo = emptyList(), armed = null)
        }
        if (placed) persist()
        return placed
    }

    fun select(index: Int) {
        _state.update { s -> s.copy(selected = if (index in s.placements.indices) index else -1) }
    }

    /** A drag or slider gesture starts: everything it changes is one Undo step. */
    fun beginChange() {
        if (gesture) return
        gesture = true
        _state.update { s -> s.copy(undo = s.undo + listOf(s.placements), redo = emptyList()) }
    }

    fun endChange() { gesture = false; persist() }

    /** Moves a stamp by a fraction of its page's width and height. */
    fun move(index: Int, dx: Float, dy: Float, pageAspect: Float) = edit(index) {
        fit(it.copy(centerX = (it.centerX + dx).coerceIn(0f, 1f), centerY = (it.centerY + dy).coerceIn(0f, 1f)), pageAspect)
    }

    fun resize(index: Int, widthFraction: Float, pageAspect: Float) = edit(index) {
        fit(it.copy(widthFraction = widthFraction.coerceIn(SignPdfViewModel.MIN_WIDTH, SignPdfViewModel.MAX_WIDTH)), pageAspect)
    }

    private fun edit(index: Int, change: (SignPlacement) -> SignPlacement) {
        val own = !gesture
        if (own) beginChange()
        _state.update { s ->
            if (index !in s.placements.indices) s
            else s.copy(placements = s.placements.mapIndexed { i, p -> if (i == index) change(p) else p })
        }
        if (own) endChange()
    }

    /** Takes the stamp off the page (Undo puts it back). */
    fun remove(index: Int) {
        _state.update { s ->
            if (index !in s.placements.indices) s
            else s.copy(
                placements = s.placements.filterIndexed { i, _ -> i != index }, selected = -1,
                undo = s.undo + listOf(s.placements), redo = emptyList()
            )
        }
        persist()
    }

    fun undo() {
        _state.update { s ->
            val back = s.undo.lastOrNull() ?: return@update s
            s.copy(placements = back, undo = s.undo.dropLast(1), redo = s.redo + listOf(s.placements), selected = -1, armed = null)
        }
        persist()
    }

    fun redo() {
        _state.update { s ->
            val forward = s.redo.lastOrNull() ?: return@update s
            s.copy(placements = forward, redo = s.redo.dropLast(1), undo = s.undo + listOf(s.placements), selected = -1, armed = null)
        }
        persist()
    }

    /** What the mode holds now, as the session writes it into a working copy. */
    fun snapshot(): SignSnapshot = _state.value.let { SignSnapshot(it.placements, it.undo) }

    /** Puts a stamp set taken back from a working copy into the editor, with its Undo steps. */
    fun restore(snapshot: SignSnapshot) {
        val kept = snapshot.placements.filter { it.imageFile.exists() }
        noteAspects(kept)
        _state.update { it.copy(placements = kept, undo = snapshot.history, redo = emptyList(), selected = -1, armed = null) }
        persist()
    }

    /** Leaves nothing placed (the mode was left with its stamps written, or the session ended). The initials stay. */
    fun clear() {
        gesture = false
        _state.update { it.copy(placements = emptyList(), selected = -1, undo = emptyList(), redo = emptyList(), armed = null, error = 0) }
        saved.remove<String>(KEY_DRAFT)
        saved.remove<String>(KEY_ARMED)
    }

    // ---- keeping stamps whole on their page ---------------------------------------------------------------------

    private fun fit(p: SignPlacement, pageAspect: Float): SignPlacement {
        val stamp = aspects[p.imageFile.absolutePath] ?: return p
        return SignPdfViewModel.fitStamp(p, stamp, pageAspect)
    }

    private fun noteAspects(list: List<SignPlacement>) {
        if (list.isEmpty()) return
        scope.launch(Dispatchers.IO) { list.forEach { noteAspect(it.imageFile) } }
    }

    private fun noteAspect(file: File) {
        if (aspects.containsKey(file.absolutePath)) return
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) aspects[file.absolutePath] = bounds.outHeight.toFloat() / bounds.outWidth
    }

    /**
     * Mirrors the stamps placed and the one waiting for its tap into the saved state, so they come back after the system
     * ends the app. Undo and Redo steps are kept for the session only (m-d): after such a restart they start empty, as
     * a long history would not fit the saved state's size limit.
     */
    private fun persist() {
        val s = _state.value
        if (s.placements.isEmpty()) saved.remove<String>(KEY_DRAFT)
        else saved[KEY_DRAFT] = SignSnapshot(s.placements, emptyList()).encode()
        val armed = s.armed
        if (armed == null) saved.remove<String>(KEY_ARMED) else saved[KEY_ARMED] = "${armed.widthFraction}\n${armed.file.path}"
    }

    private fun decodeArmed(value: String): ArmedStamp? {
        val width = value.substringBefore('\n').toFloatOrNull() ?: return null
        val path = value.substringAfter('\n', "").takeIf { it.isNotEmpty() } ?: return null
        return ArmedStamp(File(path), width)
    }

    companion object {
        private const val KEY_DRAFT = "pdfedit_sign_draft"
        private const val KEY_ARMED = "pdfedit_sign_armed"
        private const val MAX_TEXT_LENGTH = 80
        private const val PICTURE_PIXELS = 1200
        const val INITIALS_WIDTH = 0.12f
        const val DATE_WIDTH = 0.25f
        private val INK = Color(0xFF111111)
    }
}
