package com.example.scanpro.scanner

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** After-scan improvements (2026-12-17): Google's cancel message, Add page and Retake through Google, session claims. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AfterScanJourneyTest {
    private fun uris(vararg n: String) = n.map { Uri.parse("file:///$it.jpg") }

    @Test fun cancellingSaysNothingAndAddsNothing() {
        var said = 0
        var imported = false
        handleScannerResult(resultOk = false, pages = uris("a"), noPages = { said++ }, submit = { it() }, import = { imported = true })
        assertEquals("backing out of the scanner is not reported as a problem", 0, said)
        assertFalse("pages of a cancelled scan are never saved", imported)
    }

    @Test fun emptyOkResultSaysTheSameAndPagesAreImported() {
        var said = 0
        handleScannerResult(true, emptyList(), { said++ }, { it() }, { error("nothing to import") })
        assertEquals(1, said)
        var got: List<Uri>? = null
        handleScannerResult(true, uris("a", "b"), { error("pages came") }, { it() }, { got = it })
        assertEquals(uris("a", "b"), got)
    }

    @Test fun addPageAppendsInOrderUpToTheLimit() {
        val pages = listOf("p1", "p2")
        assertEquals(listOf("p1", "p2", "g1", "g2"), applyGoogleReviewResult(pages, GoogleReviewRequest.Append(5), listOf("g1", "g2"), limit = 10))
        assertEquals(listOf("p1", "p2", "g1"), applyGoogleReviewResult(pages, GoogleReviewRequest.Append(1), listOf("g1", "g2"), limit = 3))
        assertEquals(pages, applyGoogleReviewResult(pages, GoogleReviewRequest.Append(1), emptyList<String>(), limit = 3))
    }

    @Test fun retakeReplacesThatPageWithTheFirstReturnedAndNothingElse() {
        val pages = listOf("p1", "p2", "p3")
        assertEquals(listOf("p1", "g1", "p3"), applyGoogleReviewResult(pages, GoogleReviewRequest.Retake(1), listOf("g1", "g2"), limit = 10))
        assertEquals("a position that is gone changes nothing", pages, applyGoogleReviewResult(pages, GoogleReviewRequest.Retake(7), listOf("g1"), limit = 10))
        assertEquals(1, GoogleReviewRequest.Retake(0).pageLimit)
    }

    @Test fun theRequestSurvivesTheActivitySavedState() {
        listOf(GoogleReviewRequest.Append(4), GoogleReviewRequest.Retake(2)).forEach {
            assertEquals(it, GoogleReviewRequest.decode(it.encode()))
        }
        assertNull(GoogleReviewRequest.decode(null))
        assertNull(GoogleReviewRequest.decode("retake:-1"))
        assertNull(GoogleReviewRequest.decode("nonsense"))
    }

    @Test fun onlyAReviewOfGooglePagesReopensGoogle() {
        assertTrue(reviewReopensGoogleScanner(allPagesFromGoogle = true, canAskGoogle = true))
        assertFalse("a camera page was added", reviewReopensGoogleScanner(allPagesFromGoogle = false, canAskGoogle = true))
        assertFalse("camera scan, Add page of a saved document", reviewReopensGoogleScanner(allPagesFromGoogle = true, canAskGoogle = false))
    }

    @Test fun googleOptionsAllowOnePageForRetake() {
        // The options have no getter for the limit: equal limits give equal options, a different one does not.
        assertEquals(compatScannerOptions(1), compatScannerOptions(1))
        org.junit.Assert.assertNotEquals(compatScannerOptions(), compatScannerOptions(1))
        assertEquals(compatScannerOptions(), compatScannerOptions(COMPAT_SCANNER_PAGE_LIMIT))
        assertEquals("a limit above the session's is held to it", compatScannerOptions(), compatScannerOptions(COMPAT_SCANNER_PAGE_LIMIT + 50))
    }

    @Test fun claimsAreCountedPerHolderAndChangeTheFlow() {
        ScanSessionClaims.clearForTests()
        ScanSessionClaims.claim("s", ScanSessionClaims.SCREEN)
        ScanSessionClaims.claim("s", ScanSessionClaims.SCREEN)
        ScanSessionClaims.claim("s", ScanSessionClaims.HAND_OVER)
        assertTrue(ScanSessionClaims.isHeld("s"))
        ScanSessionClaims.release("s", ScanSessionClaims.HAND_OVER)
        assertTrue("a screen turned and composed again still holds it once", ScanSessionClaims.isHeld("s"))
        assertEquals(setOf("s"), ScanSessionClaims.sessions.value)
        ScanSessionClaims.release("s", ScanSessionClaims.SCREEN)
        assertFalse(ScanSessionClaims.isHeld("s"))
        assertTrue(ScanSessionClaims.sessions.value.isEmpty())
    }
}
