package com.example.scanpro.intelligence

import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BusinessCardParserTest {
    @Test
    fun `reads a typical card`() {
        val card = BusinessCardParser.parse(
            """
            Northwind Technologies Pvt Ltd
            Priya Sharma
            Senior Product Manager
            Mob: +91 98450 12345
            Tel: 080-4123 4567
            priya.sharma@northwind.in
            www.northwind.in
            4th Floor, Prestige Tower, MG Road
            Bengaluru 560001
            """.trimIndent()
        )
        assertEquals("Priya Sharma", card.name)
        assertEquals("Senior Product Manager", card.jobTitle)
        assertEquals("Northwind Technologies Pvt Ltd", card.company)
        assertEquals(listOf("+91 98450 12345", "080-4123 4567"), card.phones)
        assertEquals(listOf("priya.sharma@northwind.in"), card.emails)
        assertEquals("www.northwind.in", card.website)
        assertEquals("4th Floor, Prestige Tower, MG Road, Bengaluru 560001", card.address)
        assertTrue(card.isUseful)
    }

    @Test
    fun `company falls back to the website host without its scheme`() {
        val card = BusinessCardParser.parse("John Carter\nFounder\nhttps://www.acme.com\n+1 415 555 0134")
        assertEquals("https://www.acme.com", card.website)
        assertEquals("Acme", card.company)
    }

    @Test
    fun `company falls back to the email domain`() {
        val card = BusinessCardParser.parse("John Carter\nFounder\njohn@acmecorp.com\n+1 415 555 0134")
        assertEquals("John Carter", card.name)
        assertEquals("Founder", card.jobTitle)
        assertEquals("Acmecorp", card.company)
    }

    @Test
    fun `webmail domains are never used as a company`() {
        val card = BusinessCardParser.parse("Anita Rao\nanita.rao@gmail.com\n98450 12345")
        assertNull(card.company)
        assertEquals("Anita Rao", card.name)
    }

    @Test
    fun `names and titles starting with label letters keep their first letter`() {
        val card = BusinessCardParser.parse("Mark Taylor\nMarketing Manager\nTata Consultancy Services\nM: +44 20 7946 0958\nE: mark@tcs.com")
        assertEquals("Mark Taylor", card.name)
        assertEquals("Marketing Manager", card.jobTitle)
        assertEquals("Tata Consultancy Services", card.company)
        assertEquals(listOf("+44 20 7946 0958"), card.phones)
        val other = BusinessCardParser.parse("Emma Watson\nPhilip Wong\nTel 080 4123 4567")
        assertEquals("Emma Watson", other.name)
        assertEquals(listOf("080 4123 4567"), other.phones)
    }

    @Test
    fun `text with no contact details is not useful`() {
        assertFalse(BusinessCardParser.parse("meeting notes\nbuy milk").isUseful)
    }

    @Test
    fun `a product name that reads like a person's name is not a card`() {
        // "MacBook Air" is two capitalised words, so it parses as a name; with no phone or email it must not offer Add to contacts.
        assertFalse(BusinessCardParser.parse("MacBook Air").isUseful)
        assertFalse(BusinessCardParser.parse("Magic Keyboard\nSpace Grey").isUseful)
    }

    @Test
    fun `dates and prices are not phone numbers`() {
        val receipt = "BLUE BOTTLE COFFEE\nLatte 4.50\nTotal $8.37 03/10/2026\n10.00 20.00 30.00\nPaid 2026-10-08"
        assertEquals(emptyList<String>(), BusinessCardParser.parse(receipt).phones)
        assertFalse(BusinessCardParser.parse(receipt).isUseful)
        // Phone numbers written with dots or slashes still count.
        assertEquals(listOf("555.123.4567"), BusinessCardParser.parse("Call 555.123.4567").phones)
        assertEquals(listOf("089/1234567"), BusinessCardParser.parse("Tel 089/1234567").phones)
    }

    @Test
    fun `the document engine does not list dates as phone numbers`() {
        val insights = DocumentIntelligenceEngine.analyze("Invoice 12\nDate 12-03-2024\nDue 2026-10-08\nCall +91 98450 12345")
        assertEquals(listOf("+91 98450 12345"), insights.phoneNumbers)
    }

    /** OCR of an income certificate on a guilloche background, read with errors (phone test, 2026-12-17). */
    private val garbledCertificate = """
        G0VERNMENT 0F UTTAR PRADESH
        lNCOME CERTlFlCATE
        Certiflcate No. 2O26 4471 0093 21
        Applicant Narne : Rarnesh Kurnar S/o Late Shri M0han Lal
        Address : Vil1age Rampur, Tehsil Sadar, Distr1ct Agra 282001
        Annual lncome from all s0urces Rs 84,000 (Eighty F0ur Th0usand)
        Th1s certlficate is val1d for 0ne year fr0m the date of issue.
        Ver1fy at edistrict.up.gov.in  Helpline 1800 180 5145
        Date of lssue 14/12/2026   Tahsildar Sadar Agra
        ~~ ;: '' .. ,, ##
    """.trimIndent()

    @Test
    fun `a full-page certificate read with errors is never a business card`() {
        val card = BusinessCardParser.parse(garbledCertificate)
        // Its numbers can still look like a phone and its website like a card's...
        assertTrue("phones ${card.phones}", card.isUseful)
        // ...but an A4 page (1.41), or a page whose shape could not be read, is not a card.
        assertFalse(BusinessCardParser.isCardScan(card, garbledCertificate, 1, BusinessCardParser.aspectOf(1240, 1754), ScanMode.DOCUMENT))
        assertFalse(BusinessCardParser.isCardScan(card, garbledCertificate, 1, null, ScanMode.DOCUMENT))
        // Nor would it be on a card-shaped crop: one number and a government website, and no email.
        assertFalse(BusinessCardParser.isCardScan(BusinessCardParser.parse(garbledCertificate.lines().take(4).joinToString("\n")), garbledCertificate.lines().take(4).joinToString("\n"), 1, 1.6f, ScanMode.DOCUMENT))
        assertTrue(DocumentIntelligenceEngine.analyze(garbledCertificate).kind != DocumentKind.BUSINESS_CARD)
    }

    private val realCard = "Priya Sharma\nSenior Product Manager\nNorthwind Technologies Pvt Ltd\nMob: +91 98450 12345\npriya.sharma@northwind.in\nwww.northwind.in"

    @Test
    fun `a card-shaped scan with a phone and an email is a business card`() {
        val card = BusinessCardParser.parse(realCard)
        assertTrue(BusinessCardParser.isCardScan(card, realCard, 1, BusinessCardParser.aspectOf(1004, 650), ScanMode.DOCUMENT))
        assertTrue("turned sideways", BusinessCardParser.isCardScan(card, realCard, 1, BusinessCardParser.aspectOf(650, 1004), ScanMode.DOCUMENT))
        assertTrue("both sides", BusinessCardParser.isCardScan(card, realCard, 2, 1.75f, ScanMode.DOCUMENT))
        assertTrue("ID card mode, whatever the page's shape", BusinessCardParser.isCardScan(card, realCard, 1, 1.41f, ScanMode.ID_CARD))
        assertEquals(DocumentKind.BUSINESS_CARD, DocumentIntelligenceEngine.analyze(realCard).kind)
    }

    @Test
    fun `a card needs two ways to reach someone, little text and few pages`() {
        val phoneOnly = "Priya Sharma\nMob: +91 98450 12345"
        assertFalse(BusinessCardParser.isCardScan(BusinessCardParser.parse(phoneOnly), phoneOnly, 1, 1.6f, ScanMode.DOCUMENT))
        val card = BusinessCardParser.parse(realCard)
        assertFalse("an A4 page", BusinessCardParser.isCardScan(card, realCard, 1, 1.414f, ScanMode.DOCUMENT))
        assertFalse("a 4:3 photo left uncropped", BusinessCardParser.isCardScan(card, realCard, 1, 1.333f, ScanMode.DOCUMENT))
        assertFalse("three pages", BusinessCardParser.isCardScan(card, realCard, 3, 1.6f, ScanMode.DOCUMENT))
        val long = realCard + "\n" + "Terms of business apply to every order placed.\n".repeat(20)
        assertFalse("a page of text", BusinessCardParser.isCardScan(BusinessCardParser.parse(long), long, 1, 1.6f, ScanMode.DOCUMENT))
        assertEquals(null, BusinessCardParser.aspectOf(0, 650))
    }
}
