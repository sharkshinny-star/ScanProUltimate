package com.example.scanpro.data

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseVersionTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun header(version: Int, size: Int = 100): ByteArray =
        ByteArray(size).also { ByteBuffer.wrap(it).putInt(60, version) }

    @Test fun readsTheSchemaVersionFromTheFileHeader() {
        val file = tmp.newFile("a.db").also { it.writeBytes(header(7)) }
        assertEquals(7, databaseVersion(file))
    }

    /** A write-ahead log as SQLite writes it: header, then frames of a 24-byte header and one page. */
    private fun wal(vararg frames: Triple<Int, Int, Int?>, pageSize: Int = 512, salts: Pair<Int, Int> = 11 to 22, frameSalts: Pair<Int, Int> = salts): ByteArray {
        val buffer = ByteBuffer.allocate(32 + frames.size * (24 + pageSize))
        buffer.putInt(0x377f0682).putInt(3007000).putInt(pageSize).putInt(0).putInt(salts.first).putInt(salts.second).putInt(0).putInt(0)
        for ((page, commitSize, version) in frames) {
            val start = buffer.position()
            buffer.putInt(page).putInt(commitSize).putInt(frameSalts.first).putInt(frameSalts.second).putInt(0).putInt(0)
            if (version != null) buffer.putInt(start + 24 + 60, version)
            buffer.position(start + 24 + pageSize)
        }
        return buffer.array()
    }

    private fun database(version: Int, walBytes: ByteArray): File {
        val file = tmp.newFile("w${System.nanoTime()}.db").also { it.writeBytes(header(version, 512)) }
        File(file.path + "-wal").writeBytes(walBytes)
        return file
    }

    @Test fun aMigrationStillOnlyInTheLogIsSeen() {
        // Page 2 changed, then page 1 with the new version, committed by the last frame.
        assertEquals(5, databaseVersion(database(4, wal(Triple(2, 0, null), Triple(1, 0, 5), Triple(3, 3, null)))))
    }

    @Test fun anUncommittedPageOneInTheLogDoesNotCount() {
        assertEquals(4, databaseVersion(database(4, wal(Triple(2, 2, null), Triple(1, 0, 5)))))
    }

    @Test fun framesFromAnEarlierLogAreIgnored() {
        assertEquals(4, databaseVersion(database(4, wal(Triple(1, 1, 5), frameSalts = 1 to 2))))
    }

    @Test fun aDamagedLogFallsBackToTheFileHeader() {
        assertEquals(4, databaseVersion(database(4, byteArrayOf(1, 2, 3))))
    }

    @Test fun tooShortOrMissingFilesHaveNoVersion() {
        assertNull(databaseVersion(tmp.newFile("short.db").also { it.writeBytes(ByteArray(10)) }))
        assertNull(databaseVersion(File(tmp.root, "missing.db")))
    }
}
