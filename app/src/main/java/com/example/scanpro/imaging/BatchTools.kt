package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.UserFacingPluralException
import com.example.scanpro.core.text.isOutOfSpace
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One step of a batch chain (F298). Steps carry only settings that may be kept on the phone: Protect has no password
 * of its own; it is typed each time a chain runs and handed to [BatchTools.run] separately, so a saved chain never
 * holds one.
 */
sealed class BatchStep {
    /** Short id used in saved chains. */
    abstract val type: String

    data class Compress(val preset: CompressionPreset = CompressionPreset.BALANCED) : BatchStep() { override val type = "compress" }
    data class Watermark(val text: String = "DRAFT") : BatchStep() { override val type = "watermark" }
    data object RemoveWatermark : BatchStep() { override val type = "remove_watermark" }
    data class PageNumbers(
        val format: PageNumberFormat = PageNumberFormat.PAGE_N_OF_M,
        val position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER
    ) : BatchStep() { override val type = "page_numbers" }
    data object Greyscale : BatchStep() { override val type = "greyscale" }
    data object Flatten : BatchStep() { override val type = "flatten" }
    data class Rotate(val degrees: Int = 90) : BatchStep() { override val type = "rotate" }
    /** Locks each finished PDF with the password typed for the run. Always the last step. */
    data object Protect : BatchStep() { override val type = "protect" }

    fun toJson(): JSONObject = JSONObject().put("type", type).also { json ->
        when (this) {
            is Compress -> json.put("preset", preset.name)
            is Watermark -> json.put("text", text)
            is PageNumbers -> json.put("format", format.name).put("position", position.name)
            is Rotate -> json.put("degrees", degrees)
            else -> Unit
        }
    }

    companion object {
        /** Every kind of step, with its default settings, in the order the "Add a step" menu lists them. */
        val KINDS: List<BatchStep> = listOf(
            Compress(), Watermark(), RemoveWatermark, PageNumbers(), Greyscale, Flatten, Rotate(), Protect
        )

        val ROTATIONS = listOf(90, 180, 270)

        /** A step read back from a saved chain; null for one this version does not know. */
        fun fromJson(json: JSONObject): BatchStep? = when (json.optString("type")) {
            "compress" -> Compress(enumOr(json.optString("preset"), CompressionPreset.BALANCED))
            "watermark" -> Watermark(json.optString("text").ifBlank { "DRAFT" }.take(MAX_WATERMARK_CHARS))
            "remove_watermark" -> RemoveWatermark
            "page_numbers" -> PageNumbers(
                enumOr(json.optString("format"), PageNumberFormat.PAGE_N_OF_M),
                enumOr(json.optString("position"), PageNumberPosition.BOTTOM_CENTER)
            )
            "greyscale" -> Greyscale
            "flatten" -> Flatten
            "rotate" -> Rotate(json.optInt("degrees", 90).takeIf { it in ROTATIONS } ?: 90)
            "protect" -> Protect
            else -> null
        }

        private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: fallback

        /** Protect moved to the end, and only once: locking a file and then working on it again would fail. */
        fun normalise(steps: List<BatchStep>): List<BatchStep> {
            val rest = steps.filter { it !is Protect }
            return if (steps.any { it is Protect }) rest + Protect else rest
        }

        const val MAX_WATERMARK_CHARS = 60
    }
}

/** A named chain of steps, saved for reuse. */
data class BatchChain(val name: String, val steps: List<BatchStep>) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("steps", JSONArray().also { array -> steps.forEach { array.put(it.toJson()) } })

    companion object {
        fun fromJson(json: JSONObject): BatchChain? {
            val name = json.optString("name").trim()
            val array = json.optJSONArray("steps") ?: return null
            val steps = (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(BatchStep::fromJson) }
            if (name.isEmpty() || steps.isEmpty()) return null
            return BatchChain(name, BatchStep.normalise(steps))
        }

        fun listToJson(chains: List<BatchChain>): String = JSONArray().also { array -> chains.forEach { array.put(it.toJson()) } }.toString()

        fun listFromJson(text: String?): List<BatchChain> = runCatching {
            val array = JSONArray(text ?: return emptyList())
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }
        }.getOrDefault(emptyList())
    }
}

/** The ready-made chains offered with the saved ones. Their names are string resources, so they follow the app's language. */
enum class ReadyMadeChain(val steps: List<BatchStep>) {
    SHRINK_AND_NUMBER(listOf(BatchStep.Compress(CompressionPreset.BALANCED), BatchStep.PageNumbers())),
    MARK_AS_DRAFT(listOf(BatchStep.Watermark("DRAFT"), BatchStep.PageNumbers(PageNumberFormat.N_SLASH_M, PageNumberPosition.BOTTOM_RIGHT)))
}

/**
 * Saved chains, up to [MAX_CHAINS], as JSON in the app's private SharedPreferences. Only step settings are written:
 * a Protect step is kept as "protect" alone, and its password is asked for each time the chain runs.
 */
class BatchChainStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<BatchChain> = BatchChain.listFromJson(prefs.getString(KEY, null))

    /** Saves [chain], replacing one of the same name. False when [MAX_CHAINS] are kept already and the name is new. */
    fun save(chain: BatchChain): Boolean {
        val current = load()
        val others = current.filterNot { it.name.equals(chain.name, ignoreCase = true) }
        if (others.size >= MAX_CHAINS) return false
        val updated = others + chain.copy(steps = BatchStep.normalise(chain.steps))
        prefs.edit { putString(KEY, BatchChain.listToJson(updated)) }
        return true
    }

    fun delete(name: String) {
        val updated = load().filterNot { it.name == name }
        prefs.edit { putString(KEY, BatchChain.listToJson(updated)) }
    }

    companion object {
        const val MAX_CHAINS = 10
        private const val PREFS = "batch_chains"
        private const val KEY = "chains"
    }
}

/** A file the batch left out: its name, the step it stopped at (null when it could not be opened at all) and why. */
data class BatchSkip(val fileName: String, val step: BatchStep?, val reason: String)

/**
 * What a batch run made: one finished PDF per file that went through, and the files it skipped. [limitsLost] names the
 * finished files whose limits on printing, copying or editing could not be kept, [signaturesLost] those made from a
 * digitally signed PDF, whose signature is not valid in the copy.
 */
data class BatchOutcome(
    val outputs: List<File>, val skipped: List<BatchSkip>, val total: Int, val stopped: Boolean = false,
    val limitsLost: List<String> = emptyList(), val signaturesLost: List<String> = emptyList()
)

/**
 * Batch processing (F298): runs one chain of steps on each of several PDFs in turn, each step's output feeding the
 * next. Work files live in a folder of their own in the cache, removed after every file whether it finished, failed
 * or was cancelled. A file that fails is skipped and reported while the others go on; a full phone stops the run and
 * keeps what was finished (the rest is listed as not done). A stop asked for through `shouldStop` (Cancel) also keeps the
 * finished files and starts nothing more; only a cancelled coroutine removes what was finished so far.
 *
 * Password-protected inputs are skipped with a note rather than asked about one by one: a long run then never stops
 * half-way to wait for an answer, and the note tells the user to unlock that file first.
 */
object BatchTools {
    const val MAX_FILES = 50
    private const val WORK_DIR = "batch_work"

    /** Where a run keeps its work files; exposed for tests that check nothing is left behind. */
    fun workRoot(context: Context): File = File(context.cacheDir, WORK_DIR)

