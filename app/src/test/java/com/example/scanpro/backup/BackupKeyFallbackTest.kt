package com.example.scanpro.backup

import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.File
import java.security.NoSuchAlgorithmException
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Android 7.0 and 7.1 have no PBKDF2WithHmacSHA256: backups there must still be made, restored and shared with newer phones. */
class BackupKeyFallbackTest {
    @get:Rule val tmp = TemporaryFolder()
    private val platform = EncryptedDocumentPackage.platformKeyFactory
    private val pageBytes = ByteArray(64) { (it * 7 + 3).toByte() }

    @After fun restorePlatform() { EncryptedDocumentPackage.platformKeyFactory = platform }

    private fun onAndroid7() {
        EncryptedDocumentPackage.platformKeyFactory = { throw NoSuchAlgorithmException("PBKDF2WithHmacSHA256") }
    }

    private fun onNewerAndroid() { EncryptedDocumentPackage.platformKeyFactory = platform }

    private fun write(password: String): File {
        val image = tmp.newFile().also { it.writeBytes(pageBytes) }
        val page = ScanPage(id = "p", documentId = "d", position = 0, sourcePath = "", imagePath = image.absolutePath, ocrText = "text")
        val doc = ScanDocument(id = "d", title = "Lease", createdAt = 5, updatedAt = 6, pdfPath = "", pages = listOf(page), sizeBytes = 0)
        return tmp.newFile().also { EncryptedDocumentPackage.write(doc, password.toCharArray(), it) }
    }

    private fun assertOpens(file: File, password: String, title: String) {
        val restored = EncryptedDocumentPackage.read(file, File(tmp.root, "out-${file.name}"), password.toCharArray())
        assertEquals(title, restored.title)
        assertArrayEquals(pageBytes, restored.pages.single().file.readBytes())
    }

    @Test
    fun `the fallback gives the same key as the platform`() {
        val salts = listOf(ByteArray(16), ByteArray(16) { (it * 17 + 200).toByte() })
        for (password in listOf("correct horse", "\u0938\u0939\u0940 \u092a\u093e\u0938\u0935\u0930\u094d\u0921", "lock \uD83D\uDD12\uD83D\uDE00 key")) {
            for (salt in salts) for (rounds in listOf(100_000, 600_000)) {
                val expected = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec(password.toCharArray(), salt, rounds, 256)).encoded
                val actual = EncryptedDocumentPackage.deriveKeyBytesWithoutPlatform(password.toCharArray(), salt, rounds)
                assertArrayEquals("$password, $rounds rounds", expected, actual)
            }
        }
    }

    @Test
    fun `a backup made on Android 7 opens on a newer phone and the other way round`() {
        val password = "correct horse"
        onAndroid7()
        val old = write(password)
        onNewerAndroid()
        assertOpens(old, password, "Lease")
        val new = write(password)
        onAndroid7()
        assertOpens(new, password, "Lease")
    }

    @Test
    fun `the sample backups in both formats restore on Android 7`() {
        onAndroid7()
        for (name in listOf("sample-v1.scanpro", "sample-v2.scanpro")) {
            val copy = File(tmp.root, "copy-$name").also { File("src/test/resources/backup/$name").copyTo(it) } // restore deletes its input
            assertOpens(copy, "fixture password", "Fixture")
        }
    }
}
