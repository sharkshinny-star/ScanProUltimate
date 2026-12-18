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
}
