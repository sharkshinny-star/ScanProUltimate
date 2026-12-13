package com.example.scanpro.ocr

import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript

/** How well a recognition language works, by measured character error rate (R168). */
enum class OcrTier(@StringRes val labelRes: Int) {
    FULLY_SUPPORTED(R.string.ocr_tier_fully_supported),
    EXPERIMENTAL(R.string.ocr_tier_experimental),
    UNSUPPORTED(R.string.ocr_tier_unsupported)
}

/**
 * Tier rules (the table in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`, "OCR accuracy and language tiers").
 * CER is the mean over the benchmark's pages for that script, as a fraction (0.02 = 2 %):
 * - fully supported: clean pages at or under [FULL_CLEAN_CER] and the degraded pages (blur, perspective, low light,
 *   JPEG) at or under [FULL_DEGRADED_CER];
 * - experimental: clean at or under [EXPERIMENTAL_CLEAN_CER] and degraded at or under [EXPERIMENTAL_DEGRADED_CER];
 * - unsupported: anything worse, or no engine for the script.
 */
object OcrTierRules {
    const val FULL_CLEAN_CER = 0.02
    const val FULL_DEGRADED_CER = 0.05
    const val EXPERIMENTAL_CLEAN_CER = 0.10
    const val EXPERIMENTAL_DEGRADED_CER = 0.20

    /** Null when either figure is missing: a tier is only given from a complete measured run. */
    fun classify(cleanCer: Double?, degradedCer: Double?, hasEngine: Boolean = true): OcrTier? = when {
        !hasEngine -> OcrTier.UNSUPPORTED
        cleanCer == null || degradedCer == null || cleanCer.isNaN() || degradedCer.isNaN() -> null
        cleanCer <= FULL_CLEAN_CER && degradedCer <= FULL_DEGRADED_CER -> OcrTier.FULLY_SUPPORTED
        cleanCer <= EXPERIMENTAL_CLEAN_CER && degradedCer <= EXPERIMENTAL_DEGRADED_CER -> OcrTier.EXPERIMENTAL
        else -> OcrTier.UNSUPPORTED
    }
}

/**
 * The tier shown next to each language in the OCR language picker. **Empty until a phone run of
 * `OcrAccuracyBenchmarkTest` is recorded** in the benchmark doc: the picker shows no label for a script missing here,
 * so nothing is claimed without a measurement. Fill it only from that table, with the run's device and date.
 */
object OcrLanguageTiers {
    val measured: Map<OcrScript, OcrTier> = emptyMap()

    fun tierOf(script: OcrScript): OcrTier? = measured[script]
}
