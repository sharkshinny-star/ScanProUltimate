package com.example.scanpro.imaging

import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import org.bouncycastle.asn1.ASN1InputStream
import org.bouncycastle.asn1.cms.CMSAttributes
import org.bouncycastle.asn1.cms.Time
import org.bouncycastle.asn1.x500.style.BCStyle
import org.bouncycastle.asn1.x500.style.IETFUtils
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cms.CMSProcessable
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.SignerInformation
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Date

/**
 * P3-4 (F537): does each digital signature in a PDF still match the document? Integrity only, and never more than the
 * file shows (`SECURITY.md` rule 10, `THREAT_MODEL.md` S21):
 * - [Integrity.INTACT]: the signature verifies over the signed bytes, read from the file itself, and those bytes are the
 *   whole file apart from the signature's own slot;
 * - [Integrity.CHANGED_AFTER]: it verifies, but the file was added to after signing (a later save, another signature, or
 *   an edit that can change what is shown: the signed version is intact, the current one is not what was signed);
 * - [Integrity.BROKEN]: it does not verify, or its byte ranges or certificate are wrong;
 * - [Integrity.UNSUPPORTED]: a signature format this check does not read.
 *
 * Whether the signer is who they say (trust in UIDAI or another authority) and whether the certificate was revoked are
 * not checked: the caller shows them as such. Nothing goes online and nothing is stored.
 */
object PdfSignatureCheck {
    enum class Integrity { INTACT, CHANGED_AFTER, BROKEN, UNSUPPORTED }

    /** One signature: who it names (the certificate's common name, else its whole subject), when, and its state. */
    data class Result(val signer: String?, val signedAt: Date?, val integrity: Integrity)

    private val provider by lazy { BouncyCastleProvider() }

    /** Every signature in [file], in the order the document lists them; empty for an unsigned PDF. */
    fun check(file: File, password: String = ""): List<Result> =
        PdfToolsEngine.openPdf(file, password).use { doc ->
            doc.signatureDictionaries.map { sig -> runCatching { checkOne(file, sig) }.getOrElse { error ->
                // Out of memory on a very large signed file is "could not check", not "tampered".
                Result(null, sig.signDate?.time, if (error is OutOfMemoryError) Integrity.UNSUPPORTED else Integrity.BROKEN)
            } }
        }

    private fun checkOne(file: File, sig: PDSignature): Result {
        val fallbackDate = sig.signDate?.time
        val range = sig.byteRange ?: return Result(null, fallbackDate, Integrity.BROKEN)
        val length = file.length()
        if (!rangeIsSane(range, length)) return Result(null, fallbackDate, Integrity.BROKEN)
        // Only the signature's slot is held in memory. The signed bytes (nearly the whole file) are streamed from the
        // file into the digest: holding them ran a phone out of memory on a large signed PDF.
        val slot = RandomAccessFile(file, "r").use { raf ->
            val hole = ByteArray(range[2] - (range[0] + range[1]))
            raf.seek((range[0] + range[1]).toLong()); raf.readFully(hole)
            hole
        }
        val signedContent = object : CMSProcessable {
            override fun write(out: OutputStream) = signedRanges(file, range) { buffer, count -> out.write(buffer, 0, count) }
            override fun getContent(): Any = file
        }
        // The signature as it sits in the file's slot, not as the parsed dictionary says: a later update can redefine the
        // dictionary, never the signed bytes.
        val cms = decodeSlot(slot) ?: return Result(null, fallbackDate, Integrity.BROKEN)
        val subFilter = sig.subFilter
        val data = when (subFilter) {
            PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED.name, PDSignature.SUBFILTER_ETSI_CADES_DETACHED.name ->
                CMSSignedData(signedContent, cms)
            PDSignature.SUBFILTER_ADBE_PKCS7_SHA1.name -> CMSSignedData(cms)
            else -> return Result(null, fallbackDate, Integrity.UNSUPPORTED)
        }
        val signerInfo: SignerInformation = data.signerInfos.signers.singleOrNull() ?: return Result(null, fallbackDate, Integrity.BROKEN)
        @Suppress("UNCHECKED_CAST")
        val cert = data.certificates.getMatches(signerInfo.sid as org.bouncycastle.util.Selector<X509CertificateHolder>).firstOrNull()
            ?: return Result(null, fallbackDate, Integrity.BROKEN)
        val name = signerName(cert)
        val date = signingTime(signerInfo) ?: fallbackDate
        val verified = runCatching {
            signerInfo.verify(JcaSimpleSignerInfoVerifierBuilder().setProvider(provider).build(cert))
        }.getOrDefault(false)
        // adbe.pkcs7.sha1: the signed content is the SHA-1 of the byte ranges, carried inside the signature.
        val contentMatches = if (subFilter == PDSignature.SUBFILTER_ADBE_PKCS7_SHA1.name) {
            val inner = (data.signedContent?.content as? ByteArray)
            val sha1 = MessageDigest.getInstance("SHA-1")
            signedRanges(file, range) { buffer, count -> sha1.update(buffer, 0, count) }
            inner != null && MessageDigest.isEqual(inner, sha1.digest())
        } else true
        val integrity = when {
            !verified || !contentMatches -> Integrity.BROKEN
            range[2].toLong() + range[3] == length -> Integrity.INTACT
            else -> Integrity.CHANGED_AFTER
        }
        return Result(name, date, integrity)
    }

