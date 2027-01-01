package com.example.scanpro.a11y

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.feature.tools.BatchDialog
import com.example.scanpro.feature.tools.PasswordDialog
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.redact.CropPdfDialog
import com.example.scanpro.feature.tools.redact.RedactDialog
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.convert.PdfAExportPage
import com.example.scanpro.feature.tools.convert.SanitisePdfContent
import com.example.scanpro.feature.tools.convert.SanitiseScan
import com.example.scanpro.imaging.PdfSanitiseTools
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R132: five of the most used tool screens (Merge, Images to PDF, Remove hidden data, PDF/A, Batch) in light and dark,
 * scanned by [A11yChecks]: every control named, 48 dp targets, a heading on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class A11yToolsTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun check(name: String, content: @Composable () -> Unit) {
        val dark = androidx.compose.runtime.mutableStateOf(false)
        val big = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            ScanProTheme(themeMode = if (dark.value) ThemeMode.DARK else ThemeMode.LIGHT) {
                // 200% text (OEM row 7, F545): the largest size, applied linearly, which is harsher than Android 14's
                // non-linear scaling of large text.
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, if (big.value) 2f else density.fontScale),
                    content = content
                )
            }
        }
        for (isBig in listOf(false, true)) for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark.value = isDark; big.value = isBig }
            rule.waitForIdle()
            val found = A11yChecks.findings(rule, requireHeading = true, checkText = isBig)
            val tag = "${if (isDark) "dark" else "light"}${if (isBig) "-200" else ""}"
            File(File("build/a11y").apply { mkdirs() }, "tool-$name-$tag.txt").writeText(found.joinToString("\n"))
            val fresh = found.filterNot { A11yBaseline.allows(name, it) }
            assertTrue("$name ($tag) has ${fresh.size} findings:\n" + fresh.joinToString("\n"), fresh.isEmpty())
        }
    }

    private fun pdf(name: String): Uri {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, name)
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    @Test fun merge() = check("merge") {
        MergeEditor(initialUris = listOf(pdf("a11y_a.pdf"), pdf("a11y_b.pdf")), displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> })
    }

    @Test fun imagesToPdf() {
        val file = File(context.cacheDir, "a11y_pic.jpg")
        file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        check("images-to-pdf") {
            ImagesToPdfEditor(initialUris = listOf(Uri.fromFile(file)), displayName = { "a11y_pic.jpg" }, onDismiss = {}, onConfirm = {})
        }
    }

    @Test fun removeHiddenData() = check("sanitise") {
        val findings = PdfSanitiseTools.Findings(
            counts = mapOf(PdfSanitiseTools.Category.METADATA to 3, PdfSanitiseTools.Category.COMMENTS to 2),
            earlierVersions = 0, pageCount = 4
        )
        SanitisePdfContent(Uri.parse("file:///nowhere/report.pdf"), SanitiseScan.Found(findings), onDismiss = {}, onConfirm = {})
    }

    @Test fun pdfA() = check("pdfa") { PdfAExportPage(fileName = "Minutes 2026.pdf", onDismiss = {}, onConfirm = {}) }

    @Test fun batch() = check("batch") {
        BatchDialog(fileNames = listOf("Invoice March", "Invoice April", "Receipt"), onDismiss = {}, onConfirm = { _, _ -> })
    }

    // F571 follow-up (R277): the PDF tool dialogs, scanned like the full-screen tools (labels, 48 dp targets, a heading).
    @Test fun protectPasswordDialog() = check("dialog-protect") {
        PasswordDialog(isProtect = true, onDismiss = {}, onConfirm = {})
    }

    @Test fun unlockPasswordDialog() = check("dialog-unlock") {
        PasswordDialog(isProtect = false, initialError = "Wrong password", fileUri = pdf("a11y_locked.pdf"), onDismiss = {}, onConfirm = {})
    }

    @Test fun compressDialog() = check("dialog-compress") {
        CompressPdfDialog(context = context, uri = pdf("a11y_compress.pdf"), onDismiss = {}, onConfirm = { _, _ -> })
    }

    @Test fun cropDialog() = check("dialog-crop") {
        CropPdfDialog(uri = pdf("a11y_crop.pdf"), onDismiss = {}, onConfirm = {}, onConfirmPlan = {})
    }

    @Test fun redactDialog() = check("dialog-redact") {
        RedactDialog(uri = pdf("a11y_redact.pdf"), onDismiss = {}, onConfirm = { _, _, _, _ -> })
    }
}
