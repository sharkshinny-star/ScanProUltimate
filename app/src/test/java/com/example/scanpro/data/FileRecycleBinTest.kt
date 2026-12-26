package com.example.scanpro.data

import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Plan A3: the Recycle bin's earlier versions of files keep exact bytes, restore them, and never lose a version. */
class FileRecycleBinTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 1_000_000_000L
    private fun bin() = FileRecycleBin({ folder.root.resolve("bin") }, { now })
    private val day = 24L * 60 * 60 * 1000

    @Test fun keepsAnExactCopyAndRestoreBringsTheOldBytesBackKeepingTheLaterOne() {
        val file = folder.newFile("Invoice.pdf").apply { writeBytes(ByteArray(200_000) { (it % 251).toByte() }) }
        val old = file.readBytes()
        val bin = bin()
        val entry = bin.keepCopy("Invoice.pdf", file.toURI().toString()) { file.inputStream() }
        file.writeBytes("edited".toByteArray())

        assertArrayEquals(old, entry.file.readBytes())
        assertEquals(listOf(entry.id), bin.entries.value.map { it.id })
        assertEquals(FileRecycleBin.Restore.RESTORED, bin.restore(entry, { file.inputStream() }, { file.outputStream() }))
        assertArrayEquals(old, file.readBytes())
        val later = bin.entries.value.single()
        assertArrayEquals("the edited version took its place in the bin", "edited".toByteArray(), later.file.readBytes())
    }

    @Test fun aFileThatCannotBeWrittenKeepsTheEntryAndTheFile() {
        val file = folder.newFile("a.pdf").apply { writeText("new") }
        val bin = bin()
        val entry = bin.keepCopy("a.pdf", "content://x/a") { "old".byteInputStream() }
        assertEquals(FileRecycleBin.Restore.NOT_WRITABLE, bin.restore(entry, { file.inputStream() }, { null }))
        assertEquals("new", file.readText())
        assertEquals(listOf(entry.id), bin.entries.value.map { it.id })
    }

    @Test fun aWriteThatFailsHalfWayPutsTheFileBack() {
        val file = folder.newFile("a.pdf").apply { writeText("current version") }
        val bin = bin()
        val entry = bin.keepCopy("a.pdf", "content://x/a") { "old version, longer than the buffer".byteInputStream() }
        var calls = 0
        val outcome = bin.restore(entry, { file.inputStream() }) {
            calls++
            if (calls == 1) object : OutputStream() {
                val real = file.outputStream()
                override fun write(b: Int) = throw IOException("disk full")
                override fun write(b: ByteArray, off: Int, len: Int) { real.write(b, off, 3); throw IOException("disk full") }
                override fun close() = real.close()
            } else file.outputStream()
        }
        assertEquals(FileRecycleBin.Restore.FAILED, outcome)
        assertEquals("current version", file.readText())
        assertTrue(bin.entries.value.any { it.id == entry.id })
    }

    @Test fun adoptMovesTheSafetyCopyAndEntriesSurviveANewInstance() {
        val safety = folder.newFile("safety.pdf").apply { writeText("before") }
        val entry = bin().adopt(safety, "Report.pdf", "file:///x/Report.pdf")
        assertTrue(!safety.exists())
        val again = bin().refresh().single()
        assertEquals(entry.copy(file = again.file), again)
        assertEquals("before", again.file.readText())
    }

    @Test fun purgeDeletesOnlyEntriesPastTheRetention() {
        val bin = bin()
        val old = bin.keepCopy("old.pdf", "") { "1".byteInputStream() }
        now += 20 * day
        val young = bin.keepCopy("young.pdf", "") { "2".byteInputStream() }
        now += 11 * day
        assertEquals(1, bin.purgeExpired(30))
        assertEquals(listOf(young.id), bin.entries.value.map { it.id })
        assertTrue(!old.file.exists())
    }

    @Test(expected = IllegalStateException::class) fun anEmptyReadKeepsNothing() {
        val bin = bin()
        try {
            bin.keepCopy("e.pdf", "") { ByteArray(0).inputStream() }
        } finally {
            assertTrue(bin.refresh().isEmpty())
            assertTrue(folder.root.resolve("bin").listFiles().orEmpty().isEmpty())
        }
    }

    @Test fun aCurrentVersionThatCannotBeReadIsNotOverwritten() {
        // Review 2026-12-19 #3: with no safety copy of the later version, nothing is written over it.
        val file = folder.newFile("doc.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val bin = bin()
        val entry = bin.keepCopy("doc.pdf", file.toURI().toString()) { file.inputStream() }
        file.writeBytes(byteArrayOf(9, 9, 9, 9))
        var written = false
        val outcome = bin.restore(entry, { null }) { written = true; file.outputStream() }
        assertEquals(FileRecycleBin.Restore.NOT_WRITABLE, outcome)
        assertTrue("nothing written", !written)
        assertArrayEquals(byteArrayOf(9, 9, 9, 9), file.readBytes())
        assertEquals(listOf(entry.id), bin.refresh().map { it.id })
    }

    @Test fun anEntryWhoseDateWasLostIsNotPurgedAtOnce() {
        // Review 2026-12-19 #11: a damaged record takes the kept bytes' date instead of 0.
        val bin = bin()
        val file = folder.newFile("old.pdf").apply { writeBytes(byteArrayOf(1, 2)) }
        val entry = bin.keepCopy("old.pdf", "content://x/1") { file.inputStream() }
        val meta = folder.root.resolve("bin").listFiles()!!.single { it.name.startsWith(entry.id) && it != entry.file }
        meta.writeText(meta.readLines().filterNot { it.startsWith("at=") }.joinToString("\n"))
        now = entry.file.lastModified() + day
        assertEquals(0, bin.purgeExpired(30))
        assertEquals(1, bin.refresh().size)
    }

    @Test fun adoptWhoseRecordCannotBeWrittenLeavesTheFileWhereItWas() {
        // R413: the file was moved before its record was written, so a failed record hid the only earlier version.
        val safety = folder.newFile("safety.pdf").apply { writeText("before") }
        val failing = FileRecycleBin({ folder.root.resolve("bin") }, { throw IOException("disk full") })
        assertTrue(runCatching { failing.adopt(safety, "Report.pdf", "file:///x/Report.pdf") }.isFailure)
        assertEquals("before", safety.readText())
        assertTrue(folder.root.resolve("bin").listFiles().orEmpty().isEmpty())
    }

    @Test fun keptBytesWithoutAReadableRecordAreListedWithoutANameAndKeptForTheRetention() {
        val dir = folder.root.resolve("bin").apply { mkdirs() }
        now = 1_700_000_000_000L
        dir.resolve("lost.bin").apply { writeText("no record"); setLastModified(now) }
        dir.resolve("damaged.bin").apply { writeText("bad record"); setLastModified(now) }
        dir.resolve("damaged.properties").writeText("name=\\u00zz")
        val bin = bin()
        assertEquals(setOf("lost", "damaged"), bin.refresh().map { it.id }.toSet())
        assertTrue(bin.entries.value.all { it.name.isEmpty() && it.originalUri.isEmpty() && it.trashedAt == now })
        now += 29 * day
        assertEquals(0, bin.purgeExpired(30))
        assertEquals("no record", dir.resolve("lost.bin").readText())
    }

    @Test fun leftoversOfACrashAreNotListedAndGoAfterTheRetention() {
        val dir = folder.root.resolve("bin").apply { mkdirs() }
        now = 1_700_000_000_000L
        val leftovers = listOf("a.part", "b.properties", "c.properties.tmp").map { dir.resolve(it).apply { writeText("x"); setLastModified(now) } }
        val bin = bin()
        assertTrue(bin.refresh().isEmpty())
        bin.purgeExpired(30)
        assertTrue(leftovers.all { it.exists() })
        now += 31 * day
        bin.purgeExpired(30)
        assertTrue(leftovers.none { it.exists() })
    }
}
