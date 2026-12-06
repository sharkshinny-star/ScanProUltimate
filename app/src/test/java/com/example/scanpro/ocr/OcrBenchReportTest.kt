package com.example.scanpro.ocr

import com.example.scanpro.model.OcrScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Aggregation, tiers and the file round trip. The cases are made up here to exercise the code; they are not
 * measurements, and no tier in the app comes from them.
 */
class OcrBenchReportTest {
    @get:Rule val tmp = TemporaryFolder()

    private val truth = "The library opens at nine.\nPlease fill in your name."

    private fun case(condition: String, output: String?, ms: Double, kind: String = OcrBenchReport.KIND_WARM, script: OcrBenchScript = OcrBenchScript.LATIN) =
        OcrBenchCase("${script.code}-$condition-$kind-$ms", script, condition, "single", kind, ms, truth, output)

    private fun fullRun(degradedOutput: String) = listOf(
        case(OcrBenchCondition.CLEAN, truth, 100.0),
        case(OcrBenchCondition.CLEAN, truth, 900.0, OcrBenchReport.KIND_COLD),
        case(OcrBenchCondition.CLEAN, null, 50.0, OcrBenchReport.KIND_PREPARE),
    ) + OcrBenchCondition.DEGRADED.mapIndexed { i, c -> case(c, degradedOutput, 110.0 + i * 10) }

    @Test fun perfectRunIsFullySupported() {
        val s = OcrBenchReport.summarise(fullRun(truth)).single()
        assertEquals(0.0, s.cleanCer!!, 0.0)
        assertEquals(0.0, s.degradedCer!!, 0.0)
        assertEquals(OcrTier.FULLY_SUPPORTED, s.tier)
        assertEquals(5, s.pages)
        assertEquals(900.0, s.coldMs!!, 0.0)
        assertEquals(50.0, s.prepareMs!!, 0.0)
        assertEquals(1.0, s.readingOrder!!, 0.0)
    }

    @Test fun degradedErrorsLowerTheTier() {
        // 6 edits over 51 characters: about 12 % on every degraded page, clean perfect.
        val noisy = "The librarv opems at ninc.\nPlease fil in yuor name."
        val s = OcrBenchReport.summarise(fullRun(noisy)).single()
        assertTrue("degraded ${s.degradedCer}", s.degradedCer!! in 0.05..0.20)
        assertEquals(OcrTier.EXPERIMENTAL, s.tier)
    }

    @Test fun missingConditionGivesNoTier() {
        val s = OcrBenchReport.summarise(fullRun(truth).filter { it.condition != OcrBenchCondition.JPEG }).single()
        assertNull(s.degradedCer)
        assertNull(s.tier)
    }

    @Test fun scriptWithoutEngineIsUnsupported() {
        val s = OcrBenchReport.summarise(listOf(case(OcrBenchCondition.CLEAN, null, 0.0, "fixture", OcrBenchScript.TAMIL))).single()
        assertEquals(OcrTier.UNSUPPORTED, s.tier)
        assertEquals(0, s.pages)
    }

    @Test fun percentileNearestRank() {
        val v = (1..20).map { it.toDouble() }
        assertEquals(10.0, OcrBenchReport.percentile(v, 50.0)!!, 0.0)
        assertEquals(19.0, OcrBenchReport.percentile(v, 95.0)!!, 0.0)
        assertEquals(1.0, OcrBenchReport.percentile(listOf(1.0), 95.0)!!, 0.0)
        assertNull(OcrBenchReport.percentile(emptyList(), 50.0))
    }

    @Test fun tierThresholds() {
        assertEquals(OcrTier.FULLY_SUPPORTED, OcrTierRules.classify(0.02, 0.05))
        assertEquals(OcrTier.EXPERIMENTAL, OcrTierRules.classify(0.021, 0.05))
        assertEquals(OcrTier.EXPERIMENTAL, OcrTierRules.classify(0.10, 0.20))
        assertEquals(OcrTier.UNSUPPORTED, OcrTierRules.classify(0.10, 0.21))
        assertEquals(OcrTier.UNSUPPORTED, OcrTierRules.classify(null, null, hasEngine = false))
        assertNull(OcrTierRules.classify(0.01, null))
    }

    @Test fun writeReadRoundTripRescoresTheSame() {
        val run = fullRun("The library opens at nine.\nPlease fill in your nane.") +
            OcrBenchCase("latin-err", OcrBenchScript.LATIN, OcrBenchCondition.CLEAN, "single", OcrBenchReport.KIND_WARM, 5.0, truth, null, "IllegalState\tbad\nmodel")
        val dir = tmp.newFolder("run")
        OcrBenchReport.write(dir, run)
        val back = OcrBenchReport.read(dir)
        assertEquals(run.size, back.size)
        assertEquals("IllegalState bad model", back.last().error)
        assertEquals(OcrBenchReport.summarise(run).map { it.copy(errors = 0) }, OcrBenchReport.summarise(back).map { it.copy(errors = 0) })
        assertEquals(1, OcrBenchReport.summarise(back).single().errors)
    }

    @Test fun markdownNamesTheRunAndEveryScript() {
        val md = OcrBenchReport.markdown(OcrBenchReport.summarise(fullRun(truth) + case(OcrBenchCondition.CLEAN, null, 0.0, "fixture", OcrBenchScript.BENGALI)), "Run X on Device Y")
        assertTrue(md.startsWith("Run X on Device Y"))
        assertTrue(md.contains("| latin | 5 | 0.0 | 0.0 |"))
        assertTrue(md.contains("fully supported"))
        assertTrue(md.contains("| bengali | 0 |") && md.contains("unsupported (no engine)"))
    }

    @Test fun noTierIsShownBeforeAPhoneRun() {
        // R168: the picker shows tiers only from a recorded phone run. Update this test with the run that fills the map.
        assertTrue(OcrLanguageTiers.measured.isEmpty())
        OcrScript.entries.forEach { assertNull(OcrLanguageTiers.tierOf(it)) }
    }

    @Test fun everyAppScriptIsBenchmarked() {
        assertEquals(OcrScript.entries.toSet(), OcrBenchScript.entries.mapNotNull { it.appScript }.toSet())
    }
}
