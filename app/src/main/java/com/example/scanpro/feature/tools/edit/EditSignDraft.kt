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
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignStamps
import com.example.scanpro.imaging.BlankAreaFinder
import com.example.scanpro.imaging.SignSpots
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.SignPlacement
import com.example.scanpro.imaging.StampGesture
import java.io.File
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
internal data class ArmedStamp(
    val file: File,
    val widthFraction: Float,
    /** Match PDF: the words, written as real text in the PDF's own font when saved; null for a picture stamp. */
    val text: String? = null,
    val textArgb: Int = 0xFF111111.toInt(),
    val textBold: Boolean = false
) {
    /** For the saved state and for kept work; read again by [decode]. The words come last: they hold no line break. */
    fun encode(): String = listOf(widthFraction.toString(), file.path, textArgb.toString(), textBold.toString(), text.orEmpty()).joinToString("\n")

    companion object {
        fun decode(value: String): ArmedStamp? {
            val parts = value.split('\n', limit = 5)
            val width = parts.getOrNull(0)?.toFloatOrNull() ?: return null
            val path = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
            return ArmedStamp(
                File(path), width, parts.getOrNull(4)?.takeIf { it.isNotEmpty() },
                parts.getOrNull(2)?.toIntOrNull() ?: INK_ARGB, parts.getOrNull(3) == "true"
            )
        }
    }
}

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
    val error: Int = 0,
    /** E22: how the next date stamp is written and its colour, remembered on this phone. */
    val dateFormat: SignDateFormat = SignDateFormat.DAY_MONTH_YEAR,
    val dateArgb: Int = INK_ARGB,
    /** E23: a faint note about the selected stamp (moved clear of the text, or covering it); 0 for none. */
    val notice: Int = 0
) {
    val isEmpty: Boolean get() = placements.isEmpty()

    /** The date stamp's look when stamp [index] is a date, so its chips can restyle it (E22); null otherwise. */
    fun dateOf(index: Int): SignDateStamp? = placements.getOrNull(index)?.let { SignDateStamp.of(it.imageFile) }

    /** The pages carrying the same picture as stamp [index] (E6). */
    fun pagesWith(index: Int): Set<Int> {
        val p = placements.getOrNull(index) ?: return emptySet()
        return placements.filter { it.imageFile == p.imageFile }.mapTo(HashSet()) { it.pageIndex }
    }
}

