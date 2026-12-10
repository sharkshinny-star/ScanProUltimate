package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.BuildConfig
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.OcrScript
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * OEM row 1: on a phone without Google Play services (Huawei, many China-market phones) the Play build's text
 * recognition cannot run. It must fail at once with a message that says why, not with "still downloading" and not
 * by waiting forever (F523).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OcrWithoutPlayServicesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class NoPlayServicesOcr(context: Context) : OcrEngine(context) {
        override fun playServicesReady() = false
    }

    private fun page(): File = File(context.cacheDir, "no-gms-page.jpg").apply {
        outputStream().use { Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }

    @Test
    fun recognitionSaysPlayServicesAreMissing() {
        assumeFalse("a build with the models inside the APK does not need Play services", BuildConfig.BUNDLED_ML)
        for (script in listOf(OcrScript.LATIN, OcrScript.DEVANAGARI)) {
            try {
                runBlocking { NoPlayServicesOcr(context).recognizeDetailed(page(), script) }
                fail("recognition without Play services should fail for $script")
            } catch (error: UserFacingException) {
                assertEquals(R.string.msg_ocr_needs_play_services, error.messageRes)
            }
        }
    }

    @Test
    fun runOcrAgainDoesNotWaitAMinuteForADownloadThatCannotHappen() {
        assumeFalse(BuildConfig.BUNDLED_ML)
        val started = System.nanoTime()
        try {
            runBlocking { NoPlayServicesOcr(context).prepare(OcrScript.LATIN) }
            fail("prepare without Play services should fail")
        } catch (error: UserFacingException) {
            assertEquals(R.string.msg_ocr_needs_play_services, error.messageRes)
        }
        val seconds = (System.nanoTime() - started) / 1e9
        assert(seconds < 5) { "prepare took $seconds s" }
    }
}
