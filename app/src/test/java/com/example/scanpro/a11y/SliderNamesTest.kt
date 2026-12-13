package com.example.scanpro.a11y

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F429: a slider without a name is read by TalkBack as "slider, 43 per cent" and nothing else. Every `Slider(` call
 * in the app's sources must carry semantics (a content description or a state description) inside the call, or sit
 * in a helper that does. A source check, because the tool pages need a picked PDF before their sliders are shown.
 */
class SliderNamesTest {
    @Test fun everySliderCallCarriesSemantics() {
        val unnamed = mutableListOf<String>()
        var seen = 0
        File("src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            Regex("""(?<![A-Za-z.])(Range)?Slider\(""").findAll(text).forEach { match ->
                // Skip declarations such as `fun QualitySlider(`: the lookbehind already drops names ending in Slider.
                val start = match.range.last
                var depth = 1
                var i = start + 1
                while (i < text.length && depth > 0) {
                    when (text[i]) { '(' -> depth++; ')' -> depth-- }
                    i++
                }
                seen++
                val call = text.substring(start, i)
                if ("semantics" !in call) unnamed += "${file.path}:${text.take(start).count { it == '\n' } + 1}"
            }
        }
        assertTrue("no Slider( call was found: the check is broken", seen >= 10)
        assertTrue("sliders without a TalkBack name:\n" + unnamed.joinToString("\n"), unnamed.isEmpty())
    }
}
