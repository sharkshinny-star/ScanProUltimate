package com.example.scanpro.backup

import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Committed sample backups (`src/test/resources/backup/`) in both formats ("Backup file format" in ARCHITECTURE.md),
 * so a later change to the reader cannot silently stop restoring files that already exist on people's phones.
 * The samples are fixed bytes: never regenerate them to make a failing test pass. Setting `REGENERATE_BACKUP_FIXTURES=1`
 * rewrites them (only when the format deliberately gains a new version).
 */
class BackupFixtureTest {
    @get:Rule val tmp = TemporaryFolder()
    private val password = "fixture password"
    private val pageBytes = ByteArray(64) { (it * 7 + 3).toByte() }
    private val manifest = """{"version":1,"title":"Fixture","folder":"Samples","tags":["a","b"],"createdAt":5,"pages":[{"file":"pages/0000.jpg","ocr":"fixture text"}]}"""

    private fun resource(name: String) = File("src/test/resources/backup/$name")

    private fun zipBytes(): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("pages/0000.jpg")); zip.write(pageBytes); zip.closeEntry()
        }
    }.toByteArray()

    private fun v1(): ByteArray {
        val salt = ByteArray(16) { (it + 1).toByte() }
        val iv = ByteArray(12) { (it + 40).toByte() }
        val key = SecretKeySpec(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(password.toCharArray(), salt, 100_000, 256)).encoded, "AES"
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return ByteArrayOutputStream().also { out ->
            DataOutputStream(out).apply { write("SPK1".toByteArray()); writeInt(100_000); write(salt); write(iv); write(cipher.doFinal(zipBytes())) }
        }.toByteArray()
    }

    private fun v2(): ByteArray {
        val image = tmp.newFile("page.jpg").also { it.writeBytes(pageBytes) }
        val page = ScanPage(id = "p", documentId = "d", position = 0, sourcePath = "", imagePath = image.absolutePath, ocrText = "fixture text")
        val doc = ScanDocument(id = "d", title = "Fixture", createdAt = 5, updatedAt = 6, pdfPath = "", pages = listOf(page), sizeBytes = 0, tags = listOf("a", "b"), folderName = "Samples")
        val file = tmp.newFile("v2.scanpro")
        EncryptedDocumentPackage.write(doc, password.toCharArray(), file)
        return file.readBytes()
    }

    @Test
    fun `sample backups in both formats still restore`() {
        if (System.getenv("REGENERATE_BACKUP_FIXTURES") == "1") {
            resource("sample-v1.scanpro").also { it.parentFile.mkdirs() }.writeBytes(v1())
            resource("sample-v2.scanpro").writeBytes(v2())
        }
        for (name in listOf("sample-v1.scanpro", "sample-v2.scanpro")) {
            val copy = File(tmp.root, "copy-$name").also { resource(name).copyTo(it) } // restore deletes its input
            val restored = EncryptedDocumentPackage.read(copy, File(tmp.root, "out-$name"), password.toCharArray())
            assertEquals(name, "Fixture", restored.title)
            assertEquals(name, listOf("a", "b"), restored.tags)
            assertEquals(name, "fixture text", restored.pages.single().ocrText)
            assertArrayEquals(name, pageBytes, restored.pages.single().file.readBytes())
        }
    }
}
