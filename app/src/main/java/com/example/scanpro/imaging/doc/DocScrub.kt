package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import java.util.Collections
import java.util.IdentityHashMap

/**
 * After document mode's save (R2, plan §4.8): words that are no longer anywhere in the document's text ([gone]) taken out
 * of what could still hold them besides the letters: alternative texts (/ActualText, /Alt, /E) and titles (/T) of the
 * whole structure tree, the marked-content property lists in pages' resources, and those written inside the content of
 * the edited pages. The engine already removes the ones around the letters it cut ([PdfTextEditor.apply]); this catches
 * the rest (an element elsewhere in the tree quoting the paragraph, say). Returns how many entries were taken out.
 */
internal object DocScrub {
    private val KEYS = listOf("ActualText", "Alt", "E", "T").map { COSName.getPDFName(it) }

    fun scrub(doc: PDDocument, gone: Set<String>, editedPages: Collection<Int>): Int {
        if (gone.isEmpty()) return 0
        var removed = 0
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        fun clean(dict: COSDictionary) {
            for (key in KEYS) {
                val value = (dict.getDictionaryObject(key) as? COSString)?.string ?: continue
                if (PdfTextEditor.mentions(value, gone)) { dict.removeItem(key); removed++ }
            }
        }
        // The structure tree, every element (iteratively: trees can be deep).
        doc.documentCatalog.structureTreeRoot?.cosObject?.let { root ->
            val stack = ArrayDeque<COSBase>()
            stack += root
            while (stack.isNotEmpty() && seen.size < 200_000) {
                val node = stack.removeLast().let { if (it is COSObject) it.`object` else it } ?: continue
                if (!seen.add(node)) continue
                when (node) {
                    is COSDictionary -> {
                        if (node !== root) clean(node)
                        node.getDictionaryObject(COSName.K)?.let { stack += it }
                    }
                    is COSArray -> for (k in 0 until node.size()) node.getObject(k)?.let { stack += it }
                    else -> Unit
                }
            }
        }
        for ((index, page) in doc.pages.withIndex()) {
            // Property lists named in the page's resources.
            runCatching {
                val properties = page.resources?.cosObject?.getDictionaryObject(COSName.PROPERTIES) as? COSDictionary
                properties?.values?.forEach { v -> ((v as? COSObject)?.`object` ?: v).let { if (it is COSDictionary && seen.add(it)) clean(it) } }
            }
            if (index !in editedPages) continue
            // Property lists written inside the edited pages' content.
            runCatching {
                val parser = PDFStreamParser(page)
                parser.parse()
                val tokens = parser.tokens
                var changed = false
                for ((k, t) in tokens.withIndex()) {
                    if (t !is Operator || t.name != "BDC" || k == 0) continue
                    val dict = tokens[k - 1] as? COSDictionary ?: continue
                    val before = removed
                    clean(dict)
                    if (removed != before) changed = true
                }
                if (changed) {
                    val stream = PDStream(doc)
                    stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(tokens) }
                    page.setContents(stream)
                }
            }
        }
        return removed
    }

    /**
     * What else could still quote [gone] words (R3 privacy decision): bookmark titles, the document's title, subject,
     * author and keywords, its XMP metadata, and the notes (/Contents, /RC, /Subj) of annotations anywhere. Returns how
     * many held one; with [remove] they are cleared too (a bookmark keeps its place with the title "Bookmark").
     */
    fun mentions(doc: PDDocument, gone: Set<String>, remove: Boolean): Int {
        if (gone.isEmpty()) return 0
        var found = 0
        fun hit(value: String?) = value != null && PdfTextEditor.mentions(value, gone)
        runCatching {
            val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
            val stack = ArrayDeque<com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode>()
            doc.documentCatalog.documentOutline?.let { stack += it }
            while (stack.isNotEmpty() && seen.size < 50_000) {
                val node = stack.removeLast()
                for (child in node.children()) {
                    if (!seen.add(child.cosObject)) continue
                    if (hit(child.title)) { found++; if (remove) child.title = "Bookmark" }
                    stack += child
                }
            }
        }
        runCatching {
            val info = doc.documentInformation
            if (hit(info.title)) { found++; if (remove) info.title = null }
            if (hit(info.subject)) { found++; if (remove) info.subject = null }
            if (hit(info.author)) { found++; if (remove) info.author = null }
            if (hit(info.keywords)) { found++; if (remove) info.keywords = null }
        }
        runCatching {
            val metadata = doc.documentCatalog.metadata
            if (metadata != null && hit(metadata.createInputStream().use { it.readBytes().toString(Charsets.UTF_8) })) {
                found++
                if (remove) doc.documentCatalog.metadata = null
            }
        }
        for (page in doc.pages) runCatching {
            for (a in page.annotations) {
                val dict = a.cosObject
                for (key in listOf("Contents", "RC", "Subj")) {
                    val name = COSName.getPDFName(key)
                    val value = dict.getDictionaryObject(name)
                    val text = (value as? COSString)?.string ?: (value as? com.tom_roush.pdfbox.cos.COSStream)?.let { s -> s.createInputStream().use { it.readBytes().toString(Charsets.UTF_8) } }
                    if (hit(text)) { found++; if (remove) dict.removeItem(name) }
                }
            }
        }
        return found
    }
}
