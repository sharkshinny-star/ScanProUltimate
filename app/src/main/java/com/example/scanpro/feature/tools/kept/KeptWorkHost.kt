package com.example.scanpro.feature.tools.kept

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.image.OrderedImage
import com.example.scanpro.feature.tools.image.decodeOrderedImages
import com.example.scanpro.feature.tools.image.encodeOrderedImages
import com.example.scanpro.feature.tools.pages.ThumbnailPageModel
import com.example.scanpro.model.PageFilter
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * The kept work each open editor writes to, by kind; saved with the screen, so an editor that comes back after the system
 * ended the app goes on in the same place. Edit PDF's own is the folder of its session.
 */
internal class KeptIds(private val ids: HashMap<String, String> = HashMap()) {
    /** The id for [kind] on [uri]: the same one as long as the editor stays open, a new one for another file. */
    fun idFor(kind: KeptKind, uri: String): String {
        idOf(kind, uri)?.let { return it }
        return UUID.randomUUID().toString().also { set(kind, uri, it) }
    }

    fun idOf(kind: KeptKind, uri: String): String? = ids[kind.name]?.split('\n', limit = 2)?.takeIf { it[1] == uri }?.first()
    fun set(kind: KeptKind, uri: String, id: String) { ids[kind.name] = "$id\n$uri" }
    /** The editor closed: the next one opened, on the same file too, is new work. */
    fun forget(kind: KeptKind) { ids.remove(kind.name) }

    companion object {
        val Saver = mapSaver<KeptIds>(save = { HashMap<String, Any?>(it.ids) }, restore = { m -> KeptIds(HashMap(m.mapValues { it.value as String })) })
    }
}

@Composable
internal fun rememberKeptIds(): KeptIds = rememberSaveable(saver = KeptIds.Saver) { KeptIds() }

/** Where the editor of [kind] on [uri] keeps its work; null for a protected PDF's unlocked copy. */
@Composable
internal fun rememberWorkKeeping(store: KeptWorkStore, ids: KeptIds, kind: KeptKind, tool: String, uri: String, name: String?): WorkKeeping? {
    val id = remember(kind, uri) { if (store.mayBeKept(uri)) ids.idFor(kind, uri) else null }
    return remember(store, id, tool, name) { id?.let { WorkKeeping(store, it, kind, tool, uri, name) } }
}

// ---- what each editor keeps ----------------------------------------------------------------------------------------

internal fun organisePayload(mode: String, pages: List<ThumbnailPageModel>): JSONObject = JSONObject().put("mode", mode)
    .put("pages", JSONArray().also { arr -> pages.forEach { arr.put(it.index).put(it.rotation).put(if (it.selected) 1 else 0) } })

internal fun organisedPages(payload: JSONObject): List<ThumbnailPageModel> = payload.getJSONArray("pages").let { arr ->
    (0 until arr.length() / 3).map { i -> ThumbnailPageModel(arr.getInt(i * 3), arr.getInt(i * 3 + 1), arr.getInt(i * 3 + 2) == 1) }
}

internal fun formPayload(answers: Map<String, String>): JSONObject =
    JSONObject().put("answers", JSONObject().also { o -> answers.forEach { (name, value) -> o.put(name, value) } })

internal fun formAnswers(payload: JSONObject): Map<String, String> =
    payload.getJSONObject("answers").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }

internal fun fillPayload(entries: List<FillEntry>): JSONObject = JSONObject()
    .put("entries", JSONArray().also { arr -> entries.forEach { arr.put(JSONArray().put(FillScanViewModel.encode(it)).put(it.text)) } })

internal fun filledEntries(payload: JSONObject): List<FillEntry> = payload.getJSONArray("entries").let { arr ->
    (0 until arr.length()).mapNotNull { i -> arr.getJSONArray(i).let { FillScanViewModel.decode(it.getString(0), it.getString(1)) } }
}

internal fun imagesPayload(order: List<OrderedImage>): JSONObject =
    JSONObject().put("images", JSONArray(encodeOrderedImages(order)))

/**
 * The kept pictures whose files are still there. A picture whose newest version is gone (the app ended between deleting it
 * and noting the one made in its place) comes back as the last version there is, else as it was picked (F787).
 */
internal fun arrangedImages(payload: JSONObject): List<OrderedImage> = payload.getJSONArray("images").let { arr ->
    decodeOrderedImages((0 until arr.length()).map { arr.get(it) }).mapNotNull { image ->
        when {
            image.file.isFile -> image
            image.unstyled.isFile && image.unstyled != image.original -> image.copy(file = image.unstyled, filter = PageFilter.ORIGINAL)
            image.original.isFile -> OrderedImage(id = image.id, file = image.original, name = image.name)
            else -> null
        }
    }
}

/** The PDF kept work is on now: the one it began with, or the one chosen in its place. */
internal fun KeptWork.on(uri: Uri?): Uri = uri ?: Uri.parse(this.uri)

/** Folders with this in their name hold pages of a protected PDF: always in the cache, never with kept work (F787). */
internal const val PROTECTED_PICTURES = "img2pdf_order_locked_"

/** A new folder for the arranged pictures, inside the kept work's own. */
internal fun WorkKeeping.pictureFolder(): File = File(store.folder(id), "img2pdf_order_${UUID.randomUUID()}")
