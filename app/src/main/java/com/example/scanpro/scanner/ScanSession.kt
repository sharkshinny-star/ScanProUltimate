package com.example.scanpro.scanner

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.content.Context
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint

/** Sub-folder holding one folder per scanner session; cleaned after import or when abandoned. */
internal const val SESSION_ROOT = "pro_scanner_session"

/** Marker in a session folder whose photos are queued for import: cleanup must leave the folder alone. */
internal const val SESSION_PENDING_IMPORT = ".pending_import"
/** The import request as WorkManager data, so a kept scan can be saved again with the user's edits. */
internal const val SESSION_IMPORT_REQUEST = ".import_request"
/** Written when every automatic import attempt failed; holds the last error message. */
internal const val SESSION_IMPORT_FAILED = ".import_failed"

/**
 * Where scanner sessions live: in the app's files, not its cache. Android may clear the cache whenever storage
 * runs low, and a finished scan waiting for its import exists nowhere else.
 */
internal fun scannerSessionRoot(context: Context) = File(context.filesDir, SESSION_ROOT)

/**
 * Book mode, two pages: the folder inside a session folder where each spread photo is kept once it was split into two
 * pages, so a bad cut could be made again from the same photo (S6 follow-up). A sub-folder rather than a photo beside
 * the pages: a kept scan without an import record saves every `.jpg` directly in its session folder
 * (`KeptScans.photosOf`), and a spread there would come back as an extra page. It goes with the session folder: deleted
 * with it after the import, on discard, by `KeptScans.discard` and by `CacheCleaner`'s sweep of old sessions.
 */
internal const val SESSION_BOOK_SPREADS = "book_spreads"

/**
 * Where one page made by a two-page Book split came from: [spread] (a file name in [SESSION_BOOK_SPREADS]), the left
 * or right half of it once straightened ([left], in the photo's own left and right, whatever order the pages were
 * saved in), the cut as a share of the straightened width ([fraction]) and the outline the spread was cut out along
 * ([quad], corners only: a spread is cut out straight).
 */
internal data class BookHalfSource(
    val half: String,
    val spread: String,
    val left: Boolean,
    val fraction: Float,
    val quad: CropQuad,
)

/**
 * The record of [BookHalfSource]s for a session: a small text file in [SESSION_BOOK_SPREADS], one tab-separated line
 * per half, appended as spreads are split. Nothing reads it yet (a future "re-split" control will); a session without
 * it (made before it existed) imports exactly as before, and a broken line is skipped. Lines are keyed by the half's
 * file name: a half that was retaken or deleted is no longer a page, so its line is simply never asked for.
 */
internal object BookSpreadStore {
    const val RECORD = "halves.tsv"

    /**
     * Moves the spread photo [spread] into the session's [SESSION_BOOK_SPREADS] folder and records where [leftHalf]
     * and [rightHalf] came from. False when the photo could not be moved (the caller then deletes it, as before);
     * a record that cannot be written leaves the moved photo to be cleaned with the session.
     */
    fun keep(sessionDir: File, spread: File, leftHalf: File, rightHalf: File, fraction: Float, quad: CropQuad): Boolean {
        // The scanner may have closed and deleted the session meanwhile: never bring its folder back for one photo.
        if (!sessionDir.isDirectory) return false
        val folder = File(sessionDir, SESSION_BOOK_SPREADS)
        if (!folder.isDirectory && !folder.mkdirs()) return false
        val kept = File(folder, spread.name)
        if (!spread.renameTo(kept)) return false
        runCatching {
            File(folder, RECORD).appendText(
                encode(BookHalfSource(leftHalf.name, kept.name, true, fraction, quad)) + "\n" +
                    encode(BookHalfSource(rightHalf.name, kept.name, false, fraction, quad)) + "\n"
            )
        }
        return true
    }

    /** Where the page photo named [halfName] came from, or null when it was not made by a split (or the record is gone). */
    fun sourceOf(sessionDir: File, halfName: String): BookHalfSource? {
        val record = File(File(sessionDir, SESSION_BOOK_SPREADS), RECORD).takeIf { it.isFile } ?: return null
        return runCatching { record.readLines() }.getOrDefault(emptyList())
            .mapNotNull(::decode)
            .lastOrNull { it.half == halfName }
    }

