package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.NewGrid
import com.example.scanpro.imaging.doc.TableChange
import com.example.scanpro.imaging.doc.TableOp
import com.example.scanpro.imaging.doc.rebuiltPages
import com.example.scanpro.imaging.doc.withNewImage
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocReading
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.changedBlocks
import com.example.scanpro.imaging.doc.changedImages
import com.example.scanpro.imaging.doc.image
import com.example.scanpro.imaging.doc.withImage
import com.example.scanpro.imaging.doc.textBlock
import com.example.scanpro.imaging.doc.withBlock
import com.example.scanpro.imaging.doc.withNewBlock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Document mode's Undo steps as they are kept (R3): every snapshot of the model, oldest first, and which one is
 * current, each as only its changed blocks and changed pictures (the rest is the PDF as extracted, [original]). Encoded
 * as JSON for the session's working-copy list and for the file that lets the changes survive the app being ended. A
 * replaced picture is kept as the path of its file, which lies in the session's own folder.
 */
internal data class DocSnapshot(val models: List<DocModel>, val index: Int, val original: DocModel) {
    val current: DocModel get() = models[index]
    val isEmpty: Boolean get() = current.changedBlocks(original).isEmpty() && current.changedImages(original).isEmpty() && current.rebuiltPages().isEmpty()

    fun encode(): String = JSONObject()
        .put("index", index).put("v", VERSION)
        .apply {
            // A block that many steps have alike is written once: with a word replaced all over a long PDF, every step after it
            // has hundreds of changed blocks (F1032).
            val numbers = java.util.IdentityHashMap<TextBlock, Int>()
            val blocks = JSONArray()
            put("steps", JSONArray().also { steps ->
                models.forEach { m -> steps.put(blocksOf(m) { page, b -> numbers.getOrPut(b) { blocks.put(encodeBlock(page, b)); blocks.length() - 1 } }) }
            })
            put("blocks", blocks)
            // How the PDF was read, for reading it so again (F1054).
            val reading = original.reading
            putF("body", reading.bodySize)
            put("pages", original.pages.size)
            put("running", JSONObject().also { o -> for ((page, spans) in reading.running) if (spans.isNotEmpty()) o.put(page.toString(), JSONArray(spans)) })
        }
        .toString()

    private fun blocksOf(model: DocModel, number: (Int, TextBlock) -> Int) = JSONArray().also { arr ->
        for (p in model.pages) for (b in p.editBlocks) if (b.dirty) arr.put(number(p.index, b))
        for ((page, image) in model.changedImages(original)) arr.put(
            JSONObject().put("page", page).put("image", image.id).put("rect", rect(image.rect)).put("deleted", image.deleted)
                .apply { image.replacement?.let { put("file", it) } }
                // Where the PDF has it: a picture is known by its number on the page alone, so this tells whether it is still the same one.
                .apply { original.image(page, image.id)?.let { put("was", rect(it.rect)) } }
        )
        // What the person did to a page's build (F1036, F1037).
        for (p in model.pages) {
            if (p.blanksAfter > 0) arr.put(JSONObject().put("page", p.index).put("blanks", p.blanksAfter))
            for (t in p.tables) t.change?.let { arr.put(JSONObject().put("page", p.index).put("table", t.id).put("region", rect(t.region)).put("op", it.op.name).put("at", it.at)) }
        }
    }

