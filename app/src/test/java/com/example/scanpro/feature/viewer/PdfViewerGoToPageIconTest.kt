package com.example.scanpro.feature.viewer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The viewer's overflow "Go to page" item must not reuse the magnifier the top bar's Search button shows: two identical
 * icons meaning "find text" and "jump to a page" confuse a first-time user. Read from source because Robolectric's
 * PdfRenderer reports one page, so the item (shown only for 2+ pages) never renders in a UI test.
 */
class PdfViewerGoToPageIconTest {
    @Test
    fun goToPageItemDoesNotUseTheSearchIcon() {
        val source = File("src/main/java/com/example/scanpro/feature/viewer/PdfViewerScreen.kt").readText()
        val start = source.indexOf("R.string.viewer_go_to_page")
        assertTrue("Go to page menu item not found", start >= 0)
        val item = source.substring(start, source.indexOf("leadingIcon", start).let { source.indexOf('\n', it) })
        assertFalse("Go to page shares the Search magnifier: $item", item.contains("Icons.Default.Search"))
        assertTrue("Go to page should show a numbered-list icon: $item", item.contains("FormatListNumbered"))
    }
}
