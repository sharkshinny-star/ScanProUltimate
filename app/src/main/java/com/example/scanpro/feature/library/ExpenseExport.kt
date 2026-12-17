package com.example.scanpro.feature.library

import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.imaging.XlsxExporter
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.intelligence.ReceiptParser
import com.example.scanpro.model.ScanDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal

/**
 * W8-A: "Export expenses" for the receipts picked in the library. Each document's text is read by [ReceiptParser] and
 * becomes one spreadsheet row (date, merchant, total, currency, GSTIN, document name); totals per currency follow
 * under a blank row. Everything stays on the phone: the file is written to the app's cache and handed to the share sheet.
 * A document the parser can read nothing from still gets a row (its name only), so nothing picked disappears silently.
 */
object ExpenseExport {
    data class Row(
        val date: CalendarDate?,
        val merchant: String?,
        val total: BigDecimal?,
        val currency: String?,
        val gstin: String?,
        val documentName: String
    )

    /** The words on the sheet, from string resources so they follow the phone's language. */
    data class Labels(
        val sheetName: String,
        val date: String,
        val merchant: String,
        val total: String,
        val currency: String,
        val gstin: String,
        val document: String,
        val totalFor: (String) -> String
    ) {
        companion object {
            fun from(context: Context) = Labels(
                sheetName = context.getString(R.string.r4_exp_sheet_name),
                date = context.getString(R.string.r4_exp_col_date),
                merchant = context.getString(R.string.r4_exp_col_merchant),
                total = context.getString(R.string.r4_exp_col_total),
                currency = context.getString(R.string.r4_exp_col_currency),
                gstin = context.getString(R.string.r4_exp_col_gstin),
                document = context.getString(R.string.r4_exp_col_document),
                totalFor = { code -> context.getString(R.string.r4_exp_total_row, code) }
            )
        }
    }

    /** One row per document, oldest purchase first, undated ones last (their order kept). */
    fun rows(documents: List<ScanDocument>, today: CalendarDate = CalendarDate.today()): List<Row> =
        documents.map { doc ->
            val f = ReceiptParser.parse(doc.ocrText, today)
            Row(f.date, f.merchant, f.total, f.currency, f.gstin, doc.title)
        }.sortedWith(compareBy<Row, CalendarDate?>(nullsLast<CalendarDate>()) { it.date })

    /** The sheet: a header, the rows, then (after a blank row) the sum of the totals for each currency. */
    fun sheet(rows: List<Row>, labels: Labels): XlsxExporter.Sheet {
        val table = ArrayList<List<String>>()
        table += listOf(labels.date, labels.merchant, labels.total, labels.currency, labels.gstin, labels.document)
        rows.forEach { r ->
            table += listOf(
                r.date?.toIso().orEmpty(), r.merchant.orEmpty(), r.total?.let(::plain).orEmpty(),
                r.currency.orEmpty(), r.gstin.orEmpty(), r.documentName
            )
        }
        val sums = rows.filter { it.total != null }.groupBy { it.currency.orEmpty() }
        if (sums.isNotEmpty()) {
            table.add(emptyList())
            sums.forEach { (code, group) ->
                val sum = group.fold(BigDecimal.ZERO) { acc, r -> acc + r.total!! }
                table += listOf("", labels.totalFor(code).trim(), plain(sum), code, "", "")
            }
        }
        return XlsxExporter.Sheet(labels.sheetName, table)
    }

    /** Writes the spreadsheet for [documents] to [destination]; returns the number of rows that found a total. */
    fun write(documents: List<ScanDocument>, labels: Labels, destination: File, today: CalendarDate = CalendarDate.today()): Int {
        val rows = rows(documents, today)
        XlsxExporter.export(listOf(sheet(rows, labels)), destination)
        return rows.count { it.total != null }
    }

    private fun plain(value: BigDecimal): String = value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()

    /** "Expenses 2026-12-17.xlsx": one name per day, so a second export on the day replaces the first in the cache. */
    internal fun fileName(nowMs: Long): String = "Expenses ${CalendarDate.today(nowMs).toIso()}.xlsx"
}

/**
 * Runs the export for the library's selection menu. Create it once at screen level with [rememberExpenseExporter]
 * (its work must outlive the menu, which leaves composition as soon as an item is tapped) and call [start].
 */
@Stable
class ExpenseExporter internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val loadDocument: suspend (String) -> ScanDocument?
) {
    /** True while a file is being built; the menu item is disabled meanwhile. */
    var running by mutableStateOf(false)
        private set

    fun start(ids: Set<String>) {
        if (running || ids.isEmpty()) return
        running = true
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val documents = ids.mapNotNull { id -> loadDocument(id)?.takeUnless { it.isTrashed } }
                    if (documents.none { it.ocrText.isNotBlank() }) return@withContext null
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    File(dir, ExpenseExport.fileName(System.currentTimeMillis())).also {
                        ExpenseExport.write(documents, ExpenseExport.Labels.from(context), it)
                    }
                }
                if (file == null) toast(R.string.r4_exp_nothing_read)
                else shareFile(context, file.absolutePath, XLSX_MIME, context.getString(R.string.r4_exp_share_title))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                toast(outOfSpaceMessageRes(error) ?: R.string.common_something_went_wrong)
            } finally {
                running = false
            }
        }
    }

    private fun toast(res: Int) = Toast.makeText(context, context.getString(res), Toast.LENGTH_LONG).show()

    private companion object {
        const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    }
}

/**
 * [loadDocument] must return the document with its pages' text (the library's list rows may carry none), for example
 * `repository.loadDocument(id)`.
 */
@Composable
fun rememberExpenseExporter(loadDocument: suspend (String) -> ScanDocument?): ExpenseExporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val load by rememberUpdatedState(loadDocument)
    return remember(context, scope) { ExpenseExporter(context, scope) { id -> load(id) } }
}

/**
 * The menu entry for the library's selection menu (next to "Move to folder" and "Add to favourites"): "Export expenses".
 * [onClick] runs first so the caller can close its menu; the export then carries on in the screen's own scope.
 */
@Composable
fun ExportExpensesMenuItem(exporter: ExpenseExporter, selectedIds: Set<String>, enabled: Boolean = true, onClick: () -> Unit = {}) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.r4_exp_menu)) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
        enabled = enabled && !exporter.running && selectedIds.isNotEmpty(),
        onClick = { onClick(); exporter.start(selectedIds) }
    )
}
