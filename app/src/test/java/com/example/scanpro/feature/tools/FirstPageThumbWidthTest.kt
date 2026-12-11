package com.example.scanpro.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstPageThumbWidthTest {
    @Test fun portraitPageKeepsItsShape() = assertEquals(45, firstPageThumbWidth(595, 842, 64))

    @Test fun bannerPageIsCappedAtFourTimesTheHeight() = assertEquals(256, firstPageThumbWidth(14400, 10, 64))

    @Test fun zeroHeightPageDoesNotDivideByZero() = assertEquals(256, firstPageThumbWidth(500, 0, 64))

    @Test fun neverBelowOnePixel() = assertEquals(1, firstPageThumbWidth(0, 842, 64))
}
