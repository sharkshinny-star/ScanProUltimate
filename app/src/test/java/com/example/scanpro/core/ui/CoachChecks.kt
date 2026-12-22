package com.example.scanpro.core.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.util.ReflectionHelpers

/** The screen, language and text size a test runs at, set before its activity starts (dialogs read the real configuration). */
class ScreenSetup(private val qualifiers: String, private val fontScale: Float) : ExternalResource() {
    override fun before() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
    }

    override fun after() = RuntimeEnvironment.setFontScale(1f)
}

/** Where a tour's card, hole and dim are, checked against the real buttons. Everything is measured on the screen. */
class CoachChecks(private val rule: ComposeTestRule) {
    private val metrics get() = RuntimeEnvironment.getApplication().resources.displayMetrics

    private fun view(node: SemanticsNode): View = (node.root as ViewRootForTest).view

    fun onScreen(node: SemanticsNode, clipped: Boolean = false): Rect {
        val window = windowOnScreen(view(node))
        return if (clipped) node.boundsInWindow.translate(window)
        else Rect(node.positionInWindow + window, androidx.compose.ui.geometry.Size(node.size.width.toFloat(), node.size.height.toFloat()))
    }

    private fun tagged(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
    private fun rect(tag: String) = onScreen(tagged(tag).single())

    fun target(key: String): SemanticsNode =
        rule.onAllNodes(SemanticsMatcher.expectValue(CoachTargetKey, key), useUnmergedTree = true).fetchSemanticsNodes()
            .also { assertEquals("buttons marked $key", 1, it.size) }.single()

    val cardShown: Boolean get() { focusTopWindow(); return tagged("coach-bubble").isNotEmpty() }
    val overlayShown: Boolean get() { focusTopWindow(); return tagged("coach-overlay").isNotEmpty() }

    /** The app's windows, the one in front last. */
    private fun windows(): List<View> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        return ReflectionHelpers.callInstanceMethod<List<View>>(ReflectionHelpers.callStaticMethod<Any>(type, "getInstance"), "getWindowViews").toList()
    }

    private var front: View? = null

    /** Robolectric leaves the focus with the activity when a dialog or sheet opens over it; a phone gives it to the window in front. */
    fun focusTopWindow() {
        val all = windows()
        val top = all.lastOrNull { ((it.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0) and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 } ?: return
        if (top === front) return
        front = top
        all.sortedBy { it === top }.forEach {
            val root = ReflectionHelpers.callInstanceMethod<Any>(it, "getViewRootImpl") ?: return@forEach
            ReflectionHelpers.callInstanceMethod<Unit>(root, "windowFocusChanged", ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, it === top))
        }
        rule.waitForIdle()
    }

    fun next() { rule.onNodeWithTag("coach-next").performClick(); rule.waitForIdle() }

    /** What the card on show says. */
    fun words(): List<String> = tagged("coach-words").single().let(::texts)

    private fun texts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + node.children.flatMap(::texts)

    fun wordsOf(key: String): List<String> = texts(target(key))