private const val INK_ARGB = 0xFF111111.toInt()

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
        saved.get<String>(KEY_ARMED)?.let(ArmedStamp::decode)?.takeIf { it.file.exists() }?.let { armed ->
            _state.update { it.copy(armed = armed) }
        }
        // The initials the fill-and-sign stamps keep, read off the main thread (it is a file).
        scope.launch(Dispatchers.IO) {
            val kept = context.getSharedPreferences(FillScanViewModel.PREFS, Context.MODE_PRIVATE)
                .getString(FillScanViewModel.KEY_INITIALS, "").orEmpty()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val format = prefs.getString(KEY_DATE_FORMAT, null)?.let { runCatching { SignDateFormat.valueOf(it) }.getOrNull() } ?: SignDateFormat.DAY_MONTH_YEAR
            val argb = prefs.getInt(KEY_DATE_ARGB, INK_ARGB)
            // Typed meanwhile (before the file was read): what was typed wins.
            _state.update { (if (it.initials.isEmpty()) it.copy(initials = kept) else it).copy(dateFormat = format, dateArgb = argb) }
        }
    }

    // ---- making a stamp -------------------------------------------------------------------------------------------

    /** A signature drawn just now; kept in the library for next time when [keep] is true. */
    fun addDrawn(signature: Bitmap, keep: Boolean) {
        makeStamp(SignStamps.SIGNATURE_WIDTH) { stamp ->
            ImageProcessor.saveSignature(signature, stamp)
            // Keeping it for next time is an extra: if that fails, the signature is still usable and the screen says why.
            if (keep) runCatching { library.save(signature) }.onFailure { if (it is CancellationException) throw it else fail(it) }
        }
    }

    /** A signature from the library, copied so deleting it from the library later cannot break this session. */
    fun addSaved(file: File) {
        makeStamp(SignStamps.SIGNATURE_WIDTH) { stamp -> file.copyTo(stamp, overwrite = true) }
    }

    /**
     * A typed signature or text, drawn to a transparent picture so any script the phone can show is kept. With [match]
     * (Match PDF) the saved copy gets the words as real text in the PDF's own font ([bold] its weight); the picture is
     * then the preview and the fallback.
     */
    fun addText(text: String, color: Color, typeface: Typeface?, match: Boolean = false, bold: Boolean = false) {
        val clean = text.replace('\n', ' ').trim().takeWhole(MAX_TEXT_LENGTH)
        if (clean.isEmpty()) return
        makeStamp(SignStamps.TEXT_WIDTH, matched = if (match) Triple(clean, color.toArgb(), bold) else null) { stamp -> writeText(clean, color, typeface, stamp) }
    }

    /** The initials stamp: false when no initials were given yet (the screen asks for them first). */
    fun addInitials(): Boolean {
        val letters = _state.value.initials
        if (letters.isBlank()) return false
        makeStamp(INITIALS_WIDTH) { stamp -> writeText(letters, INK, Typeface.DEFAULT_BOLD, stamp) }
        return true
    }

    /** Today's date as a stamp, in the remembered format and colour (E22). */
    fun addDate(now: Long = System.currentTimeMillis()) {
        val s = _state.value
        val date = SignDateStamp(s.dateFormat, s.dateArgb, now)
        makeStamp(DATE_WIDTH, name = { folder -> date.fileIn(folder) }) { stamp -> writeText(date.text, Color(date.argb), Typeface.DEFAULT, stamp) }
    }

    /**
     * E22: the next date's format and colour, remembered on this phone; with [index] set to a placed date stamp, that
     * stamp is redrawn in them too (same day, same place; one Undo step).
     */
    fun setDateStyle(format: SignDateFormat, argb: Int, index: Int = -1) {
        _state.update { it.copy(dateFormat = format, dateArgb = argb) }
        scope.launch(Dispatchers.IO) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_DATE_FORMAT, format.name).putInt(KEY_DATE_ARGB, argb).apply()
        }
        val old = _state.value.placements.getOrNull(index) ?: return
        val was = SignDateStamp.of(old.imageFile) ?: return
        val date = was.copy(format = format, argb = argb)
        if (date == was) return
        val folder = stampDir() ?: return
        scope.launch(Dispatchers.IO) {
            val stamp = date.fileIn(folder)
            try {
                folder.mkdirs()
                writeText(date.text, Color(date.argb), Typeface.DEFAULT, stamp)
                noteAspect(stamp)
                noteAspect(old.imageFile)
                withContext(Dispatchers.Main) {
                    _state.update { s ->
                        val at = s.placements.indexOf(old)
                        if (at < 0) s
                        else {
                            // Same height as before: the new words may be longer or shorter.
                            val oldAspect = aspects[old.imageFile.absolutePath] ?: 0f
                            val newAspect = aspects[stamp.absolutePath] ?: 0f
                            val width = if (oldAspect > 0f && newAspect > 0f) old.widthFraction * oldAspect / newAspect else old.widthFraction
                            val next = old.copy(imageFile = stamp, widthFraction = width.coerceIn(SignStamps.MIN_WIDTH, SignStamps.MAX_WIDTH))
                            s.copy(
                                placements = s.placements.mapIndexed { i, p -> if (i == at) next else p },
                                undo = s.undo + listOf(s.placements), redo = emptyList(), selected = at
                            )
                        }
                    }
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

    /** A picture chosen from the phone (a photographed signature), as a stamp. */
    fun addPicture(uri: Uri) {
        makeStamp(SignStamps.SIGNATURE_WIDTH) { stamp ->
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
        val clean = value.trim().takeWhole(6)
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
        val bitmap = SignStamps.textStampBitmap(text, color.toArgb(), typeface)
        try {
            ImageProcessor.saveSignature(bitmap, stamp)
        } finally {
            bitmap.recycle()
        }
    }

    private fun makeStamp(
        width: Float,
        matched: Triple<String, Int, Boolean>? = null,
        name: (File) -> File = { File(it, "stamp_${System.nanoTime()}.png") },
        write: (File) -> Unit
    ) {
        val folder = stampDir()
        if (folder == null) { _state.update { it.copy(error = R.string.err_could_not_save_signature) }; return }
        scope.launch(Dispatchers.IO) {
            val stamp = name(folder)
            try {
                folder.mkdirs()
                write(stamp)
                noteAspect(stamp)
                // On the main thread, with the saved state: the stamp waiting for its tap survives the app being ended (m-d).
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(armed = ArmedStamp(stamp, width, matched?.first, matched?.second ?: INK_ARGB, matched?.third ?: false), selected = -1, notice = 0)
                    }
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

    /**
     * Puts the waiting stamp on [page] with its middle at ([x], [y]), fractions of the page; false when none was waiting.
     * With the page's [facts] (E23), a stamp dropped over words or ink is moved to the nearest blank place and a faint
     * note says so; [widthLimit] keeps it no wider than a suggested place.
     */
    fun place(page: Int, x: Float, y: Float, pageAspect: Float, facts: SignStamps.PageFacts? = null, widthLimit: Float = 1f): Boolean {
        var placed: SignPlacement? = null
        _state.update { s ->
            val armed = s.armed ?: return@update s
            val width = armed.widthFraction.coerceAtMost(widthLimit.coerceAtLeast(SignStamps.MIN_WIDTH))
            val one = fit(
                SignPlacement(page, armed.file, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), width, 0f, armed.text, armed.textArgb, armed.textBold),
                pageAspect
            )
            placed = one
            val next = s.placements + one
            s.copy(placements = next, selected = next.lastIndex, undo = s.undo + listOf(s.placements), redo = emptyList(), armed = null, notice = 0)
        }
        val one = placed ?: return false
        persist()
        if (facts != null) clearOfContent(one, pageAspect, facts, moveIt = true)
        return true
    }

    /**
     * Puts the stamp just made on [page] by itself, selected, as soon as the page is shown: a signature that waited for a
     * tap looked lost (the owner's report). See [SignSpots.firstPlace] for where; one Undo step takes it off again.
     */
    fun placeByItself(page: Int, pageAspect: Float, facts: SignStamps.PageFacts) {
        val waiting = _state.value.armed ?: return
        scope.launch(Dispatchers.Default) {
            noteAspect(waiting.file)
            val stampAspect = aspects[waiting.file.absolutePath] ?: 0.3f
            val now = _state.value
            val taken = now.placements.filter { it.pageIndex == page }.map { areaOf(it, aspects[it.imageFile.absolutePath] ?: 0.3f, pageAspect) }
            val kind = if (SignDateStamp.of(waiting.file) != null) SignSpots.Kind.DATE else SignSpots.Kind.SIGNATURE
            val at = SignSpots.firstPlace(
                kind, waiting.widthFraction, waiting.widthFraction * stampAspect / pageAspect, facts.spots, facts.wordAreas, facts.ink, taken, pageAspect
            )
            withContext(Dispatchers.Main) {
                // Placed by a tap, cancelled or replaced meanwhile: nothing to do.
                if (_state.value.armed?.file != waiting.file) return@withContext
                if (place(page, (at.left + at.right) / 2f, (at.top + at.bottom) / 2f, pageAspect, widthLimit = at.width)) {
                    _state.update { it.copy(notice = R.string.sign_placed_hint) }
                }
            }
        }
    }

    /**
     * E23: puts the waiting stamp (or moves the selected one) on a suggested [spot] of [page]: its bottom on the spot's
     * line, its middle at the spot's middle, no wider than the spot. False when nothing was waiting or selected.
     */
    fun placeAt(spot: SignSpots.Spot, page: Int, pageAspect: Float): Boolean {
        val s = _state.value
        val file = s.armed?.file ?: s.placements.getOrNull(s.selected)?.imageFile ?: return false
        val stampAspect = aspects[file.absolutePath] ?: 0.3f
        val width = (s.armed?.widthFraction ?: s.placements[s.selected].widthFraction).coerceAtMost(spot.maxWidth * 0.95f).coerceAtLeast(SignStamps.MIN_WIDTH)
        val height = width * stampAspect / pageAspect
        val y = spot.baseY - height / 2f - 0.004f
        if (s.armed != null) return place(page, spot.centreX, y, pageAspect, widthLimit = width)
        val index = s.selected
        val now = s.placements[index]
        edit(index) { fit(it.copy(pageIndex = page, centerX = spot.centreX, centerY = y, widthFraction = width), pageAspect) }
        return _state.value.placements.getOrNull(index) != now
    }

    /**
     * E23: checks stamp [index] against the page's words and ink; when it covers them, [moveIt] moves it to the nearest
     * blank place (a faint "moved" note), otherwise a faint "covers text" note offers to.
     */
    fun checkClear(index: Int, pageAspect: Float, facts: SignStamps.PageFacts?, moveIt: Boolean = false) {
        val p = _state.value.placements.getOrNull(index) ?: return
        if (facts == null) return
        clearOfContent(p, pageAspect, facts, moveIt)
    }

    private fun clearOfContent(p: SignPlacement, pageAspect: Float, facts: SignStamps.PageFacts, moveIt: Boolean) {
        scope.launch(Dispatchers.Default) {
            noteAspect(p.imageFile)
            val stampAspect = aspects[p.imageFile.absolutePath] ?: return@launch
            val area = areaOf(p, stampAspect, pageAspect)
            val words = facts.wordAreas
            if (!SignSpots.overlaps(area, words, facts.ink)) return@launch
            val moved = if (moveIt) SignSpots.nudge(area, words, facts.ink, pageAspect) else null
            withContext(Dispatchers.Main) {
                _state.update { s ->
                    val at = s.placements.indexOf(p)
                    if (at < 0) s
                    else if (moved == null) s.copy(notice = R.string.r6_sign_covers_text)
                    else {
                        val next = p.copy(centerX = (moved.left + moved.right) / 2f, centerY = (moved.top + moved.bottom) / 2f)
                        s.copy(placements = s.placements.mapIndexed { i, q -> if (i == at) next else q }, notice = R.string.r6_sign_moved_clear)
                    }
                }
                persist()
            }
        }
    }

    /** E23: moves stamp [index] off the words and ink it covers, to the nearest blank place (one Undo step). */
    fun moveClear(index: Int, pageAspect: Float, facts: SignStamps.PageFacts?) {
        val p = _state.value.placements.getOrNull(index) ?: return
        if (facts == null) return
        _state.update { s -> s.copy(undo = s.undo + listOf(s.placements), redo = emptyList(), notice = 0) }
        clearOfContent(p, pageAspect, facts, moveIt = true)
    }

    fun dismissNotice() { _state.update { it.copy(notice = 0) } }

    private fun areaOf(p: SignPlacement, stampAspect: Float, pageAspect: Float): BlankAreaFinder.Area {
        val halfW = p.widthFraction / 2f
        val halfH = p.widthFraction * stampAspect / pageAspect / 2f
        return BlankAreaFinder.Area(p.centerX - halfW, p.centerY - halfH, p.centerX + halfW, p.centerY + halfH)
    }

    fun select(index: Int) {
        _state.update { s -> s.copy(selected = if (index in s.placements.indices) index else -1, notice = 0) }
    }

    /** A drag or slider gesture starts: everything it changes is one Undo step. */
    fun beginChange() {
        if (gesture) return
        gesture = true
        // A note about where the stamp was is out of date once it is taken hold of.
        _state.update { s -> s.copy(undo = s.undo + listOf(s.placements), redo = emptyList(), notice = 0) }
    }

    fun endChange() {
        gesture = false
        // A gesture that changed nothing leaves no Undo step.
        _state.update { s -> if (s.undo.lastOrNull() == s.placements) s.copy(undo = s.undo.dropLast(1)) else s }
        persist()
    }

    /** Moves a stamp by a fraction of its page's width and height. */
    fun move(index: Int, dx: Float, dy: Float, pageAspect: Float) = edit(index) {
        fit(it.copy(centerX = (it.centerX + dx).coerceIn(0f, 1f), centerY = (it.centerY + dy).coerceIn(0f, 1f)), pageAspect)
    }

    fun resize(index: Int, widthFraction: Float, pageAspect: Float) = edit(index) {
        fit(it.copy(widthFraction = widthFraction.coerceIn(SignStamps.MIN_WIDTH, SignStamps.MAX_WIDTH)), pageAspect)
    }

    /**
     * Two fingers (or a TalkBack action) on stamp [index]: grows it by [zoom] and turns it by [twist] degrees from
     * [rawTurn], the angle before it clung to a quarter turn. True when the turn has just clung to one (a tick).
     */
    fun pinch(index: Int, zoom: Float, twist: Float, rawTurn: Float, pageAspect: Float): Boolean {
        val now = _state.value.placements.getOrNull(index) ?: return false
        val step = StampGesture.step(
            StampGesture.Pose(now.centerX, now.centerY, now.widthFraction, now.rotationDegrees), rawTurn, 0f, 0f, zoom, twist,
            SignStamps.MIN_WIDTH, SignStamps.MAX_WIDTH
        )
        edit(index) { fit(it.copy(widthFraction = step.pose.width, rotationDegrees = step.pose.rotation), pageAspect) }
        return step.ticked
    }

    /** Turns stamp [index] to [degrees]; near straight or a quarter turn it snaps there. */
    fun rotate(index: Int, degrees: Float) = edit(index) { it.copy(rotationDegrees = SignStamps.snapRotation(StampGesture.normalise(degrees))) }

    /** E6: a copy of stamp [index] beside it on the same page, selected (one Undo step). */
    fun duplicate(index: Int, pageAspect: Float) {
        _state.update { s ->
            val p = s.placements.getOrNull(index) ?: return@update s
            val shifted = fit(p.copy(centerX = p.centerX + 0.04f, centerY = p.centerY + 0.04f), pageAspect).let {
                // At the bottom right corner the shift was undone by keeping it on the page: go the other way.
                if (it == p) fit(p.copy(centerX = p.centerX - 0.04f, centerY = p.centerY - 0.04f), pageAspect) else it
            }
            val next = s.placements + shifted
            s.copy(placements = next, selected = next.lastIndex, undo = s.undo + listOf(s.placements), redo = emptyList(), notice = 0)
        }
        persist()
    }

    /**
     * E6, "Put on": stamp [index] ends up on exactly the pages in [pages] (its own page always stays): a copy at the same
     * place and size goes on each chosen page that does not carry this picture yet, kept whole on that page's shape
     * ([aspectOf], height / width), and copies on pages no longer chosen come off. One Undo step. Returns the number
     * of pages that now carry it.
     */
    fun putOn(index: Int, pages: Set<Int>, aspectOf: (Int) -> Float?): Int {
        var count = 0
        _state.update { s ->
            val p = s.placements.getOrNull(index) ?: return@update s
            val wanted = pages + p.pageIndex
            val kept = s.placements.filter { it === p || it.imageFile != p.imageFile || it.pageIndex in wanted }
            val carrying = kept.filter { it.imageFile == p.imageFile }.mapTo(HashSet()) { it.pageIndex }
            val copies = wanted.sorted().filter { it !in carrying }.map { page ->
                val copy = p.copy(pageIndex = page)
                aspectOf(page)?.let { fit(copy, it) } ?: copy
            }
            val next = kept + copies
            count = next.filter { it.imageFile == p.imageFile }.mapTo(HashSet()) { it.pageIndex }.size
            if (next == s.placements) s
            else s.copy(placements = next, selected = next.indexOf(p), undo = s.undo + listOf(s.placements), redo = emptyList(), notice = 0)
        }
        persist()
        return count
    }

    /**
     * The shape of [page] (height / width) became known after stamps were put on it: each one there is kept whole on it,
     * in the Undo and Redo steps too. It finishes the change that put them there, so it is no Undo step of its own.
     */
    fun keepWhole(page: Int, pageAspect: Float) {
        val before = _state.value.placements
        fun whole(list: List<SignPlacement>) = list.map { if (it.pageIndex == page) fit(it, pageAspect) else it }
        _state.update { s -> s.copy(placements = whole(s.placements), undo = s.undo.map(::whole), redo = s.redo.map(::whole)) }
        if (_state.value.placements != before) persist()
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
                undo = s.undo + listOf(s.placements), redo = emptyList(), notice = 0
            )
        }
        persist()
    }

    fun undo() {
        _state.update { s ->
            val back = s.undo.lastOrNull() ?: return@update s
            s.copy(placements = back, undo = s.undo.dropLast(1), redo = s.redo + listOf(s.placements), selected = -1, armed = null, notice = 0)
        }
        persist()
    }

    fun redo() {
        _state.update { s ->
            val forward = s.redo.lastOrNull() ?: return@update s
            s.copy(placements = forward, redo = s.redo.dropLast(1), undo = s.undo + listOf(s.placements), selected = -1, armed = null, notice = 0)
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

    /** A stamp kept before it was on a page ([ArmedStamp.encode]) waits again, while its picture is still there. */
    fun arm(encoded: String) {
        val armed = ArmedStamp.decode(encoded)?.takeIf { it.file.exists() } ?: return
        _state.update { it.copy(armed = armed, selected = -1) }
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
        return SignStamps.fitStamp(p, stamp, pageAspect)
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
        if (armed == null) saved.remove<String>(KEY_ARMED)
        else saved[KEY_ARMED] = armed.encode()
    }

    companion object {
        private const val KEY_DRAFT = "pdfedit_sign_draft"
        private const val KEY_ARMED = "pdfedit_sign_armed"
        /** E22: the date stamp's remembered format and colour. */
        internal const val PREFS = "sign_stamp_prefs"
        internal const val KEY_DATE_FORMAT = "date_format"
        internal const val KEY_DATE_ARGB = "date_argb"
        private const val MAX_TEXT_LENGTH = 80
        private const val PICTURE_PIXELS = 1200
        const val INITIALS_WIDTH = 0.12f
        const val DATE_WIDTH = 0.25f
        private val INK = Color(0xFF111111)
    }
}
