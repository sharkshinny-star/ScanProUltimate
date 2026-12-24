package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.designsystem.onPaperSecondAccent
import com.example.scanpro.core.designsystem.onPaperAccent
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.example.scanpro.R
import com.example.scanpro.core.ui.sensitiveClip
import com.example.scanpro.feature.viewer.PdfPermissionGate
import com.example.scanpro.feature.viewer.PdfRight
import com.example.scanpro.imaging.OcrEngine
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The words recognised on a page and the script that read them. */
internal class OcrPreviewResult(val script: OcrScript, val words: List<OcrWord>)

/** Reads one page picture in [script]; the real one asks ML Kit, tests give a fixture. Throws when the model is missing. */
internal typealias OcrPageReader = suspend (Bitmap, OcrScript) -> List<OcrWord>

/** Tap-to-copy on recognised words, as pure maths over the words' page fractions (T10). */
internal object OcrWordCopy {
    /** Words grouped into reading lines: a word joins the line whose vertical span holds its centre; lines run top to bottom, words left to right. */
    fun lines(words: List<OcrWord>): List<List<OcrWord>> {
        val lines = ArrayList<MutableList<OcrWord>>()
        for (word in words.sortedWith(compareBy({ it.top }, { it.left }))) {
            val centre = (word.top + word.bottom) / 2f
            val line = lines.firstOrNull { l -> centre >= l.minOf { it.top } && centre <= l.maxOf { it.bottom } }
            if (line != null) line += word else lines += mutableListOf(word)
        }
        return lines.map { l -> l.sortedBy { it.left } }
    }

    /** The word under the point ([x], [y] as fractions of the page), allowing [slop] around its box; the nearest centre wins. */
    fun wordAt(words: List<OcrWord>, x: Float, y: Float, slop: Float = 0.006f): OcrWord? =
        words.filter { x >= it.left - slop && x <= it.right + slop && y >= it.top - slop && y <= it.bottom + slop }
            .minByOrNull { w -> val dx = x - (w.left + w.right) / 2f; val dy = y - (w.top + w.bottom) / 2f; dx * dx + dy * dy }

    /** The whole reading line that holds [word], its words joined by spaces. */
    fun lineText(words: List<OcrWord>, word: OcrWord): String? =
        lines(words).firstOrNull { line -> line.any { it === word || it == word } }?.joinToString(" ") { it.text }

    /** The text a tap at ([x], [y]) copies: that word, or, with [wholeLine], its line; null when it is not on a word. */
    fun textAt(words: List<OcrWord>, x: Float, y: Float, wholeLine: Boolean): String? {
        val hit = wordAt(words, x, y) ?: return null
        return if (wholeLine) lineText(words, hit) else hit.text
    }
}

/** Auto-detecting the script of a page from what a recogniser read (T10). Pure, so it is tested without ML Kit. */
internal object OcrScriptGuess {
    private const val MIN_LETTERS = 3

    /** The script most of the letters in [words] belong to, or null when there are too few to say. */
    fun dominant(words: List<OcrWord>): OcrScript? {
        val counts = HashMap<OcrScript, Int>()
        for (word in words) for (ch in word.text) {
            if (!Character.isLetter(ch)) continue
            val script = when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.LATIN -> OcrScript.LATIN
                Character.UnicodeScript.DEVANAGARI -> OcrScript.DEVANAGARI
                Character.UnicodeScript.HAN -> OcrScript.CHINESE
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> OcrScript.JAPANESE
                Character.UnicodeScript.HANGUL -> OcrScript.KOREAN
                else -> null
            } ?: continue
            counts[script] = (counts[script] ?: 0) + 1
        }
        if (counts.values.sum() < MIN_LETTERS) return null
        // Kana only exist in Japanese: a page with some is Japanese even though most of its letters are Han.
        if ((counts[OcrScript.JAPANESE] ?: 0) > 0) return OcrScript.JAPANESE
        return counts.maxByOrNull { it.value }?.key
    }

    /** Latin text that reads like words (most have a vowel and a sensible length), as opposed to noise from another script. */
    fun plausibleLatin(words: List<OcrWord>): Boolean {
        val tokens = words.map { it.text.filter(Char::isLetter) }.filter { it.isNotEmpty() }
        if (tokens.size < 3) return false
        val vowels = tokens.count { t -> t.any { it.lowercaseChar() in "aeiouyàáâäãåèéêëìíîïòóôöõùúûüœ" } }
        val sensible = tokens.count { it.length in 2..14 }
        return vowels * 10 >= tokens.size * 6 && sensible * 10 >= tokens.size * 6
    }

    /**
     * Reads with [preferred] first, then the other scripts, and keeps the first whose own letters dominate what it read.
     * A script whose model is missing (it throws) is skipped; with no clear answer the [preferred] reading is kept.
     */
    suspend fun detect(preferred: OcrScript, read: suspend (OcrScript) -> List<OcrWord>): OcrPreviewResult {
        var fallback: OcrPreviewResult? = null
        for (script in listOf(preferred) + OcrScript.entries.filter { it != preferred }) {
            val words = try {
                read(script)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                continue
            }
            if (script == preferred) fallback = OcrPreviewResult(script, words)
            val own = dominant(words) == script && (script != OcrScript.LATIN || plausibleLatin(words))
            if (own) return OcrPreviewResult(script, words)
        }
        return fallback ?: OcrPreviewResult(preferred, emptyList())
    }
}