    /** The kept spread photo for [source], only ever inside the session's spreads folder; null when it is gone. */
    fun spreadOf(sessionDir: File, source: BookHalfSource): File? {
        val folder = File(sessionDir, SESSION_BOOK_SPREADS)
        val file = File(folder, source.spread)
        return file.takeIf { it.isFile && it.parentFile?.canonicalPath == folder.canonicalPath }
    }

    internal fun encode(source: BookHalfSource): String {
        val q = source.quad
        val corners = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).joinToString(",") { "${it.x},${it.y}" }
        return listOf(source.half, source.spread, if (source.left) "L" else "R", source.fraction.toString(), corners).joinToString("\t")
    }

    internal fun decode(line: String): BookHalfSource? {
        val parts = line.split('\t')
        if (parts.size < 5) return null
        val (half, spread, side, fraction) = parts
        if (!plainName(half) || !plainName(spread)) return null
        val left = when (side) { "L" -> true; "R" -> false; else -> return null }
        val at = fraction.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it < 1f } ?: return null
        val c = parts[4].split(',').map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
        if (c.size != 8) return null
        val quad = CropQuad(NormalizedPoint(c[0], c[1]), NormalizedPoint(c[2], c[3]), NormalizedPoint(c[4], c[5]), NormalizedPoint(c[6], c[7]))
        return BookHalfSource(half, spread, left, at, quad)
    }

    /** A bare file name: a record must never lead outside the session folder. */
    private fun plainName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name
}

/**
 * Scanner sessions something holds right now (this process only): the camera and its review for the session they write
 * to, a hand-over to the saving work until its marker is written, and an Undo waiting to delete or restore a discarded
 * scan. A session folder with photos that nobody holds and that has no [SESSION_PENDING_IMPORT] marker was left by a
 * killed process or a crash: it is a scan that was never saved, listed under "Unsaved scans" as not finished
 * (problem 8). A screen Android restores claims its session again when it is composed, so the same scan is never listed
 * while a screen shows it. Claims are per holder name, so a screen that is turned and composed again claims once.
 */
internal object ScanSessionClaims {
    const val SCREEN = "screen"
    const val HAND_OVER = "hand_over"
    const val UNDO = "undo"

    /** Save now under "Unsaved scans", while it puts the two sides of an ID card on their page before the hand-over. */
    const val SAVE_NOW = "save_now"

    /** Photos being copied into the session (gallery and Google scanner imports), until they are handed on. */
    const val STAGING = "staging"

    private val held = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    private val heldSessions = MutableStateFlow<Set<String>>(emptySet())

    /** The sessions held now; changes whenever one is claimed or released. */
    val sessions: StateFlow<Set<String>> get() = heldSessions

    fun claim(id: String, holder: String) = update { it + (id to (it[id].orEmpty() + holder)) }

    fun release(id: String, holder: String) = update { map ->
        val left = map[id].orEmpty() - holder
        if (left.isEmpty()) map - id else map + (id to left)
    }

    fun isHeld(id: String): Boolean = id in held.value

    private fun update(change: (Map<String, Set<String>>) -> Map<String, Set<String>>) {
        synchronized(this) {
            held.value = change(held.value)
            heldSessions.value = held.value.keys
        }
    }

    /** Tests: forget every claim. */
    internal fun clearForTests() = update { emptyMap() }
}

/**
 * The order file of a session: the names of its page photos, one per line, in page order. A file's modified time is a
 * poor order: Rotate rewrites the photo in place and a retake replaces it, so a scan picked up again came back with its
 * pages shuffled. Written by the camera whenever its page list changes; [sessionPhotos] reads it.
 */
internal const val SESSION_PAGE_ORDER = "pages.txt"

/**
 * Folder inside a session folder for the two side photos of a both-sides ID card once they are composed into one page,
 * so a scan picked up again lists only the composed page. A sub-folder, as for [SESSION_BOOK_SPREADS]: the originals are
 * kept (not deleted) and go with the session folder.
 */
internal const val SESSION_ID_SIDES = "id_sides"

