package com.example.scanpro.feature.phonepdfs

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.ToolResultsStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Files on this phone, Folders view: Back ends the selection before it leaves the folder, and going up never keeps hidden files selected. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class PhoneFilesBackTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun file(name: String, folder: String) = PhoneFile(
        Uri.parse("content://media/external/file/${name.hashCode()}"), name, PhoneFiles.kindOf(null, name)!!, PhoneFiles.mimeForName(name), 1_000L, 1_763_280_000_000L, folder
    )
    private val inside = file("Ticket.pdf", "Download/Trips")
    private val above = file("Bill.pdf", "Download")

    /** A view model showing [folder] with [selected] ticked; MediaStore is empty here, so its state is set directly. */
    private fun viewModel(folder: String, selected: PhoneFile): PhonePdfsViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        val vm = PhonePdfsViewModel(app, ToolResultsStore(app))
        @Suppress("UNCHECKED_CAST")
        val state = PhonePdfsViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(vm) as MutableStateFlow<PhoneFilesState>
        state.value = PhoneFilesState(hasAccess = true, all = listOf(inside, above), folderPath = folder, selected = listOf(selected.uri.toString()))
        return vm
    }

    @Test fun goingUpKeepsOnlyFilesStillShownSelected() {
        val vm = viewModel("Download/Trips", inside)
        assertEquals(listOf(inside), vm.state.value.selection)
        vm.folderUp()
        assertEquals("Download", vm.state.value.folderPath)
        assertEquals(emptyList<PhoneFile>(), vm.state.value.selection)
    }

    @Test fun backEndsTheSelectionBeforeItLeavesTheFolder() {
        val vm = viewModel("Download/Trips", inside)
        rule.setContent {
            MaterialTheme { PhoneFilesPane(actions = PhoneFileActions(onOpenPdf = { _, _ -> }, onAddToScanPro = {}, onOpenTools = {}), onNotNow = null, viewModel = vm) }
        }
        rule.waitForIdle()
        fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
        back()
        assertEquals("Download/Trips", vm.state.value.folderPath)
        assertEquals(emptyList<String>(), vm.state.value.selected)
        back()
        assertEquals("Download", vm.state.value.folderPath)
    }
}
