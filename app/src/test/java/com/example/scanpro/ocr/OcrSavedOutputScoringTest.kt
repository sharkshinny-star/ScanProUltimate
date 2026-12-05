package com.example.scanpro.ocr

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Offline rescoring of a run pulled off the phone (R168). Skipped unless `-Pscanpro.ocrBenchDir=<folder>` names a run
 * folder (`run-<time>`, holding `cases.tsv`) or a folder of run folders. Writes `summary-rescored.md` next to each
 * `cases.tsv` and prints the table, so a scorer change can be applied to old runs without the phone.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*OcrSavedOutputScoringTest' -Pscanpro.ocrBenchDir=$PWD/ocr-bench
 */
class OcrSavedOutputScoringTest {
    @Test fun rescorePulledRuns() {
        val root = System.getProperty("scanpro.ocrBenchDir").orEmpty()
        assumeTrue("set -Pscanpro.ocrBenchDir to rescore a pulled run", root.isNotEmpty())
        val runs = File(root).walkTopDown().filter { it.name == OcrBenchReport.CASES }.map { it.parentFile }.toList()
        check(runs.isNotEmpty()) { "no ${OcrBenchReport.CASES} under $root" }
        runs.sortedBy { it.name }.forEach { dir ->
            val header = "Rescored ${dir.name} (offline, scorer of this build)"
            val table = OcrBenchReport.markdown(OcrBenchReport.summarise(OcrBenchReport.read(dir)), header)
            File(dir, "summary-rescored.md").writeText(table)
            println(table)
        }
    }
}