    /**
     * Runs [steps] on each of [inputs]. [password] is used by the Protect step, if any. [nameOf] gives a file's name
     * without its extension (for the output name and the report). [onProgress] is told the 1-based file number, the
     * file count, and the index of the step about to run and the step itself. Outputs go to [outputDir] as "<name> processed.pdf".
     */
    suspend fun run(
        context: Context,
        inputs: List<Uri>,
        steps: List<BatchStep>,
        password: String?,
        outputDir: File,
        nameOf: (Uri) -> String,
        shouldStop: () -> Boolean = { false },
        onProgress: (file: Int, files: Int, stepIndex: Int, step: BatchStep) -> Unit = { _, _, _, _ -> }
    ): BatchOutcome = withContext(BackgroundWork.tools) {
        val chain = BatchStep.normalise(steps)
        require(chain.isNotEmpty()) { "A batch needs at least one step" }
        require(chain.none { it is BatchStep.Protect } || !password.isNullOrEmpty()) { "Protect needs a password" }
        outputDir.mkdirs()
        val outputs = ArrayList<File>()
        val skipped = ArrayList<BatchSkip>()
        val limitsLost = ArrayList<String>()
        val signaturesLost = ArrayList<String>()
        // A full phone stops the run, but what was finished is kept and the rest is listed as not done (C07).
        var phoneFull = false
        var stopped = false
        try {
            inputs.forEachIndexed { index, uri ->
                currentCoroutineContext().ensureActive()
                // Stop asked for (Cancel in the Tools screen): the files already finished stay, the rest is not started (C07).
                if (stopped || shouldStop()) { stopped = true; return@forEachIndexed }
                val name = nameOf(uri)
                if (phoneFull) {
                    skipped += BatchSkip(name, null, AppStrings.get(R.string.tools_batch_skip_full))
                    return@forEachIndexed
                }
                val work = File(workRoot(context), UUID.randomUUID().toString()).apply { mkdirs() }
                var current: BatchStep? = null
                try {
                    val source = File(work, "source.pdf")
                    // A file that is too big is one of the skipped ones listed at the end, not a pop-up over the others (F964).
                    FileLimits.copy(context, uri, source, PdfToolsEngine.MAX_TOOL_INPUT_BYTES, R.string.tools_err_unreadable_location, popUp = false)
                    if (PdfSecurity.protection(source) == PdfProtection.PASSWORD_REQUIRED) {
                        skipped += BatchSkip(name, null, AppStrings.get(R.string.tools_batch_skip_protected))
                        return@forEachIndexed
                    }
                    var input = source
                    chain.forEachIndexed { stepIndex, step ->
                        currentCoroutineContext().ensureActive()
                        // Between steps: the file in hand is dropped, finished ones are kept.
                        if (shouldStop()) { stopped = true; return@forEachIndexed }
                        current = step
                        onProgress(index + 1, inputs.size, stepIndex, step)
                        val out = File(work, "step_$stepIndex.pdf")
                        runStep(context, step, input, out, password)
                        if (input != source) input.delete()
                        input = out
                    }
                    if (stopped) return@forEachIndexed
                    // A PDF that opens freely but limits printing, copying or editing keeps those limits (Protect sets its own).
                    val limits = if (chain.any { it is BatchStep.Protect }) null else PdfSecurity.restrictionFlags(source)
                    val limitsKept = limits == null || PdfSecurity.restrictInPlace(input, limits)
                    // Steps that all passed the file on unchanged leave its signature valid.
                    val original = Uri.fromFile(source)
                    val signatureLost = isKnownSigned(context, original) && !isExactCopy(context, original, input)
                    val finished = PdfToolsEngine.uniqueFile(outputDir, "$name processed.pdf")
                    // A copy that fails half way leaves no part of a file among the finished ones.
                    if (!input.renameTo(finished)) finished.deleteIfFails { input.copyTo(finished, overwrite = true) }
                    outputs += finished
                    if (!limitsKept) limitsLost += name
                    if (signatureLost) signaturesLost += name
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (interrupted: InterruptedException) {
                    throw CancellationException("Batch cancelled").apply { initCause(interrupted) }
                } catch (error: Exception) {
                    if (isOutOfSpace(error)) {
                        phoneFull = true
                        skipped += BatchSkip(name, current, AppStrings.get(R.string.tools_batch_skip_full))
                        return@forEachIndexed
                    }
                    skipped += BatchSkip(name, current, reasonFor(error))
                } catch (_: OutOfMemoryError) {
                    skipped += BatchSkip(name, current, AppStrings.get(R.string.msg_tools_out_of_memory))
                } finally {
                    work.deleteRecursively()
                }
            }
        } catch (stopped: Throwable) {
            // Cancelled: nothing half-done is left, and the finished files are not kept either (the user chose to stop).
            outputs.forEach { it.delete() }
            throw stopped
        }
        BatchOutcome(outputs, skipped, inputs.size, stopped, limitsLost, signaturesLost)
    }

    /** Why a file was skipped, in the app's language: the tool's own message, or a plain word for an unreadable file. */
    private fun reasonFor(error: Exception): String = when (error) {
        is UserFacingException, is UserFacingPluralException -> error.message.orEmpty()
        else -> AppStrings.get(R.string.tools_batch_skip_unreadable)
    }

    private suspend fun runStep(context: Context, step: BatchStep, input: File, out: File, password: String?) {
        val uri = Uri.fromFile(input)
        when (step) {
            is BatchStep.Compress -> CompressPdfEngine.compressPdf(context, uri, step.preset, out)
            is BatchStep.Watermark -> PdfToolsEngine.watermarkPdf(context, uri, WatermarkConfig(step.text), out)
            BatchStep.RemoveWatermark -> passThroughWhen(R.string.tools_watermark_none_found, input, out) {
                PdfStampTools.removeWatermarkFile(context, uri, out)
            }
            is BatchStep.PageNumbers -> PdfToolsEngine.addPageNumbers(context, uri, PageNumbersConfig(position = step.position, format = step.format, pageOf = { page, total -> AppStrings.get(R.string.pn_page_of, page, total) }), out)
            BatchStep.Greyscale -> PdfCleanupTools.greyscale(context, uri, out)
            BatchStep.Flatten -> passThroughWhen(R.string.tools_flatten_nothing, input, out) {
                PdfCleanupTools.flatten(context, uri, out)
            }
            is BatchStep.Rotate -> rotateAll(input, out, step.degrees)
            BatchStep.Protect -> PdfToolsEngine.protectPdf(context, uri, password.orEmpty(), out)
        }
        if (!out.isFile || out.length() == 0L) throw IllegalStateException("Step wrote no file")
    }

    /**
     * A step with nothing to do on this file (no watermark to remove, nothing to flatten) passes it on unchanged
     * instead of skipping it: in a batch, "nothing to do" is not a failure.
     */
    private inline fun passThroughWhen(nothingRes: Int, input: File, out: File, work: () -> Unit) {
        try {
            work()
        } catch (error: UserFacingException) {
            if (error.messageRes != nothingRes) throw error
            input.copyTo(out, overwrite = true)
        }
    }

    private suspend fun rotateAll(input: File, out: File, degrees: Int) {
        PdfToolsEngine.loadPdf(input).use { doc ->
            for (page in doc.pages) {
                currentCoroutineContext().ensureActive()
                page.rotation = Math.floorMod(page.rotation + degrees, 360)
            }
            out.deleteIfFails { doc.save(out) }
        }
    }
}
