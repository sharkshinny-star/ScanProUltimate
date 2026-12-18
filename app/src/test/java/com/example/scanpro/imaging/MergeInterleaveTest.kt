package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N10: Merge can take the two files' pages in turn (front and back scans from a one-sided feeder), with the backs read
 * last page first when the stack was turned over. Each test page has its own width, so the order can be read back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MergeInterleaveTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "merge-interleave-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun fileAfterFileIsTheDefault() {
        assertEquals(
            listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1, 1 to 2),
            MergeOptions.pageOrder(listOf(2, 3), MergeOptions())
        )
        // Reversing only means something when the pages alternate.
        assertEquals(
            listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1),
            MergeOptions.pageOrder(listOf(2, 2), MergeOptions(reverseSecond = true))
        )
    }

    @Test
    fun alternatingTakesOnePageFromEachFileInTurn() {
        assertEquals(
            listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1, 0 to 2, 1 to 2),
            MergeOptions.pageOrder(listOf(3, 3), MergeOptions(interleave = true))
        )
    }

    @Test
    fun turnedOverBacksAreReadLastPageFirst() {
        assertEquals(
            listOf(0 to 0, 1 to 2, 0 to 1, 1 to 1, 0 to 2, 1 to 0),
            MergeOptions.pageOrder(listOf(3, 3), MergeOptions(interleave = true, reverseSecond = true))
        )
    }

    @Test
    fun extraPagesOfTheLongerFileGoAtTheEnd() {
        assertEquals(
            listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1, 0 to 2, 0 to 3),
            MergeOptions.pageOrder(listOf(4, 2), MergeOptions(interleave = true))
        )
        assertEquals(
            listOf(0 to 0, 1 to 0, 1 to 1),
            MergeOptions.pageOrder(listOf(1, 2), MergeOptions(interleave = true))
        )
        assertEquals(emptyList<Pair<Int, Int>>(), MergeOptions.pageOrder(listOf(0, 0), MergeOptions(interleave = true)))
    }

    @Test
    fun mergedFileHasFrontsAndBacksInTurn() = runBlocking {
        val fronts = pdf("fronts.pdf", widths = listOf(101f, 102f, 103f))
        val backs = pdf("backs.pdf", widths = listOf(203f, 202f, 201f)) // scanned with the stack turned over
        val output = File(dir, "out.pdf")

        val result = PdfToolsEngine.mergePdfs(
            context, listOf(fronts, backs), output, options = MergeOptions(interleave = true, reverseSecond = true)
        )

        assertEquals(6, result.pageCount)
        PDDocument.load(output).use { doc ->
            assertEquals(listOf(101f, 201f, 102f, 202f, 103f, 203f), doc.pages.map { it.mediaBox.width })
        }
    }

    /** T12: the saved file is exactly the selection: left-out pages gone, turns applied, interleave order kept. */
    @Test
    fun mergedFileEqualsTheSelection() = runBlocking {
        val fronts = pdf("fronts2.pdf", widths = listOf(101f, 102f, 103f))
        val backs = pdf("backs2.pdf", widths = listOf(203f, 202f, 201f))
        val output = File(dir, "out2.pdf")
        val options = MergeOptions(
            interleave = true, reverseSecond = true,
            excluded = mapOf(0 to setOf(1), 1 to setOf(0)), // fronts p2 and the backs' last-scanned (p1 = 203) are left out
            rotations = mapOf(0 to mapOf(2 to 90), 1 to mapOf(2 to 270))
        )
        val expected = MergeOptions.pageOrder(listOf(3, 3), options)
        assertEquals(listOf(0 to 0, 1 to 2, 0 to 2, 1 to 1), expected)

        val result = PdfToolsEngine.mergePdfs(context, listOf(fronts, backs), output, options = options)

        assertEquals(expected.size, result.pageCount)
        PDDocument.load(output).use { doc ->
            assertEquals(expected.size, doc.numberOfPages)
            assertEquals(listOf(101f, 201f, 103f, 202f), doc.pages.map { it.mediaBox.width })
            assertEquals(listOf(0, 270, 90, 0), doc.pages.map { it.rotation })
        }
    }

    private fun pdf(name: String, widths: List<Float>): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            widths.forEach { doc.addPage(PDPage(PDRectangle(it, 300f))) }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }
}
