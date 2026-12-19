package com.example.scanpro.imaging.doc

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.zip.Inflater

/**
 * Test helper for document mode's privacy rule (R2): everything in a saved PDF a word could hide in, as text. The raw
 * bytes; every `stream … endstream` in them inflated (so an old content stream left in the file, reachable or not, is
 * read too); every string and every decoded stream reachable from the trailer; and the text PDFBox extracts (which
 * covers fonts that do not write letters as bytes).
 */
object PdfByteScan {
    fun texts(file: File): List<String> {
        val out = ArrayList<String>()
        val bytes = file.readBytes()
        val raw = String(bytes, Charsets.ISO_8859_1)
        out += raw
        var at = 0
        while (true) {
            val s = raw.indexOf("stream", at).takeIf { it >= 0 } ?: break
            var start = s + 6
            if (raw.startsWith("\r\n", start)) start += 2 else if (raw.startsWith("\n", start) || raw.startsWith("\r", start)) start += 1
            val end = raw.indexOf("endstream", start).takeIf { it >= 0 } ?: break
            inflate(bytes, start, end)?.let { out += String(it, Charsets.ISO_8859_1) }
            at = end + 9
        }
        PDDocument.load(file).use { doc ->
            val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
            val stack = ArrayDeque<COSBase>()
            stack += doc.document.trailer
            while (stack.isNotEmpty()) {
                val node = stack.removeLast().let { if (it is COSObject) it.`object` else it } ?: continue
                if (!seen.add(node)) continue
                when (node) {
                    is COSString -> out += node.string
                    is COSStream -> {
                        runCatching { node.createInputStream().use { out += String(it.readBytes(), Charsets.ISO_8859_1) } }
                        node.values.forEach { stack += it }
                    }
                    is COSDictionary -> node.values.forEach { stack += it }
                    is COSArray -> for (k in 0 until node.size()) node.get(k)?.let { stack += it }
                    else -> Unit
                }
            }
            out += PDFTextStripper().getText(doc)
        }
        return out
    }

    /** True when [word] (any letter case) is anywhere in [file]. */
    fun contains(file: File, word: String): Boolean = texts(file).any { it.contains(word, ignoreCase = true) }

    private fun inflate(bytes: ByteArray, from: Int, to: Int): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(bytes, from, to - from)
        val buffer = ByteArray(1 shl 16)
        val out = java.io.ByteArrayOutputStream()
        while (!inflater.finished()) {
            val n = inflater.inflate(buffer)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buffer, 0, n)
        }
        inflater.end()
        out.toByteArray().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