    companion object {
        /**
         * 2: where a list item's words start and how far apart lines are come from the page (before, they were estimated).
         * 3: a table without rules has a block for each cell, so the blocks after it on its page have other numbers than
         * they had: steps kept by 1 or 2 find their blocks by the words they were made of ([blockNow]), not by number.
         * 4: the blocks are in a list of their own, and a step names them by their place in it.
         * 5: a drawn grid with nothing in it is a table too, so the blocks after it have other numbers again.
         */
        private const val VERSION = 5
        private const val CELLS = 5
        private const val MEASURED = 2

        /** How the PDF of the steps [json] was read; null when they do not say (kept by an earlier version). */
        fun reading(json: String): DocReading? = runCatching {
            val o = JSONObject(json)
            val running = o.optJSONObject("running") ?: return null
            DocReading(o.getF("body"), (0 until o.getInt("pages")).associateWith { page ->
                running.optJSONArray(page.toString())?.let { a -> (0 until a.length()).map(a::getInt).toSet() }.orEmpty()
            })
        }.getOrNull()

        /** The snapshots of [json] over [original]; null when it cannot be read. */
        fun decode(json: String, original: DocModel): DocSnapshot? = runCatching {
            val o = JSONObject(json)
            val steps = o.getJSONArray("steps")
            val old = o.optInt("v", 1) < MEASURED
            val renumbered = o.optInt("v", 1) < CELLS
            // Blocks the person added whose number another block has now: each gets one nothing has.
            val added = HashMap<Pair<Int, Int>, Int>()
            val blocks = o.optJSONArray("blocks")
            val named = (0 until (blocks?.length() ?: 0)).maxOfOrNull { blocks!!.getJSONObject(it).getInt("id") } ?: 0
            var free = maxOf(named, original.pages.flatMap { p -> p.blocks.map { it.id } + p.editBlocks.map { it.id } }.maxOrNull() ?: 0) + 1
            /**
             * [was] with the number it has on [page] now; null when the page no longer has it. A number alone is not enough: where
             * the PDF was read in another way, the block of that number has other words, and the change went over those (F1054).
             */
            fun numbered(page: Int, was: TextBlock): TextBlock? = if (!renumbered && sameBlock(was, original.textBlock(page, was.id))) was else {
                val id = blockNow(original, page, was) ?: if (was.sourceSpans.isEmpty() && was.kind != BlockKind.CELL) added.getOrPut(page to was.id) { free++ } else null
                id?.let { was.copy(id = it) }
            }
            val read = arrayOfNulls<Pair<Int, TextBlock>>(blocks?.length() ?: 0)
            val models = (0 until steps.length()).map { i ->
                var m = original
                val shared = HashMap<Int, HashMap<Int, TextBlock?>>()
                val arr = steps.getJSONArray(i)
                for (k in 0 until arr.length()) {
                    val number = arr.opt(k) as? Int
                    if (number != null) {
                        val (page, block) = read[number] ?: (decodeBlock(blocks!!.getJSONObject(number)).let { (p, b) -> numbered(p, b)?.let { p to onPage(it, original.textBlock(p, it.id), false) } } ?: continue).also { read[number] = it }
                        if (original.textBlock(page, block.id) != null) shared.getOrPut(page) { HashMap() }[block.id] = block else m = m.withNewBlock(page, block)
                        continue
                    }
                    val entry = arr.getJSONObject(k)
                    if (entry.has("blanks")) {
                        m = m.copy(pages = m.pages.map { if (it.index == entry.getInt("page")) it.copy(blanksAfter = entry.getInt("blanks")) else it })
                        continue
                    }
                    if (entry.has("op")) {
                        val at = entry.getInt("page")
                        val t = m.pages.firstOrNull { it.index == at }?.tables?.firstOrNull { it.id == entry.getInt("table") }?.takeIf { sameBox(it.region, rect(entry.getJSONArray("region"))) } ?: continue
                        m = m.withBlock(at, t.copy(change = TableChange(TableOp.valueOf(entry.getString("op")), entry.getInt("at"))))
                        continue
                    }
                    if (entry.has("image")) {
                        // A picture as it was left: over the page's own, when the page still has it.
                        val at = entry.getInt("page")
                        if (entry.getInt("image") >= DocImage.NEW) {
                            // One the person put in: all there is to know of it is here.
                            m = m.withNewImage(at, DocImage(entry.getInt("image"), rect(entry.getJSONArray("rect")), replacement = entry.optString("file")))
                            continue
                        }
                        val own = original.image(at, entry.getInt("image")) ?: continue
                        // Kept with where the picture was. If the page's picture of that number is elsewhere now, the PDF
                        // has changed since and this is another picture: the step is left out rather than done to it.
                        val was = entry.optJSONArray("was")?.let { rect(it) } ?: continue
                        if (!sameBox(own.rect, was)) continue
                        m = m.withImage(at, own.copy(rect = rect(entry.getJSONArray("rect")), deleted = entry.optBoolean("deleted"), replacement = if (entry.has("file")) entry.getString("file") else null))
                        continue
                    }
                    val (page, was) = decodeBlock(entry)
                    val kept = numbered(page, was) ?: continue
                    val block = onPage(kept, original.textBlock(page, kept.id), old)
                    m = if (m.textBlock(page, block.id) != null) m.withBlock(page, block) else m.withNewBlock(page, block)
                }
                if (shared.isEmpty()) m else m.withBlocks(shared)
            }
            DocSnapshot(models, o.getInt("index").coerceIn(0, models.lastIndex), original)
        }.getOrNull()

        /**
         * [block] with what is not kept of each paragraph that is still the page's own ([extracted]): where its lines are.
         * Steps kept by an [old] version take the measured indents and line pitch too, so what they change is drawn right.
         */
        private fun onPage(block: TextBlock, extracted: TextBlock?, old: Boolean): TextBlock = if (extracted == null) block else block.copy(
            // How much room it has beside it, and which way it reads, are the page's and not the user's.
            spareLeft = extracted.spareLeft, spareRight = extracted.spareRight, turn = extracted.turn,
            paragraphs = block.paragraphs.map { p ->
                val was = extracted.paragraphs.firstOrNull { p.samePlace(it) } ?: return@map p
                val placed = p.copy(places = was.places)
                if (!old || p.list != was.list) placed
                else placed.copy(
                    indentLeft = was.indentLeft, firstIndent = was.firstIndent, lineSpacing = was.lineSpacing, spaceBefore = was.spaceBefore,
                    markerStyle = was.markerStyle, tabs = was.tabs
                )
            }
        )

        private fun sameBox(a: DocRect, b: DocRect) =
            kotlin.math.abs(a.left - b.left) <= 1f && kotlin.math.abs(a.top - b.top) <= 1f && kotlin.math.abs(a.right - b.right) <= 1f && kotlin.math.abs(a.bottom - b.bottom) <= 1f

        /** True when [own], the page's block of the same number, is the one [kept] was made from, or there is none and it was added. */
        private fun sameBlock(kept: TextBlock, own: TextBlock?): Boolean =
            if (own == null) kept.sourceSpans.isEmpty() && kept.kind != BlockKind.CELL
            else own.sourceSpans == kept.sourceSpans && (kept.sourceSpans.isNotEmpty() || kept.kind == BlockKind.CELL && own.kind == BlockKind.CELL && own.band == kept.band)

        /**
         * The number the block [kept] (from a step kept before the numbers changed) has on [page] of [original] now:
         * that of the block made of the same words of the PDF (the nearest, should several be), or for an empty table
         * cell the one with the same room. Null when the page has none: for a block the person added, and when the
         * PDF's block is gone.
         */
        private fun blockNow(original: DocModel, page: Int, kept: TextBlock): Int? {
            val blocks = original.pages.firstOrNull { it.index == page }?.editBlocks ?: return null
            val same = when {
                kept.sourceSpans.isNotEmpty() -> blocks.filter { it.sourceSpans == kept.sourceSpans }
                kept.kind == BlockKind.CELL -> blocks.filter { it.kind == BlockKind.CELL && it.sourceSpans.isEmpty() && it.band == kept.band }
                else -> emptyList()
            }
            return same.minByOrNull { kotlin.math.abs(it.region.left - kept.region.left) + kotlin.math.abs(it.region.top - kept.region.top) }?.id
        }

        private fun JSONObject.putF(key: String, v: Float) = apply { if (v.isFinite()) put(key, v.toDouble()) }
        private fun JSONObject.getF(key: String, default: Float = Float.NaN) = if (has(key)) getDouble(key).toFloat() else default
        private fun rect(r: DocRect) = JSONArray().put(r.left.toDouble()).put(r.top.toDouble()).put(r.right.toDouble()).put(r.bottom.toDouble())
        private fun rect(a: JSONArray) = DocRect(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())

        private fun encodeBlock(page: Int, b: TextBlock) = JSONObject()
            .put("page", page).put("id", b.id).put("region", rect(b.region)).put("column", b.column).put("order", b.order)
            .put("kind", b.kind.name).put("atTop", b.atTop).put("dirty", b.dirty).putF("shiftY", b.shiftY)
            .put("spans", JSONArray(b.sourceSpans)).apply { b.band?.let { put("band", rect(it)) }; if (b.roomRight.isFinite()) put("room", b.roomRight.toDouble()) }
            .putF("baseline", b.baseline).putF("lastBaseline", b.lastBaseline)
            .put("paragraphs", JSONArray().also { arr -> b.paragraphs.forEach { arr.put(encodeParagraph(it)) } })

        private fun encodeParagraph(p: DocParagraph) = JSONObject()
            .put("runs", JSONArray().also { arr -> p.runs.forEach { arr.put(encodeRun(it)) } })
            .put("region", rect(p.region)).put("align", p.align.name)
            .putF("il", p.indentLeft).putF("ir", p.indentRight).putF("fi", p.firstIndent)
            .putF("sb", p.spaceBefore).putF("sa", p.spaceAfter).putF("ls", p.lineSpacing)
            .put("list", p.list.name).put("marker", p.listMarker).put("level", p.listLevel).put("heading", p.headingLevel)
            .apply {
                p.markerStyle?.let { put("ms", encodeRun(DocRun("", it))) }
                p.grid?.let { put("rows", it.rows).put("cols", it.cols) }
                if (p.tabs.isNotEmpty()) put("tabs", JSONArray().also { a -> p.tabs.forEach { a.put(it.toDouble()) } })
            }
            .put("lines", p.lineCount).putF("baseline", p.baseline).putF("gap", p.gapBefore).putF("last", p.lastBaseline).putF("fs", p.firstSize)

        private fun encodeRun(r: DocRun) = JSONObject()
            .put("t", r.text).put("font", r.style.fontRef).put("family", r.style.family.name).putF("size", r.style.size)
            .put("b", r.style.bold).put("i", r.style.italic).put("c", r.style.colour).put("u", r.style.underline)
            .put("s", r.style.strike).apply { r.style.highlight?.let { put("h", it) } }
            .put("script", r.style.script.name).putF("rise", r.style.rise).apply { r.link?.let { put("link", it) } }

        private fun decodeBlock(o: JSONObject): Pair<Int, TextBlock> {
            val paragraphs = o.getJSONArray("paragraphs").let { a -> (0 until a.length()).map { decodeParagraph(a.getJSONObject(it)) } }
            val spans = o.getJSONArray("spans").let { a -> (0 until a.length()).map { a.getInt(it) } }
            return o.getInt("page") to TextBlock(
                id = o.getInt("id"), region = rect(o.getJSONArray("region")), column = o.getInt("column"), order = o.getInt("order"),
                paragraphs = paragraphs, kind = BlockKind.valueOf(o.getString("kind")), atTop = o.getBoolean("atTop"),
                dirty = o.getBoolean("dirty"), shiftY = o.getF("shiftY", 0f), sourceSpans = spans,
                band = if (o.has("band")) rect(o.getJSONArray("band")) else null, roomRight = o.optDouble("room", Double.NaN).toFloat(),
                baseline = o.getF("baseline"), lastBaseline = o.getF("lastBaseline")
            )
        }

        private fun decodeParagraph(o: JSONObject) = DocParagraph(
            firstSize = o.getF("fs"), grid = if (o.has("rows")) NewGrid(o.getInt("rows"), o.getInt("cols")) else null,
            runs = o.getJSONArray("runs").let { a -> (0 until a.length()).map { decodeRun(a.getJSONObject(it)) } },
            region = rect(o.getJSONArray("region")), align = DocAlign.valueOf(o.getString("align")),
            indentLeft = o.getF("il", 0f), indentRight = o.getF("ir", 0f), firstIndent = o.getF("fi", 0f),
            spaceBefore = o.getF("sb", 0f), spaceAfter = o.getF("sa", 0f), lineSpacing = o.getF("ls", 1.2f),
            list = PdfTextEditor.ListStyle.valueOf(o.getString("list")), listMarker = o.getString("marker"),
            listLevel = o.getInt("level"), headingLevel = o.getInt("heading"), lineCount = o.getInt("lines"),
            baseline = o.getF("baseline"), gapBefore = o.getF("gap"), lastBaseline = o.getF("last"),
            markerStyle = if (o.has("ms")) decodeRun(o.getJSONObject("ms")).style else null,
            tabs = if (o.has("tabs")) o.getJSONArray("tabs").let { a -> (0 until a.length()).map { a.getDouble(it).toFloat() } } else emptyList()
        )

        private fun decodeRun(o: JSONObject) = DocRun(
            o.getString("t"),
            RunStyle(
                o.getString("font"), PdfTextEditor.Family.valueOf(o.getString("family")), o.getF("size", 11f),
                o.getBoolean("b"), o.getBoolean("i"), o.getInt("c"), o.getBoolean("u"), o.getBoolean("s"),
                if (o.has("h")) o.getInt("h") else null, PdfTextEditor.Script.valueOf(o.getString("script")), o.getF("rise", 0f)
            ),
            if (o.has("link")) o.getString("link") else null
        )
    }
}
