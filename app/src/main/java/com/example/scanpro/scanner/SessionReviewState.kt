package com.example.scanpro.scanner

import com.example.scanpro.data.JsonCodec
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/**
 * The review edits of a scanner session (R332, r1_bugs B4): beside the order file [SESSION_PAGE_ORDER], so a scan picked
 * up again (Continue, Undo after Discard) or saved with Save now keeps each page's outline, look and adjustments, the name
 * and folder typed in the review and the scan mode. A session without the file (made before it existed) resumes as before.
 */
internal const val SESSION_REVIEW_STATE = "review.json"

/** The file's format version. A reader keeps every field it knows and ignores the rest, whatever version wrote it. */
internal const val SESSION_REVIEW_STATE_VERSION = 1

/** [SessionReviewState.idKind] of a card scanned front and back: the name of the camera's "both sides" choice. */
internal const val SESSION_ID_KIND_BOTH_SIDES = "BOTH_SIDES"

/** One page's review edits; null where the page has none (it then gets the session's usual look or outline). */
internal data class SessionPageReview(
    val quad: CropQuad? = null,
    val filter: PageFilter? = null,
    val adjustments: PageAdjustments? = null,
)

/**
 * What the review held for a session. [pages] is keyed by the photo's file name in the session folder. [sessionFilter] is
 * the look picked last in the session (the camera's own default for new pages); [fallbackFilter] and [fallbackAdjustments]
 * are what a page with no choice of its own was given when this was written (Settings' default look and enhance switch),
 * for Save now, which runs without the camera. [idComposite] and [bookHalves] are file names of pages that are cut out
 * already (a composed ID card, the halves of a book spread). [idSheet] is how the card lies on that page, as text.
 * [saveAsImages] is the Save step's format, Images (JPG) or PDF; null in a file written before it was kept.
 */
internal data class SessionReviewState(
    val pages: Map<String, SessionPageReview> = emptyMap(),
    val mode: ScanMode? = null,
    val name: String? = null,
    val folder: String? = null,
    val sessionFilter: PageFilter? = null,
    val fallbackFilter: PageFilter? = null,
    val fallbackAdjustments: PageAdjustments? = null,
    val idKind: String? = null,
    val idComposite: String? = null,
    val idSheet: String? = null,
    /** File names of the pages of ID cards finished before the last one (F1007). */
    val idSealed: List<String> = emptyList(),
    val bookLayout: Int? = null,
    val bookHalves: List<String> = emptyList(),
    val saveAsImages: Boolean? = null,
    /** File names of the pages that came from Google's scanner: cut out and cleaned there, and their Add page and Retake go back to it. */
    val googlePages: List<String> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("version", SESSION_REVIEW_STATE_VERSION)
        mode?.let { put("mode", it.name) }
        name?.takeIf { it.isNotBlank() }?.let { put("name", it) }
        folder?.takeIf { it.isNotBlank() }?.let { put("folder", it) }
        sessionFilter?.let { put("sessionFilter", it.name) }
        fallbackFilter?.let { put("fallbackFilter", it.name) }
        fallbackAdjustments?.let { put("fallbackAdjustments", JSONObject(JsonCodec.encodeAdjustments(it))) }
        idKind?.let { put("idKind", it) }
        idComposite?.let { put("idComposite", it) }
        idSheet?.let { put("idSheet", it) }
        if (idSealed.isNotEmpty()) put("idSealed", JSONArray(idSealed))
        bookLayout?.let { put("bookLayout", it) }
        if (bookHalves.isNotEmpty()) put("bookHalves", JSONArray(bookHalves))
        saveAsImages?.let { put("saveAsImages", it) }
        if (googlePages.isNotEmpty()) put("googlePages", JSONArray(googlePages))
        put("pages", JSONObject().apply {
            pages.forEach { (photo, page) ->
                put(photo, JSONObject().apply {
                    page.quad?.let { put("crop", JSONObject(JsonCodec.encodeCrop(it))) }
                    page.filter?.let { put("filter", it.name) }
                    page.adjustments?.let { put("adjustments", JSONObject(JsonCodec.encodeAdjustments(it))) }
                })
            }
        })
    }.toString()

    companion object {
        /** Reads [raw]; null when it is not a JSON object. A field that is missing or cannot be read is left out. */
        fun fromJson(raw: String): SessionReviewState? {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val pages = LinkedHashMap<String, SessionPageReview>()
            json.optJSONObject("pages")?.let { list ->
                list.keys().forEach { photo ->
                    val entry = list.optJSONObject(photo) ?: return@forEach
                    if (!isPlainPhotoName(photo)) return@forEach
                    pages[photo] = SessionPageReview(
                        quad = entry.optJSONObject("crop")?.let(::cropOf),
                        filter = enumOf<PageFilter>(entry.optString("filter")),
                        adjustments = entry.optJSONObject("adjustments")?.let { JsonCodec.decodeAdjustments(it.toString()) },
                    )
                }
            }
            return SessionReviewState(
                pages = pages,
                mode = enumOf<ScanMode>(json.optString("mode")),
                name = json.optString("name").takeIf { json.has("name") && it.isNotBlank() },
                folder = json.optString("folder").takeIf { json.has("folder") && it.isNotBlank() },
                sessionFilter = enumOf<PageFilter>(json.optString("sessionFilter")),
                fallbackFilter = enumOf<PageFilter>(json.optString("fallbackFilter")),
                fallbackAdjustments = json.optJSONObject("fallbackAdjustments")?.let { JsonCodec.decodeAdjustments(it.toString()) },
                idKind = json.optString("idKind").takeIf { json.has("idKind") && it.isNotBlank() },
                idComposite = json.optString("idComposite").takeIf { json.has("idComposite") && isPlainPhotoName(it) },
                idSheet = json.optString("idSheet").takeIf { json.has("idSheet") && it.isNotBlank() },
                idSealed = photoNames(json, "idSealed"),
                bookLayout = if (json.has("bookLayout")) json.optInt("bookLayout", -1).takeIf { it in 0..2 } else null,
                bookHalves = photoNames(json, "bookHalves"),
                saveAsImages = json.opt("saveAsImages") as? Boolean,
                googlePages = photoNames(json, "googlePages"),
            )
        }

        private fun photoNames(json: JSONObject, key: String): List<String> = json.optJSONArray(key)?.let { array ->
            (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf(::isPlainPhotoName) }
        }.orEmpty()

        /** An outline with all four corners, or null: a broken one must not become the whole photo by accident. */
        private fun cropOf(json: JSONObject): CropQuad? =
            if (listOf("tl", "tr", "br", "bl").all { json.optJSONObject(it) != null }) JsonCodec.decodeCrop(json.toString()) else null

        private inline fun <reified T : Enum<T>> enumOf(name: String?): T? =
            name?.takeIf { it.isNotEmpty() }?.let { n -> enumValues<T>().firstOrNull { it.name == n } }

        private fun isPlainPhotoName(name: String): Boolean =
            name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name
    }
}

