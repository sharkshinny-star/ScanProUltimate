package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.intelligence.LanguagePackUse
import com.example.scanpro.intelligence.TranslationSession
import com.example.scanpro.intelligence.Translator
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings > Translation languages (owner's request, 2026-12-27): see the downloaded packs, delete one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class LanguagePacksPageTest {
    @get:Rule val rule = createComposeRule()

    private class Packs(vararg tags: String, val refuses: Boolean = false) : Translator {
        val there = tags.toMutableList()
        override suspend fun open(sample: String, targetTag: String, onDownload: (percent: Int?) -> Unit): TranslationSession = error("not here")
        override suspend fun packs() = there.toList()
        override suspend fun deletePack(tag: String) { if (refuses) error("no") else there -= tag }
    }

    private fun text(id: Int, vararg args: Any) = ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    private fun show(translator: Translator?) {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { LanguagePacksPage { translator } } }
        rule.waitForIdle()
    }

    @Test fun aPackIsDeletedAfterAskingAndTheOthersStay() {
        val packs = Packs("ta", "hi")
        val asked = TranslationDownloadPrefs(ApplicationProvider.getApplicationContext())
        asked.approve("hi")
        asked.approve("ta")
        show(packs)
        rule.onNodeWithText("Hindi").assertExists()
        rule.onNodeWithText("Tamil").assertExists()
        rule.onNodeWithTag("pack-delete-hi").performClick()
        rule.onNodeWithText(text(R.string.packs_ask_title, "Hindi")).assertExists()
        rule.onNodeWithText(text(R.string.common_cancel)).performClick()
        assertEquals("Cancel deletes nothing", listOf("ta", "hi"), packs.there)
        rule.onNodeWithTag("pack-delete-hi").performClick()
        rule.onNodeWithTag("pack-delete-confirm").performClick()
        rule.waitForIdle()
        assertEquals(listOf("ta"), packs.there)
        rule.onAllNodesWithTag("pack-hi").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onNodeWithTag("pack-ta").assertExists()
        assertFalse("the next Hindi translation asks before it downloads", asked.isApproved("hi"))
        assertTrue(asked.isApproved("ta"))
    }

    @Test fun aPackInUseCannotBeDeleted() {
        show(Packs("hi"))
        val use = LanguagePackUse.begin()
        try {
            rule.waitForIdle()
            rule.onNodeWithTag("pack-delete-hi").assertIsNotEnabled()
            rule.onNodeWithText(text(R.string.packs_in_use)).assertExists()
        } finally {
            use.close()
        }
        rule.waitForIdle()
        rule.onNodeWithTag("pack-delete-hi").assertIsEnabled()
    }

    @Test fun aRefusalIsSaidAndThePackStaysListed() {
        show(Packs("hi", refuses = true))
        rule.onNodeWithTag("pack-delete-hi").performClick()
        rule.onNodeWithTag("pack-delete-confirm").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.packs_failed)).assertExists()
        rule.onNodeWithTag("pack-hi").assertExists()
    }

    @Test fun withoutTheTranslationPartOrPacksThePageSaysSo() {
        show(null)
        rule.onNodeWithText(text(R.string.packs_none_title)).assertExists()
    }

    private fun fits() {
        show(Packs("ta", "ml"))
        val picture = java.io.File("build/screenshots/settings-language-packs-${ApplicationProvider.getApplicationContext<Application>().resources.configuration.run { "${locales[0].language}-$fontScale" }}.png")
        picture.parentFile?.mkdirs()
        picture.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        for (tag in listOf("ta", "ml")) {
            val row = rule.onNodeWithTag("pack-$tag").getUnclippedBoundsInRoot()
            val delete = rule.onNodeWithTag("pack-delete-$tag", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$tag row $row inside 360 dp", row.left >= 0.dp && row.right <= 360.5.dp && row.height <= 260.dp)
            assertTrue("$tag delete $delete is 48 dp and inside its row", delete.width in 47.5.dp..48.5.dp && delete.height in 47.5.dp..48.5.dp && delete.right <= row.right)
        }
    }

    @Test fun fitsAt360dp() = fits()
    @Test @Config(fontScale = 2f) fun fitsWithDoubleText() = fits()
    @Test @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi", fontScale = 2f) fun fitsInTamilWithDoubleText() = fits()
}