/**
 * Writes the order file for [session] with the page photos [names] (bare file names), atomically: a temporary file
 * renamed over the old one, so a crash never leaves half a list. An empty list removes the file. Does nothing when the
 * session folder is gone (a discarded or saved scan must not be brought back by a late write). False on failure.
 */
internal fun writeSessionPageOrder(session: File, names: List<String>): Boolean = writeNames(session, SESSION_PAGE_ORDER, names)

/**
 * The photos taken out of a scan, one name per line (F886). Their files go a little later (a removed page waits six
 * seconds for its Undo), and a photo the order file does not name counts as just taken: closed by Android in between, the
 * scan came back with the page that had been removed.
 */
internal const val SESSION_REMOVED_PHOTOS = "removed.txt"

/** Writes [names] as the removed photos of [session], as [writeSessionPageOrder] writes the pages. */
internal fun writeSessionRemovedPhotos(session: File, names: Collection<String>): Boolean = writeNames(session, SESSION_REMOVED_PHOTOS, names)

internal fun sessionRemovedPhotos(session: File): List<String> = readNames(session, SESSION_REMOVED_PHOTOS)

private fun writeNames(session: File, list: String, names: Collection<String>): Boolean {
    if (!session.isDirectory) return false
    val target = File(session, list)
    val plain = names.filter(::isPlainFileName)
    if (plain.isEmpty()) return target.delete() || !target.exists()
    return runCatching {
        val temp = File(session, "$list.tmp")
        temp.writeText(plain.joinToString("\n", postfix = "\n"))
        // rename(2) replaces the old file in one step (java.nio.file.Files needs API 26; minSdk is 24).
        temp.renameTo(target)
    }.getOrDefault(false)
}

/** The plain file names in [list], one per line, each once; none when there is no such file. */
private fun readNames(session: File, list: String): List<String> =
    runCatching { File(session, list).takeIf { it.isFile }?.readLines() }.getOrNull().orEmpty()
        .map { it.trim() }.filter(::isPlainFileName).distinct()

/**
 * Moves the two side photos of a composed both-sides ID card into the session's [SESSION_ID_SIDES] folder. False when
 * any could not be moved (then they stay where they were, as before).
 */
internal fun stashIdSides(session: File, vararg sides: File): Boolean {
    val folder = File(session, SESSION_ID_SIDES)
    if (!folder.isDirectory && !folder.mkdirs()) return false
    // The crops belong to the sides that were here before.
    File(folder, SESSION_ID_SIDES_CROPS).delete()
    // A side an earlier, cut-short move put there already counts as moved.
    val moved = sides.map { side -> File(folder, side.name).let { kept -> side.renameTo(kept) || (!side.exists() && kept.isFile) } }.all { it }
    // Which side is which (front first), so one side can be shot again later (W2-A). Not a photo, so a session that is
    // picked up again never lists it as a page.
    if (moved) runCatching { File(folder, SESSION_ID_SIDES_ORDER).writeText(sides.joinToString("\n", postfix = "\n") { it.name }) }
    return moved
}

internal const val SESSION_ID_SIDES_ORDER = "order.txt"

/** Beside the order file: each side's crop on its own line (blank when unknown), for laying the card out again later. */
internal const val SESSION_ID_SIDES_CROPS = "crops.txt"

/** Keeps the [crops] of the stashed sides, front first, so "Card layout" cuts them as they were cut the first time. */
internal fun writeIdSideCrops(session: File, crops: List<CropQuad?>) {
    val folder = File(session, SESSION_ID_SIDES)
    if (idSideFiles(folder) == null) return
    runCatching { File(folder, SESSION_ID_SIDES_CROPS).writeText(crops.joinToString("\n", postfix = "\n") { it?.let(JsonCodec::encodeCrop).orEmpty() }) }
}

/** The stashed sides' crops, front first; null for one that is not known (found again on the photo then). */
internal fun idSideCrops(session: File): List<CropQuad?> {
    val lines = runCatching { File(File(session, SESSION_ID_SIDES), SESSION_ID_SIDES_CROPS).takeIf { it.isFile }?.readLines() }.getOrNull().orEmpty()
    return (0..1).map { i -> lines.getOrNull(i)?.trim()?.takeIf { it.startsWith("{") }?.let(JsonCodec::decodeCrop) }
}

