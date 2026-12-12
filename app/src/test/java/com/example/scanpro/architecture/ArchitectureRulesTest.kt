package com.example.scanpro.architecture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T117 step 1 (docs/CODE_STRUCTURE_AUDIT_2026-12-05.md): keeps the package dependency direction from getting worse.
 * It reads the import lines of the main sources, so it needs no Android runtime. Violations that exist today are listed in
 * `architecture/baseline.txt`; a new violation fails the test, and so does a baseline line that no longer applies
 * (delete it, so the list only shrinks).
 */
class ArchitectureRulesTest {
    private val root = "com.example.scanpro"

    /** package directory (under main/java/com/example/scanpro) -> import prefixes it must not use */
    private val rules: Map<String, List<String>> = buildMap {
        val noCompose = listOf("androidx.compose")
        for (d in listOf("model", "data", "imaging", "ocr", "intelligence", "work", "backup", "core/text", "core/operations")) put(d, noCompose)
        val aboveImaging = listOf("feature", "ui", "core.ui", "core.designsystem", "navigation", "scanner").map { "$root.$it" }
        put("imaging", noCompose + aboveImaging + "$root.data")
        put("work", noCompose + "$root.scanner.ui")
        put("core/ui", listOf("$root.feature"))
        put("scanner", noCompose + listOf("feature", "ui", "core.ui", "core.designsystem", "navigation").map { "$root.$it" })
        put("model", noCompose + listOf("feature", "ui", "core.ui", "core.designsystem", "navigation", "scanner", "data", "imaging").map { "$root.$it" })
        put("data", noCompose + listOf("feature", "ui", "core.ui", "core.designsystem", "navigation", "scanner").map { "$root.$it" })
    }

    private fun mainDir(): File =
        listOf("src/main/java", "app/src/main/java").map { File(it, root.replace('.', '/')) }.first { it.isDirectory }

    private fun violations(): Set<String> {
        val base = mainDir()
        val out = sortedSetOf<String>()
        for ((dir, banned) in rules) {
            File(base, dir).walkTopDown().filter { it.isFile && it.extension == "kt" && !(dir == "scanner" && it.relativeTo(base).path.replace(File.separatorChar, '/').startsWith("scanner/ui/")) }.forEach { f ->
                f.readLines().forEach { line ->
                    val imp = line.trim().removePrefix("import ").takeIf { line.trim().startsWith("import ") } ?: return@forEach
                    if (banned.any { imp == it || imp.startsWith("$it.") }) {
                        out += "${f.relativeTo(base).path.replace(File.separatorChar, '/')} -> $imp"
                    }
                }
            }
        }
        return out
    }

    @Test
    fun noNewDependencyViolationsAndBaselineOnlyShrinks() {
        val baseline = javaClass.getResourceAsStream("/architecture/baseline.txt")!!.bufferedReader().readLines()
            .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val now = violations()
        val added = now - baseline
        val gone = baseline - now
        assertTrue("New dependency violations (fix the import, do not extend the baseline):\n" + added.joinToString("\n"), added.isEmpty())
        assertTrue("Fixed, remove from architecture/baseline.txt:\n" + gone.joinToString("\n"), gone.isEmpty())
    }
}
