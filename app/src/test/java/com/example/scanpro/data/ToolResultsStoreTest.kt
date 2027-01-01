package com.example.scanpro.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tool outputs move out of the one-day cache into Made with tools, never overwrite each other, and only results can be deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolResultsStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = ToolResultsStore(context)
    private val exports = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun output(name: String, text: String = "%PDF-1.4 $name") = File(exports, name).apply { writeText(text) }

    @Test
    fun `a finished output moves out of the cache into the results folder`() {
        val made = output("report compressed.pdf")
        val kept = store.keep(made)
        assertFalse("left in the cache, where it is deleted after a day", made.exists())
        assertEquals(File(context.filesDir, ToolResultsStore.DIR).canonicalPath, kept.parentFile!!.canonicalPath)
        assertEquals("%PDF-1.4 report compressed.pdf", kept.readText())
        assertEquals(listOf(kept.name), store.items.value.map { it.name })
    }

    @Test
    fun `a second result with the same name gets a number instead of replacing the first`() {
        val first = store.keep(output("a.pdf", "first"))
        val second = store.keep(output("a.pdf", "second"))
        assertEquals("a.pdf", first.name)
        assertEquals("a (2).pdf", second.name)
        assertEquals("first", first.readText())
        assertEquals(2, store.items.value.size)
    }

    /** F887: a split into hundreds of parts read the whole folder again after each one. */
    @Test
    fun `all parts of a result are kept in their order and listed together`() {
        store.keep(output("part 2.pdf", "older"))
        var listed = 0
        val seen = kotlinx.coroutines.runBlocking {
            val watching = launch(kotlinx.coroutines.Dispatchers.Unconfined) { store.items.collect { listed++ } }
            val kept = store.keepAll(List(4) { output("part ${it + 1}.pdf", "part ${it + 1}") })
            watching.cancel()
            kept
        }
        assertEquals(listOf("part 1", "part 2", "part 3", "part 4"), seen.map { it.readText() })
        assertEquals("part 2 (2).pdf", seen[1].name)
        assertEquals(5, store.items.value.size)
        assertEquals("the list as it was, and once with all of them", 2, listed)
        assertEquals(emptyList<File>(), store.keepAll(emptyList()))
    }

    @Test
    fun `keeping twice does not copy a kept file again`() {
        val kept = store.keep(output("b.pdf"))
        assertEquals(kept, store.keep(kept))
        assertEquals(1, store.items.value.size)
    }

    @Test
    fun `with no space for a copy the finished file itself is moved out of the cache`() {
        val made = output("full.pdf", "the whole file")
        store.copyFile = { _, to ->
            to.writeText("the")
            throw IOException("No space left on device")
        }
        val kept = store.keep(made)
        assertEquals(store.dir().canonicalPath, kept.parentFile!!.canonicalPath)
        assertEquals("the whole file", kept.readText())
        assertFalse("left in the cache, where it is deleted after a day", made.exists())
        assertEquals(listOf("full.pdf"), store.items.value.map { it.name })
        assertEquals("no partial copy left", listOf("full.pdf"), store.dir().list()!!.toList())
    }

    @Test
    fun `with no space for a copy an earlier result of the same name is not replaced`() {
        val first = store.keep(output("same.pdf", "first"))
        store.copyFile = { _, _ -> throw IOException("No space left on device") }
        val second = store.keep(output("same.pdf", "second"))
        assertEquals("same (2).pdf", second.name)
        assertEquals("first", first.readText())
        assertEquals("second", second.readText())
    }

    @Test
    fun `a half-copied result is never listed and the cache file stays whole until the copy is`() {
        val made = output("big.pdf", "the whole file")
        var halfWay: List<String>? = null
        var partialName = ""
        store.copyFile = { from, to ->
            to.writeText("the")
            // What the next start would find if the process ended here.
            partialName = to.name
            halfWay = ToolResultsStore(context).apply { refresh() }.items.value.map { it.name }
            assertFalse(File(store.dir(), "big.pdf").exists())
            assertEquals("the whole file", made.readText())
            from.copyTo(to, overwrite = true)
        }
        val kept = store.keep(made)
        assertEquals(emptyList<String>(), halfWay)
        assertTrue("CacheCleaner sweeps this name: $partialName", partialName.matches(Regex("""\.restoring_[0-9a-fA-F-]{36}""")))
        assertEquals("the whole file", kept.readText())
        assertEquals(listOf("big.pdf"), store.dir().list()!!.toList())
    }

    @Test
    fun `delete removes a result but refuses a file outside the results folder`() {
        val kept = store.keep(output("c.pdf"))
        val elsewhere = File(context.filesDir, "documents/keep-me.pdf").apply { parentFile!!.mkdirs(); writeText("x") }
        assertFalse(store.delete(elsewhere))
        assertTrue(elsewhere.exists())
        assertTrue(store.delete(kept))
        assertTrue(store.items.value.isEmpty())
    }

    @Test
    fun `free names number before the extension and handle names without one`() {
        val dir = File(context.cacheDir, "names").apply { mkdirs() }
        File(dir, "x.tar.gz").writeText("")
        File(dir, "notes").writeText("")
        assertEquals("x.tar (2).gz", ToolResultsStore.freeName(dir, "x.tar.gz").name)
        assertEquals("notes (2)", ToolResultsStore.freeName(dir, "notes").name)
    }

    @Test
    fun `a result deleted with Undo leaves the list but stays on disk until the delete is settled`() {
        val kept = store.keep(output("undo.pdf"))
        val other = store.keep(output("other.pdf"))
        store.hide(kept)
        assertEquals(listOf(other.name), store.items.value.map { it.name })
        assertTrue("still on disk while Undo is offered", kept.exists())
        store.refresh()
        assertEquals("a refresh does not bring it back", listOf(other.name), store.items.value.map { it.name })
        store.unhide(kept)
        assertEquals(setOf(kept.name, other.name), store.items.value.map { it.name }.toSet())
        store.hide(kept)
        assertTrue(store.delete(kept))
        assertFalse(kept.exists())
        assertEquals(listOf(other.name), store.items.value.map { it.name })
    }
}