/** The side photos of a composed ID card (one, or front then back), or null when one is not there. */
internal fun idSidePhotos(session: File): List<File>? = idSideFiles(File(session, SESSION_ID_SIDES))

/** Where the side photo [photo] is now: its own place, or the stash when a composing that was cut short had moved it there. */
internal fun idSidePhotoNow(session: File, photo: File): File =
    if (photo.exists()) photo else File(File(session, SESSION_ID_SIDES), photo.name).takeIf { it.isFile } ?: photo

/** Whether [session] holds both side photos of a composed ID card, with their order, so either can be shot again. */
internal fun idSidesOnFile(session: File): Boolean = idSideFiles(File(session, SESSION_ID_SIDES)) != null

private fun idSideFiles(folder: File): List<File>? {
    val names = runCatching { File(folder, SESSION_ID_SIDES_ORDER).takeIf { it.isFile }?.readLines() }.getOrNull().orEmpty()
        .map { it.trim() }.filter { it.isNotEmpty() }
    if (names.size !in 1..2 || names.any { !isPlainFileName(it) } || names.distinct().size != names.size) return null
    val files = names.map { File(folder, it) }
    return files.takeIf { list -> list.all { it.isFile } }
}

/**
 * Brings the two side photos of a composed ID card back out of [SESSION_ID_SIDES] into [session], front first, so the
 * camera can replace one of them. Null (nothing moved) when they are not both there or a move fails.
 */
internal fun restoreIdSides(session: File): List<File>? {
    val folder = File(session, SESSION_ID_SIDES)
    val sides = idSideFiles(folder) ?: return null
    val back = sides.map { File(session, it.name) }
    if (back.any { it.exists() }) return null
    val done = mutableListOf<Int>()
    sides.forEachIndexed { i, file ->
        if (file.renameTo(back[i])) done += i
        else {
            // Put back what was moved: all or nothing.
            done.forEach { back[it].renameTo(sides[it]) }
            return null
        }
    }
    File(folder, SESSION_ID_SIDES_ORDER).delete()
    File(folder, SESSION_ID_SIDES_CROPS).delete()
    folder.delete() // only if empty
    return back
}

/**
 * [restoreIdSides], and in the same step the composed ID page [composite] is deleted (I1): a kill between the two left a
 * resumed scan with the two sides (listed in the order file) and the composite (an unlisted photo): three pages. Never
 * deletes one of the sides themselves; nothing is deleted when the sides did not come back.
 */
internal fun restoreIdSidesDroppingComposite(session: File, composite: File): List<File>? =
    restoreIdSides(session)?.also { moved ->
        if (moved.none { it.absolutePath == composite.absolutePath }) composite.delete()
    }

/**
 * The photos of a session folder in page order: the `.jpg` files directly in it (not in sub-folders), those named in
 * the order file first in that order, then any others in the order they were taken, without those taken out of the scan
 * ([SESSION_REMOVED_PHOTOS]). Names in the order file that are not plain file names, or whose photo is gone, are ignored.
 */
internal fun sessionPhotos(session: File): List<File> {
    val photos = session.listFiles().orEmpty()
        .filter { it.isFile && it.extension.equals("jpg", ignoreCase = true) }
    if (photos.isEmpty()) return photos
    val byName = photos.associateBy { it.name }
    val listed = readNames(session, SESSION_PAGE_ORDER).mapNotNull { byName[it] }
    val listedNames = listed.mapTo(HashSet()) { it.name }
    val removed = sessionRemovedPhotos(session).toSet()
    // Copied in the same millisecond: by name, not in whatever order the folder is read (F880).
    val others = photos.filter { it.name !in listedNames }.sortedWith(compareBy({ it.lastModified() }, { it.name }))
    // Never an empty scan while there are photos: closed half-way through a change, all of them is the safe answer.
    return (listed + others.filter { it.name !in removed }).ifEmpty { others }
}

private fun isPlainFileName(name: String): Boolean =
    name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name

/** Whether [id] names a scanner session folder directly inside [root]: a plain name, never a path that leads elsewhere. */
internal fun isSessionId(root: File, id: String): Boolean =
    id.isNotEmpty() && id != "." && id != ".." && '/' !in id && '\\' !in id && File(root, id).canonicalFile.parentFile == root.canonicalFile