    /** The card on show points at the real button [key]: nothing here may ever be loosened to let a tip pass. */
    fun assertPointsAt(key: String) {
        assertTrue("$key: no card", cardShown)
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        val button = target(key)
        val at = onScreen(button)
        val seen = onScreen(button, clipped = true)
        assertTrue("$key: button $at is cut to $seen", seen.width * seen.height >= 0.9f * at.width * at.height)
        assertTrue("$key: button $at is off the $width x $height screen", at.left >= -1 && at.top >= -1 && at.right <= width + 1 && at.bottom <= height + 1)
        val hole = rect("coach-hole")
        // A row that reaches the edge of the screen is lit up to a thin rim there.
        val edge = 4 * metrics.density
        assertTrue("$key: hole $hole does not hold $at", hole.left <= max(at.left, edge) + 1 && hole.top <= max(at.top, edge) + 1 && hole.right >= min(at.right, width - edge) - 1 && hole.bottom >= min(at.bottom, height - edge) - 1)
        assertTrue("$key: hole $hole leaves the screen", hole.left >= 0 && hole.top >= 0 && hole.right <= width && hole.bottom <= height)
        // The lit part is the button as it can be tapped: a 40 dp high button answers over 48 dp.
        val touch = 48 * metrics.density
        val padX = 8 * metrics.density + max(0f, touch - at.width) / 2
        val padY = 8 * metrics.density + max(0f, touch - at.height) / 2
        assertTrue("$key: hole $hole is far bigger than $at", at.left - hole.left <= padX && at.top - hole.top <= padY && hole.right - at.right <= padX && hole.bottom - at.bottom <= padY)
        val dim = rect("coach-dim")
        assertEquals("$key: the dim covers the whole screen", Rect(0f, 0f, width, height), dim)
        val card = rect("coach-bubble")
        assertTrue("$key: card $card leaves the $width x $height screen", card.left >= 0 && card.top >= 0 && card.right <= width && card.bottom <= height)
        assertTrue("$key: card $card covers $at", !card.overlaps(at) && !card.overlaps(hole.deflate(1f)))
        val arrow = rect("coach-arrow")
        val touches = when {
            arrow.top >= hole.bottom - 2 -> abs(arrow.top - hole.bottom) <= 2 && arrow.center.x in hole.left..hole.right && abs(card.top - arrow.bottom) <= 2
            arrow.bottom <= hole.top + 2 -> abs(arrow.bottom - hole.top) <= 2 && arrow.center.x in hole.left..hole.right && abs(card.bottom - arrow.top) <= 2
            arrow.left >= hole.right - 2 -> abs(arrow.left - hole.right) <= 2 && arrow.center.y in hole.top..hole.bottom && abs(card.left - arrow.right) <= 2
            else -> abs(arrow.right - hole.left) <= 2 && arrow.center.y in hole.top..hole.bottom && abs(card.right - arrow.left) <= 2
        }
        assertTrue("$key: arrow $arrow does not join $card to $hole", touches)
        for (tag in listOf("coach-next", "coach-skip")) tagged(tag).firstOrNull()?.let {
            val b = onScreen(it)
            assertTrue("$key: $tag $b is not inside $card", b.left >= card.left && b.right <= card.right && b.top >= card.top && b.bottom <= card.bottom)
            assertTrue("$key: $tag $b is too small to tap", b.height >= 47 * metrics.density)
        }
        val cut = tagged("coach-words").single().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f
        assertEquals("$key: words cut off, in pixels", 0f, cut, 1f)
        val words = onScreen(tagged("coach-words").single())
        assertTrue("$key: no room for the words ($words)", words.height >= 40 * metrics.density)
    }

    /** Whether the hole lies over [key], for a step that may light one of two buttons. */
    fun lights(key: String): Boolean = rule.onAllNodes(SemanticsMatcher.expectValue(CoachTargetKey, key), useUnmergedTree = true).fetchSemanticsNodes()
        .any { rect("coach-hole").contains(onScreen(it).center) }

    /** What is on the screen, for the message of a tour that did not start. */
    fun explain(): String {
        val nodes = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        return nodes.filter { it.config.contains(CoachTargetKey) }.joinToString { "${it.config[CoachTargetKey]} ${onScreen(it)} seen ${onScreen(it, clipped = true)}" } +
            " focus ${windows().map { it.hasWindowFocus() }} text " + nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString(" | ") { it.text }
    }

    /** Every window drawn over each other, as on a phone, when `-Pscanpro.screenshots=true`. */
    fun picture(name: String) {
        if (System.getProperty("scanpro.screenshots") != "true") return
        rule.mainClock.advanceTimeBy(400)
        val out = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val roots = rule.onAllNodes(isRoot())
        val order = windows()
        roots.fetchSemanticsNodes().sortedBy { order.indexOf(view(it).rootView) }.forEach { node ->
            val decor = view(node).rootView
            val at = IntArray(2).also(decor::getLocationOnScreen)
            canvas.save()
            canvas.translate(at[0].toFloat(), at[1].toFloat())
            decor.draw(canvas)
            canvas.restore()
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "tour_$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
