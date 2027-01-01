package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Characterisation of the failure dialog that the Tools screen shows (C3, written before PdfToolsScreen's state moved to
 * PdfToolsUiState): which buttons appear for which callbacks, and that each button reaches exactly its own callback.
 * The screen passes null for a way on it does not offer; Close is always there and is the dialog's dismiss.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ToolFailureDialogPathsTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val calls = mutableListOf<String>()

    private fun show(retry: Boolean, another: Boolean, repair: Boolean) = rule.setContent {
        MaterialTheme {
            ToolFailureDialog(
                message = "It went wrong",
                onRetry = if (retry) ({ calls += "retry" }) else null,
                onChooseAnother = if (another) ({ calls += "another" }) else null,
                onDismiss = { calls += "dismiss" },
                onRepair = if (repair) ({ calls += "repair" }) else null
            )
        }
    }

    private fun text(id: Int) = context.getString(id)

    @Test fun tryAgainReachesRetryOnly() {
        show(retry = true, another = true, repair = true)
        rule.onNodeWithText(text(R.string.tools_failure_try_again)).performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test fun repairReachesRepairOnly() {
        show(retry = true, another = true, repair = true)
        rule.onNodeWithText(text(R.string.tools_failure_repair)).performClick()
        assertEquals(listOf("repair"), calls)
    }

    @Test fun chooseAnotherReachesChooseAnotherOnly() {
        show(retry = true, another = true, repair = false)
        rule.onNodeWithText(text(R.string.tools_failure_choose_another)).performClick()
        assertEquals(listOf("another"), calls)
    }

    @Test fun closeWithRetryOfferedDismisses() {
        show(retry = true, another = false, repair = false)
        rule.onNodeWithText(text(R.string.common_close)).performClick()
        assertEquals(listOf("dismiss"), calls)
    }

    @Test fun withNothingOfferedOnlyCloseShows() {
        show(retry = false, another = false, repair = false)
        rule.onNodeWithText(text(R.string.tools_failure_try_again)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.tools_failure_repair)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.tools_failure_choose_another)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.common_close)).performClick()
        assertEquals(listOf("dismiss"), calls)
    }
}
