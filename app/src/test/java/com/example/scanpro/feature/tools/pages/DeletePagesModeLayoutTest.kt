package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.feature.tools.DELETE_PAGES_ID
import com.example.scanpro.feature.tools.organiserModeFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * NEXT2-delete-mode: the Delete pages tile opens the organiser in a mode of its own, titled "Delete pages", whose
 * action says how many pages will go, and where a tapped page is shown as removed. Rendered at phone size with the
 * organiser's real bar and page card (PdfRenderer does not run here, so the whole sheet cannot open a PDF).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class DeletePagesModeLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun deletePagesTileOpensItsOwnModeUnderItsTileName() {
        val mode = organiserModeFor(DELETE_PAGES_ID)
        assertEquals("delete", mode)
        assertEquals(R.string.tools_card_delete_pages, organizerTitleRes(mode!!))
        assertEquals(R.string.tools_card_organize, organizerTitleRes("organize"))
    }

    @Test
    fun barShowsDeletePagesTitleAndACountedDeleteActionThatFits() {
        var saved = 0
        rule.setContent {
            MaterialTheme {
                OrganizerTopBar(
                    title = stringResource(organizerTitleRes("delete")),
                    onClose = {},
                    canUndo = true,
                    onUndo = {},
                    menuEnabled = true,
                    menuOpen = false,
                    onMenuOpenChange = {},
                    menu = {},
                    saveLabel = pluralStringResource(R.plurals.tools_delete_pages_action, 2, 2),
                    saveEnabled = true,
                    onSave = { saved++ }
                )
            }
        }
        rule.onNodeWithText("Delete pages").assertIsDisplayed()
        val action = rule.onNode(hasText("Delete 2 pages") and hasClickAction())
        // The button is drawn 36dp high in the bar; its touch area is the 48dp minimum.
        action.assertIsDisplayed().assertTouchHeightIsEqualTo(48.dp)
        val bounds = action.getUnclippedBoundsInRoot()
        assertTrue("action ends inside the 360dp screen: ${bounds.right}", bounds.right <= 360.dp)
        assertTrue("action is a button, not a stretched slot: ${bounds.bottom - bounds.top}", bounds.bottom - bounds.top <= 64.dp)
        action.performClick()
        assertEquals(1, saved)
    }

    @Test
    fun aPageMarkedInDeleteModeShowsAsRemoved() {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(170.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 1, selected = false),
                        position = 2,
                        thumbnail = null,
                        mode = "delete",
                        isDragging = false,
                        onClick = {},
                        onPreview = {},
                        onMore = {}
                    )
                }
            }
        }
        rule.onNodeWithText("Removed").assertIsDisplayed()
    }

    private fun cardNode(selected: Boolean, mode: String, onClick: () -> Unit = {}): androidx.compose.ui.test.SemanticsNodeInteraction {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(170.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 2, selected = selected),
                        position = 3, thumbnail = null, mode = mode, isDragging = false,
                        onClick = onClick, onPreview = {}, onMore = {}
                    )
                }
            }
        }
        return rule.onNode(SemanticsMatcher("page card") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Page 3") } == true })
    }

    @Test
    fun deletePageCardIsACheckboxCheckedWhenMarkedForDeletion() {
        var taps = 0
        val marked = cardNode(selected = false, mode = "delete") { taps++ }
        marked.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        marked.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        marked.performClick()
        assertEquals(1, taps)
    }

    @Test
    fun deletePageCardKeptPageIsNotChecked() {
        val kept = cardNode(selected = true, mode = "delete")
        kept.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        kept.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
    }

    @Test
    fun organiseCardStaysAButton() {
        val card = cardNode(selected = true, mode = "organize")
        card.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    private fun stateOf(n: androidx.compose.ui.test.SemanticsNodeInteraction) =
        n.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun removedIsTheCardsStateDescriptionNotPartOfItsName() {
        val removed = cardNode(selected = false, mode = "organize")
        assertEquals("Removed", stateOf(removed))
        assertEquals(listOf("Page 3"), removed.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun keptUnturnedPageHasNoStateDescription() {
        assertEquals(null, stateOf(cardNode(selected = true, mode = "organize")))
    }

    @Test
    fun aTurnedPageAnnouncesItsRotationAsState() {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(170.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 2, selected = true, rotation = 90),
                        position = 3, thumbnail = null, mode = "rotate", isDragging = false,
                        onClick = {}, onPreview = {}, onMore = {}
                    )
                }
            }
        }
        val card = rule.onNode(SemanticsMatcher("page card") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Page 3") } == true })
        assertEquals("Turned 90 degrees", stateOf(card))
    }
}
