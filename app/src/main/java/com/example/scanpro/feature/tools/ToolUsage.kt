package com.example.scanpro.feature.tools

import android.content.Context
import androidx.core.content.edit
import kotlin.math.pow

/**
 * The "Most used" section of the Tools tab: which tools it shows, and the small on-phone record of successful runs that
 * ranks them (nothing leaves the phone). Pure logic here; [ToolUsageStore] keeps the record.
 */
internal object MostUsed {
    const val SLOTS = 6

    /** Runs needed before the subtitle says "Based on what you use" instead of "Popular tools". */
    const val RUNS_FOR_PERSONAL = 3

    /** A run counts half as much after this long, so what the person uses now outranks what they used last year. */
    const val HALF_LIFE_MS = 30L * 24 * 60 * 60 * 1000

    /** What a new user sees, in order; also the tie-break and the filler when fewer than six tools have been used. */
    val POPULAR_PDF = listOf("merge", "compress", "edit_pdf", "sign", "split", "img2pdf")
    val POPULAR_IMAGES = listOf("compress_img", "resize_img", "convert_img", "crop_img", "enhance_img", "passport_photo", "img2text")

    /** Old or merged tool ids and the id they now count as (a merged tool keeps its old runs under the new id). */
    val ALIASES: Map<String, String> = mapOf("image_tools" to "compress_img", "image_choice" to "compress_img", "add_image" to "stamp_watermark", "watermark" to "stamp_watermark")

    /** One tool's decayed score as it was at [at] (epoch ms). */
    data class Entry(val score: Double, val at: Long)

    fun decayed(entry: Entry, now: Long): Double =
        entry.score * 0.5.pow((now - entry.at).coerceAtLeast(0).toDouble() / HALF_LIFE_MS)

    fun record(usage: Map<String, Entry>, id: String, now: Long, aliases: Map<String, String> = ALIASES): Map<String, Entry> {
        val key = aliases[id] ?: id
        val old = usage[key]
        return usage + (key to Entry((if (old == null) 0.0 else decayed(old, now)) + 1.0, now))
    }

    /**
     * The tools to show: [pins] first, in the order pinned (they are never replaced; more than [slots] pins all stay),
     * then the used tools by decayed score, ties by [popular] order, then the popular tools not yet shown.
     * [eligible] keeps a tab to its own tools ([pinEligible] for pins).
     */
    fun pick(
        pins: List<String>,
        usage: Map<String, Entry>,
        popular: List<String>,
        now: Long,
        slots: Int = SLOTS,
        aliases: Map<String, String> = ALIASES,
        eligible: (String) -> Boolean = { true },
        pinEligible: (String) -> Boolean = eligible
    ): List<String> {
        val shown = pins.map { aliases[it] ?: it }.filter(pinEligible).distinct().toMutableList()
        val scores = HashMap<String, Double>()
        usage.forEach { (id, entry) -> scores.merge(aliases[id] ?: id, decayed(entry, now), Double::plus) }
        scores.entries
            .filter { it.key !in shown && it.value >= MIN_SCORE && eligible(it.key) }
            .sortedWith(
                compareByDescending<Map.Entry<String, Double>> { it.value }
                    .thenBy { popular.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }
                    .thenBy { it.key }
            )
            .forEach { if (shown.size < slots) shown += it.key }
        popular.forEach { if (shown.size < slots && it !in shown && eligible(it)) shown += it }
        return shown
    }

    private const val MIN_SCORE = 0.05
}

/** The record of successful runs (per tool: decayed score and time, plus a plain run count), in its own small file. */
internal class ToolUsageStore(context: Context) {
    private val prefs = (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    class Snapshot(val usage: Map<String, MostUsed.Entry>, val runs: Int)

    fun read(): Snapshot {
        val usage = prefs.getString(KEY_USAGE, "").orEmpty().split(';').mapNotNull { part ->
            val f = part.split(':')
            val score = f.getOrNull(1)?.toDoubleOrNull()
            val at = f.getOrNull(2)?.toLongOrNull()
            if (f.size == 3 && f[0].isNotEmpty() && score != null && at != null) f[0] to MostUsed.Entry(score, at) else null
        }.toMap()
        return Snapshot(usage, prefs.getInt(KEY_RUNS, 0)).also { latest = it }
    }

    /** One finished run of [toolId]. Unknown ids (a chooser tile, the viewer) are ignored. */
    fun record(toolId: String, now: Long = System.currentTimeMillis()) {
        val key = MostUsed.ALIASES[toolId] ?: toolId
        if (key !in COUNTED_IDS) return
        val snap = read()
        val next = MostUsed.record(snap.usage, key, now)
        prefs.edit {
            putString(KEY_USAGE, next.entries.joinToString(";") { "${it.key}:${it.value.score}:${it.value.at}" })
            putInt(KEY_RUNS, snap.runs + 1)
        }
        latest = Snapshot(next, snap.runs + 1)
    }

    /** Forgets the usage only; pins are kept elsewhere and stay. */
    fun reset() { prefs.edit { clear() }; latest = Snapshot(emptyMap(), 0) }

    companion object {
        /** The last record read or written in this process, so a visit starts from it on its first frame. */
        @Volatile var latest: Snapshot? = null
            private set

        fun forgetForTests() { latest = null }

        const val FILE = "tool_usage"
        private const val KEY_USAGE = "usage"
        private const val KEY_RUNS = "runs"
        private val COUNTED_IDS: Set<String> by lazy { ALL_TOOLS.map { it.id }.toSet() - VIEWER_TOOL.id }
    }
}

/** Ids of the tools on the Images tab. */
internal val IMAGE_TOOL_IDS: Set<String> by lazy { TOOL_SECTIONS.first { it.id == IMAGE_SECTION_ID }.tools.map { it.id }.toSet() }

internal fun mostUsedFor(tab: ToolsTab, pins: List<String>, snapshot: ToolUsageStore.Snapshot, now: Long): List<String> {
    val images = tab == ToolsTab.IMAGES
    return MostUsed.pick(
        pins = pins,
        usage = snapshot.usage,
        popular = if (images) MostUsed.POPULAR_IMAGES else MostUsed.POPULAR_PDF,
        now = now,
        eligible = { (it in IMAGE_TOOL_IDS) == images && it != VIEWER_TOOL.id },
        pinEligible = { (it in IMAGE_TOOL_IDS) == images }
    )
}
