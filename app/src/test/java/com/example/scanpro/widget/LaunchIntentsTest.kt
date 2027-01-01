package com.example.scanpro.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F885: a tap on the widget, the tile or a shortcut goes to the app that is open. With CLEAR_TOP alone Android closed it and
 * started a new one, which stopped a running tool and dropped pen marks and open edits.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class) // The launcher picks among the widget's sizes from Android 12 on.
class LaunchIntentsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val goesToTheOpenApp = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

    private fun Intent.check(what: String, action: String) {
        assertEquals(what, action, this.action)
        assertEquals(what, MainActivity::class.java.name, component?.className)
        assertEquals(what, goesToTheOpenApp, flags and goesToTheOpenApp)
    }

    @Test fun everyButtonOfTheWidget() {
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val view = widgets.getViewFor(widgets.createWidget(ScanWidgetProvider::class.java, R.layout.widget_scan))
        val buttons = listOf(
            R.id.widget_scan to MainActivity.ACTION_SCAN_NOW, R.id.widget_id_card to MainActivity.ACTION_SCAN_NOW,
            R.id.widget_import to MainActivity.ACTION_IMPORT_IMAGES, R.id.widget_tools to MainActivity.ACTION_OPEN_TOOLS
        )
        for ((id, action) in buttons) {
            val name = app.resources.getResourceEntryName(id)
            assertTrue(name, view.findViewById<View>(id).performClick())
            val sent = shadowOf(app).nextStartedActivity
            sent.check(name, action)
            assertEquals(name, ScanMode.ID_CARD.name.takeIf { id == R.id.widget_id_card }, sent.getStringExtra(MainActivity.EXTRA_SCAN_MODE))
        }
    }

    @Test fun theShortcutAndWhatTheTileSends() {
        MainActivity.homeScanShortcut(app).intent.check("the icon on the home screen", MainActivity.ACTION_SCAN_NOW)
        MainActivity.launchIntent(app, MainActivity.ACTION_SCAN_NOW).check("the tile", MainActivity.ACTION_SCAN_NOW)
    }
}
