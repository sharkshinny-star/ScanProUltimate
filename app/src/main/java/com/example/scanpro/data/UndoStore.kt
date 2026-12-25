package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import java.util.concurrent.Executors

/** Where [EditHistory] keeps its steps between sessions. Every method must be safe to call from any thread and never throw. */
internal interface UndoPersistence {
    /** The saved steps for [documentId] if they still fit the document's [current] pages, else null (and the file is gone). */
    fun load(documentId: String, current: List<ScanPage>): SavedHistory?
    fun save(documentId: String, undo: List<List<ScanPage>>, redo: List<List<ScanPage>>)
    fun delete(documentId: String)
}

internal class SavedHistory(val undo: List<List<ScanPage>>, val redo: List<List<ScanPage>>)

/**
 * Saves a document's undo and redo steps to `<document folder>/undo.json` so they survive the app being closed
 * (design: docs/design/UNDO_PERSISTENCE_DESIGN.md; owner's answers 2026-12-11).
 *
 * Privacy rules (the file holds readable text of earlier states, unencrypted like the rest of the library):
 *  - nothing is saved, and an old file is removed, for a document in a locked folder, in the Recycle bin, or with a
 *    redaction, erase or filled text box on it (or in any step), so text from before a redaction never reaches storage;
 *  - at most [MAX_STEPS] steps each way and about [MAX_CHARS] characters; the oldest steps go first.
 * Safety rules: a file that is bad, of an unknown version, or saved for different pages is deleted and ignored; a step
 * whose photo or signature image is gone is dropped with every older one. Only `undo.json` is ever deleted here, and a
 * failed write is ignored (the in-memory history carries on).
 */