/**
 * Writes [state] for [session] atomically (a temporary file renamed over the old one, so a crash never leaves half a
 * file). A state with no pages removes the file. Does nothing when the session folder is gone: a discarded or saved scan
 * must not be brought back by a late write. False on failure.
 */
internal fun writeSessionReviewState(session: File, state: SessionReviewState): Boolean {
    if (!session.isDirectory) return false
    val target = File(session, SESSION_REVIEW_STATE)
    if (state.pages.isEmpty()) return target.delete() || !target.exists()
    return runCatching {
        val temp = File(session, "$SESSION_REVIEW_STATE.tmp")
        temp.writeText(state.toJson())
        // rename(2) replaces the old file in one step.
        temp.renameTo(target)
    }.getOrDefault(false)
}

/** The review state saved in [session], or null when there is none or it cannot be read (the scan then resumes as before). */
internal fun readSessionReviewState(session: File): SessionReviewState? =
    runCatching { File(session, SESSION_REVIEW_STATE).takeIf { it.isFile }?.readText() }.getOrNull()
        ?.let(SessionReviewState::fromJson)

/**
 * Writes review states one at a time off the main thread, in the order they were asked for, so an older state never
 * lands after a newer one.
 */
internal object SessionReviewWriter {
    private val executor: Executor by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "scan-review-state").apply { isDaemon = true } }
    }

    fun write(session: File, state: SessionReviewState) {
        executor.execute { writeSessionReviewState(session, state) }
    }
}

/** How long the review state waits for the edits to settle before it is written (a slider sends many changes). */
internal const val SESSION_REVIEW_WRITE_DELAY_MS = 400L

/** [sheet] as text for [SessionReviewState.idSheet] and the camera's saved state: layout, size, copies, then "side:left:top" for each side moved by hand. */
internal fun encodeIdSheet(sheet: IdShare.Sheet): String =
    (listOf(sheet.layout.name, sheet.size.name, sheet.copies.toString()) + sheet.moved.map { (side, at) -> "$side:${at.first}:${at.second}" }).joinToString("|")

/** The two-sided scan's sheet written by [encodeIdSheet], or null when it cannot be read. */
internal fun decodeIdSheet(raw: String): IdShare.Sheet? = runCatching {
    val parts = raw.split('|')
    IdShare.Sheet(
        layout = IdShare.Layout.valueOf(parts[0]), size = IdShare.Size.valueOf(parts[1]), copies = parts[2].toInt(),
        moved = parts.drop(3).associate { entry -> entry.split(':').let { it[0].toInt() to (it[1].toFloat() to it[2].toFloat()) } },
        edges = false,
    )
}.getOrNull()
