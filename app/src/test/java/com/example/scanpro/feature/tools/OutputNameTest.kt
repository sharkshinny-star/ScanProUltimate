package com.example.scanpro.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Test

/** T22/H25: one word per tool, the last tool's word wins, never stacked; a taken name gets " (2)"; any script is kept. */
class OutputNameTest {
    private val cases = listOf(
        // source base, suffix, expected
        Triple("Invoice", "compressed", "Invoice compressed.pdf"),
        Triple("Invoice compressed", "protected", "Invoice protected.pdf"),
        Triple("Invoice compressed protected", "numbered", "Invoice numbered.pdf"),
        Triple("Invoice compressed (2)", "protected", "Invoice protected.pdf"),
        Triple("Invoice compressed", "compressed", "Invoice compressed.pdf"),
        Triple("Invoice resized 800x600", "greyscaled", "Invoice greyscaled.pdf"),
        Triple("Invoice 4-up", "with header and footer", "Invoice with header and footer.pdf"),
        Triple("Invoice with header and footer", "archived", "Invoice archived.pdf"),
        Triple("report marked up", "compressed", "report compressed.pdf"),
        Triple("बिल compressed", "protected", "बिल protected.pdf"),
        Triple("ரசீது", "compressed", "ரசீது compressed.pdf"),
        Triple("请求书 (2)", "compressed", "请求书 (2) compressed.pdf"),
        Triple("compressed", "protected", "compressed protected.pdf"),
        Triple("Trip (Rome) 2026", "cropped", "Trip (Rome) 2026 cropped.pdf")
    )

    @Test fun table() = cases.forEach { (base, suffix, expected) ->
        assertEquals("$base + $suffix", expected, OutputName.of(base, suffix))
    }

    @Test fun collisionsGetANumber() {
        val taken = setOf("Invoice compressed.pdf", "Invoice compressed (2).pdf")
        assertEquals("Invoice compressed (3).pdf", OutputName.unique("Invoice compressed.pdf") { it in taken })
        assertEquals("Invoice protected.pdf", OutputName.unique("Invoice protected.pdf") { it in taken })
    }

    @Test fun theSameToolTwiceCollidesInsteadOfStacking() {
        val first = OutputName.of("Invoice", "compressed")
        val second = OutputName.of(first.removeSuffix(".pdf"), "compressed")
        assertEquals(first, second)
        assertEquals("Invoice compressed (2).pdf", OutputName.unique(second) { it == first })
    }

    @Test fun longNamesKeepTheSuffix() {
        val name = OutputName.of("a".repeat(200), "compressed")
        assertEquals(true, name.endsWith(" compressed.pdf"))
        assertEquals(true, name.removeSuffix(".pdf").length <= 80)
    }

    @Test fun everyToolSuffixIsKnown() = ToolOutputNames.forTool.values.forEach {
        assertEquals(it, "Invoice", OutputName.stem("Invoice $it"))
    }
}
