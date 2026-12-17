package com.example.scanpro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitCompatNeededTest {
    @Test fun sideloadedUniversalApkSkipsIt() {
        assertFalse(ScanProApplication.needsSplitCompat(null, null))
        assertFalse(ScanProApplication.needsSplitCompat(emptyArray(), "com.google.android.packageinstaller"))
    }

    @Test fun playOrSplitInstallsKeepIt() {
        assertTrue(ScanProApplication.needsSplitCompat(arrayOf("config.en"), null))
        assertTrue(ScanProApplication.needsSplitCompat(null, "com.android.vending"))
    }
}
