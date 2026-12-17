package com.example.scanpro.feature.library

import android.net.Uri
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Home's Recent list (U28): the five newest items of any kind, newest first, each file listed once. */
@RunWith(RobolectricTestRunner::class)
class HomeRecentMixTest {
    private fun scan(id: String, at: Long) = DocumentSummary(id, id, at, at, "", 1, null, 1L)
    private fun made(name: String, at: Long) = ToolResultFile(File("/data/results/$name"), 1L, at)
    private fun opened(name: String, at: Long, uri: String = "content://docs/$name") = RecentPdf(Uri.parse(uri), name, at)
    private fun keys(list: List<HomeRecentEntry>) = list.map { it.key }

    @Test fun newestFirstAcrossKindsAndCappedAtFive() {
        val mix = homeRecentMix(
            scans = listOf(scan("a", 90), scan("b", 70), scan("c", 10)),
            results = listOf(made("m.pdf", 80), made("n.pdf", 20)),
            opened = listOf(opened("o.pdf", 60), opened("p.pdf", 5))
        )
        assertEquals(listOf("s:a", "r:/data/results/m.pdf", "s:b", "p:content://docs/o.pdf", "r:/data/results/n.pdf"), keys(mix))
    }

    @Test fun aToolResultThatWasThenOpenedIsListedOnce() {
        val file = made("merged.pdf", 50)
        val mix = homeRecentMix(emptyList(), listOf(file), listOf(opened("merged.pdf", 90, uri = Uri.fromFile(file.file).toString())))
        assertEquals(listOf("r:/data/results/merged.pdf"), keys(mix))
    }

    @Test fun aTieGoesToTheScanThenTheResultThenTheOpenedPdf() {
        val mix = homeRecentMix(listOf(scan("a", 10)), listOf(made("m.pdf", 10)), listOf(opened("o.pdf", 10)))
        assertEquals(listOf("s:a", "r:/data/results/m.pdf", "p:content://docs/o.pdf"), keys(mix))
    }

    @Test fun nothingGivesAnEmptyList() = assertEquals(emptyList<HomeRecentEntry>(), homeRecentMix(emptyList(), emptyList(), emptyList()))
}
