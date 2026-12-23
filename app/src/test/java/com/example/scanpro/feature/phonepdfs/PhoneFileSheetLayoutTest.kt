package com.example.scanpro.feature.phonepdfs

import android.app.Application
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasContentDescription
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.fileSheetRowTag
import com.example.scanpro.feature.library.FileSheetChecks
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ⋮ sheet of a phone file on the real On this phone list at 360 x 640 dp, text scale 1 and 2, English and Tamil: each
 * kind offers only what it can do, and never Delete, Rename or Move (these files belong to the phone).
 */
abstract class PhoneFileSheetLayoutBase {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val sheet = FileSheetChecks(rule)
    private val log = mutableListOf<Pair<String, FileAction>>()

    private fun file(name: String) = PhoneFile(
        Uri.parse("content://media/external/file/${name.hashCode()}"), name, PhoneFiles.kindOf(null, name)!!,
        PhoneFiles.mimeForName(name), 182_000, 1_763_280_000_000L, "Download/WhatsApp/WhatsApp Documents"
    )

    private val expected = linkedMapOf(
        "Rental agreement for the flat in the old town 2026 signed by both sides.pdf" to listOf("open" to FileAction.OPEN, "add" to FileAction.ADD, "share" to FileAction.SHARE),
        "Photo.jpg" to listOf("open" to FileAction.OPEN, "convert" to FileAction.CONVERT, "share" to FileAction.SHARE),
        "Letter.docx" to listOf("convert" to FileAction.CONVERT, "open-with" to FileAction.OPEN_WITH, "share" to FileAction.SHARE),
        "Notes.txt" to listOf("open-with" to FileAction.OPEN_WITH, "share" to FileAction.SHARE)
    )

    private fun show() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PhoneFilesList(
                    state = PhoneFilesState(hasAccess = true, all = expected.keys.map(::file)), onRefresh = {}, onQueryChange = {}, onFilterChange = {},
                    onSortChange = {}, onToggleSelection = {}, onClearSelection = {}, onOpen = {}, onFileAction = { f, a -> log += f.name to a },
                    onSelectionAction = {}, processedCount = null
                )
            }
        }
        rule.waitForIdle()
    }

    private fun more(name: String) {
        val button = app.getString(R.string.phone_pdfs_more, name)
        rule.onNode(hasScrollToNodeAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).performScrollToNode(hasContentDescription(button))
        rule.onNodeWithContentDescription(button).performClick()
        rule.waitForIdle()
    }

    private fun check() {
        show()
        expected.forEach { (name, rows) ->
            more(name)
            sheet.holds(rows.map { it.first })
            sheet.snap("sheet-phone-${name.substringAfterLast('.')}-${app.resources.configuration.fontScale}-${app.resources.configuration.locales[0].language}")
            sheet.back()
            assertFalse("one Back closes the sheet", sheet.isOpen())
        }
        assertEquals(emptyList<Any>(), log)
    }

    @Test fun eachKind() = check()
    @Test @Config(fontScale = 2f) fun eachKindAtTwiceTheTextSize() = check()

    @Test fun rowsRunTheirAction() {
        show()
        expected.forEach { (name, rows) ->
            rows.forEach { (key, action) ->
                more(name)
                rule.onNodeWithTag(fileSheetRowTag(key)).performScrollTo().performClick()
                rule.waitForIdle()
                assertFalse(sheet.isOpen())
                assertEquals(name to action, log.last())
            }
        }
        assertEquals(expected.values.sumOf { it.size }, log.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PhoneFileSheetLayoutTest : PhoneFileSheetLayoutBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class PhoneFileSheetTamilLayoutTest : PhoneFileSheetLayoutBase()
