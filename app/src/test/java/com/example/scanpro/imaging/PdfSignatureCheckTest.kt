package com.example.scanpro.imaging

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfSignatureCheck.Integrity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date

/**
 * P3-4 (F537): the signature check says "intact" only for an untouched signed file. Every sample is signed here with a
 * throwaway test key (no real Aadhaar or other real signed file is used).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfSignatureCheckTest {
    @get:Rule val folder = TemporaryFolder()
    private val bc = BouncyCastleProvider()

    @Before fun setUp() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val cert: X509Certificate = run {
        val now = Date()
        val holder = JcaX509v3CertificateBuilder(X500Name("CN=Test Signer, O=ScanPro tests"), BigInteger.ONE, now,
            Date(now.time + 86_400_000L), X500Name("CN=Test Signer, O=ScanPro tests"), keys.public)
            .build(JcaContentSignerBuilder("SHA256withRSA").setProvider(bc).build(keys.private))
        org.bouncycastle.cert.jcajce.JcaX509CertificateConverter().setProvider(bc).getCertificate(holder)
    }

    private fun unsigned(name: String = "plain.pdf"): File = File(folder.root, name).also { out ->
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(out) }
    }

    /** [source] signed once with the test key into a new file (an incremental save, as signing tools do). */
    private fun signed(source: File, name: String): File {
        val out = File(folder.root, name)
        PDDocument.load(source).use { doc ->
            val sig = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                this.name = "Test Signer"
                signDate = Calendar.getInstance()
            }
            doc.addSignature(sig, SignatureInterface { content ->
                val gen = CMSSignedDataGenerator()
                gen.addSignerInfoGenerator(JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().setProvider(bc).build())
                    .build(JcaContentSignerBuilder("SHA256withRSA").setProvider(bc).build(keys.private), cert))
                gen.addCertificates(JcaCertStore(listOf(cert)))
                gen.generate(CMSProcessableByteArray(content.readBytes()), false).encoded
            })
            FileOutputStream(out).use { doc.saveIncremental(it) }
        }
        return out
    }

    @Test
    fun anUnsignedPdfHasNoSignatures() {
        assertTrue(PdfSignatureCheck.check(unsigned()).isEmpty())
    }

    @Test
    fun anUntouchedSignedPdfIsIntactWithItsSignerAndDate() {
        val result = PdfSignatureCheck.check(signed(unsigned(), "signed.pdf")).single()
        assertEquals(Integrity.INTACT, result.integrity)
        assertEquals("Test Signer", result.signer)
        assertTrue(result.signedAt != null)
    }

    @Test
    fun oneChangedByteInTheSignedPartBreaksIt() {
        val file = signed(unsigned(), "signed.pdf")
        val bytes = file.readBytes()
        // The header's version digit is inside the first signed range and the file still opens: "%PDF-1.x" -> "%PDF-1.9".
        assertEquals("%PDF-1.", String(bytes, 0, 7, Charsets.ISO_8859_1))
        bytes[7] = '9'.code.toByte()
        val tampered = File(folder.root, "tampered.pdf").apply { writeBytes(bytes) }
        assertEquals(Integrity.BROKEN, PdfSignatureCheck.check(tampered).single().integrity)
    }

    @Test
    fun aSaveAfterSigningIsChangedAfterNotIntact() {
        val file = signed(unsigned(), "signed.pdf")
        val later = File(folder.root, "later.pdf")
        PDDocument.load(file).use { doc ->
            doc.documentInformation.title = "Changed after signing"
            doc.documentInformation.cosObject.isNeedToBeUpdated = true
            doc.documentCatalog.cosObject.isNeedToBeUpdated = true
            FileOutputStream(later).use { doc.saveIncremental(it) }
        }
        assertEquals(Integrity.CHANGED_AFTER, PdfSignatureCheck.check(later).single().integrity)
    }

    @Test
    fun aSignatureFromAnotherKeyIsBroken() {
        val file = signed(unsigned(), "signed.pdf")
        val text = String(file.readBytes(), Charsets.ISO_8859_1)
        // Swap the certificate's public key for another one: the signature no longer verifies under it.
        val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public.encoded
        val mine = keys.public.encoded
        fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
        val at = text.indexOf(hex(mine), ignoreCase = true)
        assertTrue("the test key is in the signature slot as hex", at >= 0)
        val swapped = text.substring(0, at) + hex(other) + text.substring(at + hex(mine).length)
        val bad = File(folder.root, "bad.pdf").apply { writeBytes(swapped.toByteArray(Charsets.ISO_8859_1)) }
        assertEquals(Integrity.BROKEN, PdfSignatureCheck.check(bad).single().integrity)
    }

    @Test
    fun malformedByteRangesAndSlotsAreRefused() {
        assertTrue(!PdfSignatureCheck.rangeIsSane(intArrayOf(0, 10, 5, 5), 100))
        assertTrue(!PdfSignatureCheck.rangeIsSane(intArrayOf(1, 10, 20, 5), 100))
        assertTrue(!PdfSignatureCheck.rangeIsSane(intArrayOf(0, 10, 20, 90), 100))
        assertTrue(PdfSignatureCheck.rangeIsSane(intArrayOf(0, 10, 20, 80), 100))
        assertEquals(null, PdfSignatureCheck.decodeSlot("<zz>".toByteArray()))
        assertEquals(null, PdfSignatureCheck.decodeSlot("abc".toByteArray()))
    }

    @Test
    fun theSaveCheckTellsSignedUnsignedAndPasswordProtectedApart() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val plain = unsigned()
        assertEquals(SignatureState.NOT_SIGNED, signatureState(context, android.net.Uri.fromFile(plain)))
        assertEquals(SignatureState.SIGNED, signatureState(context, android.net.Uri.fromFile(signed(plain, "signed.pdf"))))
        // m-c: a PDF that needs a password can't be checked: it might be signed, and Save says so.
        val locked = File(folder.root, "locked.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.protect(com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner", "user", com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission()).apply { encryptionKeyLength = 128 })
            doc.save(locked)
        }
        assertEquals(SignatureState.UNKNOWN, signatureState(context, android.net.Uri.fromFile(locked)))
    }

    @Test
    fun aSlowCheckGivesTheConservativeAnswerInTime() = kotlinx.coroutines.runBlocking {
        val started = System.nanoTime()
        val answer = answerWithin(200L, SignatureState.UNKNOWN) { Thread.sleep(5_000); SignatureState.NOT_SIGNED }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(SignatureState.UNKNOWN, answer)
        assertTrue("answered after $tookMs ms", tookMs < 2_000)
        assertEquals(SignatureState.SIGNED, answerWithin(2_000L, SignatureState.UNKNOWN) { SignatureState.SIGNED })
        assertEquals(SignatureState.UNKNOWN, answerWithin(2_000L, SignatureState.UNKNOWN) { error("unreadable") })
        assertEquals(5_000L, SIGNATURE_CHECK_TIMEOUT_MS)
    }
}