/** Runs the page-1 quick read of the Make searchable page: a temporary picture file for the engine, removed after. */
@HiltViewModel
internal class OcrPreviewViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: OcrEngine
) : ViewModel() {
    suspend fun read(bitmap: Bitmap, script: OcrScript): List<OcrWord> = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, "ocr-preview").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            engine.recognizeDetailed(file, script).words
        } finally {
            file.delete()
        }
    }
}

internal const val OCR_PREVIEW_TAG = "ocr_preview"

/**
 * Page 1 with the recognised words boxed. A tap on a box copies the word; a long press copies its whole line. [onCopied]
 * is told what was copied (the dialog says so). The picture is drawn fitted into a box of fixed height, and the
 * boxes and touches use the same fitted rectangle. [permissions] asks first when the PDF forbids copying.
 */
@Composable
internal fun OcrWordsPreview(bitmap: Bitmap, words: List<OcrWord>, onCopied: (String) -> Unit, modifier: Modifier = Modifier, permissions: PdfPermissionGate? = null) {
    val context = LocalContext.current
    var lit by remember(words) { mutableStateOf<List<OcrWord>>(emptyList()) }
    val boxColour = onPaperAccent()
    val litColour = onPaperSecondAccent()
    val description = stringResource(R.string.r7_ocr_preview_cd, words.size)
    Box(
        modifier
            .fillMaxWidth()
            .requiredHeight(300.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .semantics { contentDescription = description }
            .testTag(OCR_PREVIEW_TAG),
        contentAlignment = Alignment.Center
    ) {
        Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(words, bitmap, permissions) {
                    val fit = FitRect(size.width.toFloat(), size.height.toFloat(), bitmap.width.toFloat(), bitmap.height.toFloat())
                    fun copy(at: Offset, wholeLine: Boolean) {
                        val (fx, fy) = fit.toFractions(at.x, at.y)
                        val hit = OcrWordCopy.wordAt(words, fx, fy) ?: return
                        val text = if (wholeLine) OcrWordCopy.lineText(words, hit) else hit.text
                        if (text.isNullOrBlank()) return
                        val copyNow = {
                            lit = if (wholeLine) OcrWordCopy.lines(words).first { l -> l.any { it == hit } } else listOf(hit)
                            copyToClipboard(context, text)
                            onCopied(text)
                        }
                        if (permissions != null) permissions.run(PdfRight.COPY, copyNow) else copyNow()
                    }
                    detectTapGestures(onTap = { copy(it, wholeLine = false) }, onLongPress = { copy(it, wholeLine = true) })
                }
        ) {
            val fit = FitRect(size.width, size.height, bitmap.width.toFloat(), bitmap.height.toFloat())
            for (word in words) {
                val (l, t) = fit.toPixels(word.left, word.top)
                val (r, b) = fit.toPixels(word.right, word.bottom)
                val on = lit.any { it == word }
                drawRect(
                    color = if (on) litColour else boxColour,
                    topLeft = Offset(l, t), size = Size(r - l, b - t),
                    style = Stroke(width = if (on) 3.dp.toPx() else 1.5.dp.toPx())
                )
            }
        }
    }
}

/** Where a picture of [bw] x [bh] lands when fitted and centred in a [w] x [h] box, and the maps between pixels and page fractions. */
internal class FitRect(w: Float, h: Float, bw: Float, bh: Float) {
    private val scale = if (bw <= 0f || bh <= 0f) 1f else minOf(w / bw, h / bh)
    private val drawnW = bw * scale
    private val drawnH = bh * scale
    private val left = (w - drawnW) / 2f
    private val top = (h - drawnH) / 2f

    fun toFractions(x: Float, y: Float): Pair<Float, Float> =
        if (drawnW <= 0f || drawnH <= 0f) 0f to 0f else ((x - left) / drawnW) to ((y - top) / drawnH)

    fun toPixels(fx: Float, fy: Float): Pair<Float, Float> = (left + fx * drawnW) to (top + fy * drawnH)
}

private fun copyToClipboard(context: Context, text: String) {
    runCatching { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(sensitiveClip("", text)) }
}

/** The line under the preview: what to do, or what was just copied. */
@Composable
internal fun OcrPreviewCaption(copied: String?, words: Int?, reading: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            when {
                copied != null -> stringResource(R.string.r7_ocr_copied, copied.take(60))
                reading -> stringResource(R.string.r7_ocr_reading)
                words == null || words == 0 -> stringResource(R.string.r7_ocr_none_found)
                else -> stringResource(R.string.r7_ocr_tap_hint)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