internal class UndoStore(
    private val documentOf: (String) -> ScanDocument?,
    /** True when the document's folder is locked, null when that is not known yet (nothing is written then). */
    private val isLocked: (ScanDocument) -> Boolean?,
    /** Runs a write; the app passes a single background thread so edits never wait for the disk and writes keep their order. */
    private val runner: (() -> Unit) -> Unit = defaultRunner
) : UndoPersistence {

    /** Called each time a page is turned into JSON, so a test can count them. */
    internal var onPageEncoded: (() -> Unit)? = null

    override fun save(documentId: String, undo: List<List<ScanPage>>, redo: List<List<ScanPage>>) {
        runner { runCatching { write(documentId, undo, redo) } }
    }

    override fun delete(documentId: String) {
        runner { runCatching { documentOf(documentId)?.let { fileOf(it).delete() } } }
    }

    override fun load(documentId: String, current: List<ScanPage>): SavedHistory? = runCatching {
        val doc = documentOf(documentId) ?: return null
        val file = fileOf(doc)
        if (!file.isFile) return null
        val saved = try { decode(file.readText(), current) } catch (e: Exception) { null }
        if (saved == null) { file.delete(); return null }
        saved
    }.getOrNull()

    private fun fileOf(doc: ScanDocument) = File(File(doc.pdfPath).parentFile, FILE_NAME)

    private fun write(documentId: String, undoAll: List<List<ScanPage>>, redoAll: List<List<ScanPage>>) {
        val doc = documentOf(documentId) ?: return
        val file = fileOf(doc)
        val stepsHide = (undoAll + redoAll).any { step -> step.any(::hides) }
        if (doc.isTrashed || doc.pages.any(::hides) || stepsHide) { file.delete(); return }
        // Unknown (the locked-folder list is not read yet): write nothing and keep any saved history (R3-m2). It is
        // written by the next edit once the list is known.
        val locked = isLocked(doc) ?: return
        if (locked) { file.delete(); return }
        if (undoAll.isEmpty() && redoAll.isEmpty()) { file.delete(); return }
        val text = encode(doc, undoAll.takeLast(MAX_STEPS), redoAll.takeLast(MAX_STEPS))
        val folder = file.parentFile ?: return
        if (!folder.isDirectory) return
        val part = File(folder, "$FILE_NAME.tmp")
        part.writeText(text)
        if (!part.renameTo(file)) { part.delete() }
    }

    private fun hides(page: ScanPage) = page.annotations.any { it.hidesContent }

    /**
     * The file's text, with the oldest steps dropped until it fits [MAX_CHARS]; one step is always kept. Every distinct
     * page is turned into JSON once: dropping a step only adds up lengths again.
     */
    private fun encode(doc: ScanDocument, undoSteps: List<List<ScanPage>>, redoSteps: List<List<ScanPage>>): String {
        // By equality, not identity: pages read again from the database are equal but not the same object.
        val ids = HashMap<ScanPage, Int>()
        val json = ArrayList<String>()
        fun id(page: ScanPage) = ids.getOrPut(page) { json.add(pageToJson(page).toString()); json.lastIndex }
        val head = "{\"v\":$VERSION,\"current\":\"${fingerprint(doc.pages) { json[id(it)] }}\",\"pool\":["
        var undo = undoSteps.map { it.map(::id) }
        var redo = redoSteps.map { it.map(::id) }
        while (true) {
            val pool = LinkedHashMap<Int, Int>()
            fun indexes(steps: List<List<Int>>) = steps.joinToString(",", "[", "]") { step ->
                step.joinToString(",", "[", "]") { pool.getOrPut(it) { pool.size }.toString() }
            }
            val undoJson = indexes(undo)
            val redoJson = indexes(redo)
            val tail = "],\"undo\":$undoJson,\"redo\":$redoJson}"
            val length = head.length + tail.length + pool.keys.sumOf { json[it].length } + (pool.size - 1).coerceAtLeast(0)
            if (length <= MAX_CHARS || undo.size + redo.size <= 1) {
                return StringBuilder(length).append(head)
                    .also { out -> pool.keys.joinTo(out, ",") { json[it] } }
                    .append(tail).toString()
            }
            if (undo.size >= redo.size) undo = undo.drop(1) else redo = redo.drop(1)
        }
    }

    private fun decode(text: String, current: List<ScanPage>): SavedHistory? {
        val root = JSONObject(text)
        if (root.optInt("v") != VERSION) return null
        if (root.optString("current") != fingerprint(current)) return null
        val pool = root.getJSONArray("pool").let { a -> List(a.length()) { jsonToPage(a.getJSONObject(it)) } }
        fun steps(key: String): List<List<ScanPage>> = root.getJSONArray(key).let { a ->
            List(a.length()) { i -> a.getJSONArray(i).let { s -> List(s.length()) { pool[s.getInt(it)] } } }
        }
        val undo = keepUsable(steps("undo"))
        val redo = keepUsable(steps("redo"))
        if (undo.isEmpty() && redo.isEmpty()) return null
        return SavedHistory(undo, redo)
    }

    /** Drops the newest step that needs a missing photo or signature image, and every older one. */
    private fun keepUsable(steps: List<List<ScanPage>>): List<List<ScanPage>> {
        val lastBad = steps.indexOfLast { step -> step.any { page -> !usable(page) } }
        return if (lastBad < 0) steps else steps.drop(lastBad + 1)
    }

    private fun usable(page: ScanPage) =
        File(page.sourcePath).isFile && page.annotations.all { it.assetPath.isBlank() || File(it.assetPath).isFile }

    private fun pageToJson(page: ScanPage): JSONObject = page.toEntity().let { e ->
        onPageEncoded?.invoke()
        JSONObject()
            .put("id", e.id).put("documentId", e.documentId).put("position", e.position)
            .put("sourcePath", e.sourcePath).put("imagePath", e.imagePath)
            .put("ocrText", e.ocrText).put("ocrEdited", e.ocrEdited).put("ocrWords", e.ocrWordsJson)
            .put("imageRevision", e.imageRevision).put("filter", e.filter).put("rotation", e.rotationDegrees)
            .put("crop", e.cropJson).put("adjustments", e.adjustmentsJson).put("annotations", e.annotationsJson)
    }

    private fun jsonToPage(o: JSONObject): ScanPage = PageEntity(
        id = o.getString("id"), documentId = o.getString("documentId"), position = o.getInt("position"),
        sourcePath = o.getString("sourcePath"), imagePath = o.getString("imagePath"),
        ocrText = o.getString("ocrText"), ocrEdited = o.getBoolean("ocrEdited"), ocrWordsJson = o.getString("ocrWords"),
        imageRevision = o.getInt("imageRevision"), filter = o.getString("filter"), rotationDegrees = o.getInt("rotation"),
        cropJson = o.getString("crop"), adjustmentsJson = o.getString("adjustments"), annotationsJson = o.getString("annotations")
    ).toModel()

    /** The pages' edit settings, text and mark-up; title, tags and folder are left out so renaming keeps the history. */
    private fun fingerprint(pages: List<ScanPage>, json: (ScanPage) -> String = { pageToJson(it).toString() }): String {
        val digest = MessageDigest.getInstance("SHA-256")
        pages.sortedBy { it.position }.forEach { digest.update(json(it).toByteArray()) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val FILE_NAME = "undo.json"
        const val VERSION = 1
        /** Owner's answer 2026-12-11: ten saved steps each way, about 3 MB. In memory the history still keeps 20. */
        const val MAX_STEPS = 10
        const val MAX_CHARS = 3_000_000
        private val defaultRunner: (() -> Unit) -> Unit = run {
            val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "undo-store").apply { isDaemon = true } }
            ({ job -> executor.execute(job) })
        }
    }
}
