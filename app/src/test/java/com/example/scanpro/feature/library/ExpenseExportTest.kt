package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import java.math.BigDecimal
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W8-A: the expense spreadsheet, from receipt texts to the cells of the .xlsx, and the menu entry that starts it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ExpenseExportTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private val today = CalendarDate(2026, 12, 17)
    private val labels = ExpenseExport.Labels("Expenses", "Date", "Merchant", "Total", "Currency", "GSTIN", "Document") { "Total ($it)" }

    private fun doc(title: String, text: String) = ScanDocument(
        id = title, title = title, createdAt = 0, updatedAt = 0, pdfPath = "",
        pages = listOf(ScanPage("p-$title", title, 0, "", "", ocrText = text)), sizeBytes = 1
    )

    private val shri = doc("Shri Sagar bill", "SHRI SAGAR RESTAURANT\nGSTIN: 29AABCT1332L1ZA\nDate: 14/11/2026\nGrand Total ₹ 945.00")
    private val tesco = doc("Tesco lunch", "TESCO EXPRESS\n12/12/2026 14:35\nTOTAL TO PAY £5.45")
    private val chai = doc("Chai & co", "Chai & Co\nDate: 02/12/2026\nTotal Rs. 1,250.50")
    private val blank = doc("Unread scan", "")

    @Test
    fun `one row per document, oldest first, undated last`() {
        val rows = ExpenseExport.rows(listOf(tesco, blank, shri, chai), today)
        assertEquals(listOf("Shri Sagar bill", "Chai & co", "Tesco lunch", "Unread scan"), rows.map { it.documentName })
        val shriRow = rows[0]
        assertEquals("Shri Sagar Restaurant", shriRow.merchant)
        assertEquals(BigDecimal("945.00"), shriRow.total)
        assertEquals("INR", shriRow.currency)
        assertEquals("29AABCT1332L1ZA", shriRow.gstin)
        assertNull("a scan with no text keeps its row but invents nothing", rows[3].total)
    }

    @Test
    fun `the sheet has the six columns, numbers as numbers, and a total per currency under a blank row`() {
        val sheet = ExpenseExport.sheet(ExpenseExport.rows(listOf(shri, tesco, chai), today), labels)
        assertEquals(listOf("Date", "Merchant", "Total", "Currency", "GSTIN", "Document"), sheet.rows[0])
        assertEquals(listOf("2026-11-14", "Shri Sagar Restaurant", "945.00", "INR", "29AABCT1332L1ZA", "Shri Sagar bill"), sheet.rows[1])
        assertEquals(listOf("2026-12-02", "Chai & Co", "1250.50", "INR", "", "Chai & co"), sheet.rows[2])
        assertEquals(emptyList<String>(), sheet.rows[4])
        val totals = sheet.rows.drop(5)
        assertTrue(totals.any { it[1] == "Total (INR)" && it[2] == "2195.50" && it[3] == "INR" })
        assertTrue(totals.any { it[1] == "Total (GBP)" && it[2] == "5.45" })
    }

    @Test
    fun `the file is a real xlsx whose first sheet holds the rows`() {
        val file = temp.newFile("expenses.xlsx")
        val withTotal = ExpenseExport.write(listOf(shri, tesco, blank), labels, file, today)
        assertEquals(2, withTotal)
        ZipFile(file).use { zip ->
            val sheet = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
            assertTrue(sheet.contains("Shri Sagar Restaurant"))
            assertTrue("totals are numeric cells", sheet.contains("<v>945.00</v>"))
            assertTrue(sheet.contains("29AABCT1332L1ZA"))
            assertTrue(sheet.contains("Unread scan"))
            val workbook = zip.getInputStream(zip.getEntry("xl/workbook.xml")).bufferedReader().readText()
            assertTrue(workbook.contains("name=\"Expenses\""))
        }
    }

    @Test
    fun `text starting with an equals sign is stored as text, not as a formula`() {
        val sheet = ExpenseExport.sheet(ExpenseExport.rows(listOf(doc("=HYPERLINK(1)", "Shop\nTotal £2.00")), today), labels)
        val xml = com.example.scanpro.imaging.XlsxExporter.sheetXml(sheet.rows)
        assertTrue(xml.contains("t=\"inlineStr\"") && !xml.contains("<f>"))
    }

    @Test
    fun `the file name is one per day`() {
        assertEquals("Expenses 2026-12-17.xlsx", ExpenseExport.fileName(java.util.GregorianCalendar(2026, 11, 17, 12, 0).timeInMillis))
    }

    @Test
    fun `the menu entry starts the export for the selected ids, closes the caller's menu, and is off with nothing selected`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val loaded = java.util.concurrent.CopyOnWriteArrayList<String>()
        var closed = 0
        var ids by mutableStateOf(setOf("a", "b"))
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val exporter = rememberExpenseExporter { id -> loaded += id; null }
                DropdownMenu(expanded = true, onDismissRequest = {}) {
                    ExportExpensesMenuItem(exporter, ids, onClick = { closed++ })
                    Text("anchor")
                }
            }
        }
        val label = app.getString(R.string.r4_exp_menu)
        compose.onNodeWithText(label).assertIsEnabled().performClick()
        compose.waitUntil(5_000) { loaded.size == 2 }
        assertEquals(1, closed)
        assertEquals(setOf("a", "b"), loaded.toSet())
        ids = emptySet()
        compose.waitForIdle()
        compose.onNodeWithText(label).assertIsNotEnabled()
    }
}