    /** The two signed parts of [file] ([range] is offset, length, offset, length), handed on in 64 KB pieces. */
    private fun signedRanges(file: File, range: IntArray, sink: (ByteArray, Int) -> Unit) {
        RandomAccessFile(file, "r").use { raf ->
            val buffer = ByteArray(64 * 1024)
            for (part in 0..1) {
                raf.seek(range[part * 2].toLong())
                var left = range[part * 2 + 1].toLong()
                while (left > 0) {
                    val count = raf.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (count < 0) throw java.io.EOFException("The signed range ends after the file")
                    sink(buffer, count)
                    left -= count
                }
            }
        }
    }

    /** Starts at 0, two parts in order with the signature's slot between them, all inside the file. */
    internal fun rangeIsSane(range: IntArray, length: Long): Boolean =
        range.size == 4 && range.all { it >= 0 } && range[0] == 0 && range[1] > 0 && range[3] >= 0 &&
            range[2] > range[0] + range[1] && range[2].toLong() + range[3] <= length

    /** The DER signature from the slot's `<hex>` text (the slot is padded with zeros after the signature). */
    internal fun decodeSlot(slot: ByteArray): ByteArray? {
        val text = String(slot, Charsets.US_ASCII).trim()
        if (!text.startsWith("<") || !text.endsWith(">")) return null
        val hex = text.substring(1, text.length - 1).filterNot { it.isWhitespace() }
        if (hex.isEmpty() || hex.length % 2 != 0 || hex.any { Character.digit(it, 16) < 0 }) return null
        val raw = ByteArray(hex.length / 2) { i -> ((Character.digit(hex[2 * i], 16) shl 4) or Character.digit(hex[2 * i + 1], 16)).toByte() }
        // One DER object; the zero padding after it is dropped.
        return runCatching { ASN1InputStream(raw).use { it.readObject()?.encoded } }.getOrNull()
    }

    private fun signerName(cert: X509CertificateHolder): String {
        val cn = cert.subject.getRDNs(BCStyle.CN).firstOrNull()?.first?.value
        return cn?.let { IETFUtils.valueToString(it) } ?: cert.subject.toString()
    }

    private fun signingTime(info: SignerInformation): Date? = runCatching {
        info.signedAttributes?.get(CMSAttributes.signingTime)?.attrValues?.getObjectAt(0)?.let { Time.getInstance(it).date }
    }.getOrNull()

}
