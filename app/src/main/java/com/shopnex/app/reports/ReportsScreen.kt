package com.shopnex.app.reports

import com.shopnex.app.tx
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.shopnex.app.data.local.ShopnexDatabase
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private enum class ReportPeriod { TODAY, MONTH, YEAR, CUSTOM }

@Composable
fun ReportsScreen(database: ShopnexDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(ReportPeriod.TODAY) }
    var fromText by remember { mutableStateOf(LocalDate.now().toString()) }
    var toText by remember { mutableStateOf(LocalDate.now().toString()) }
    var summary by remember { mutableStateOf<OfflineReportSummary?>(null) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            loading = true
            error = ""
            runCatching {
                val today = LocalDate.now()
                val range = when (period) {
                    ReportPeriod.TODAY -> ReportRange.today()
                    ReportPeriod.MONTH -> ReportRange.month(today.year, today.monthValue)
                    ReportPeriod.YEAR -> ReportRange.year(today.year)
                    ReportPeriod.CUSTOM -> ReportRange.custom(LocalDate.parse(fromText), LocalDate.parse(toText))
                }
                OfflineReportService(database).summary(range)
            }.onSuccess { summary = it }.onFailure { error = it.message ?: "Unable to load report." }
            loading = false
        }
    }

    LaunchedEffect(period) { if (period != ReportPeriod.CUSTOM) load() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tx("Business Reports"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(tx("All figures are generated from this phone's offline database."), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(period == ReportPeriod.TODAY, { period = ReportPeriod.TODAY }, label = { Text(tx("Date / Today")) })
            FilterChip(period == ReportPeriod.MONTH, { period = ReportPeriod.MONTH }, label = { Text(tx("Month")) })
            FilterChip(period == ReportPeriod.YEAR, { period = ReportPeriod.YEAR }, label = { Text(tx("Year")) })
            FilterChip(period == ReportPeriod.CUSTOM, { period = ReportPeriod.CUSTOM }, label = { Text(tx("Custom")) })
        }
        if (period == ReportPeriod.CUSTOM) {
            OutlinedTextField(fromText, { fromText = it }, label = { Text(tx("From (YYYY-MM-DD)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(toText, { toText = it }, label = { Text(tx("To (YYYY-MM-DD)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Button(onClick = { load() }, modifier = Modifier.fillMaxWidth()) { Text(tx("Apply Date Range")) }
        }
        if (error.isNotBlank()) Text(tx(error), color = MaterialTheme.colorScheme.error)
        if (loading) CircularProgressIndicator()
        summary?.let { data ->
            Text(tx("Selected period"), style = MaterialTheme.typography.titleMedium)
            Text("${data.range.fromEpochMillis.toLocalDateText()}  —  ${data.range.toEpochMillis.toLocalDateText()}", style = MaterialTheme.typography.bodySmall)
            ReportMetric("Sales", "Rs ${data.salesTotalPkr}")
            ReportMetric("Sales returns", "Rs ${data.salesReturnsPkr}")
            ReportMetric("Sales received", "Rs ${data.salesPaidPkr}")
            ReportMetric("Cost of goods sold (recorded cost snapshot)", "Rs ${data.costOfGoodsSoldPkr}")
            ReportMetric("Gross profit before expenses", "Rs ${data.grossProfitPkr}")
            ReportMetric("Customer balances", "Rs ${data.receivablesPkr}")
            ReportMetric("Purchases", "Rs ${data.purchasesTotalPkr}")
            ReportMetric("Purchase returns", "Rs ${data.purchaseReturnsPkr}")
            ReportMetric("Purchase paid", "Rs ${data.purchasesPaidPkr}")
            ReportMetric("Supplier balances", "Rs ${data.payablesPkr}")
            ReportMetric("Customer receipts in period", "Rs ${data.customerReceiptsPkr}")
            ReportMetric("Supplier payments in period", "Rs ${data.supplierPaymentsPkr}")
            ReportMetric("Expenses", "Rs ${data.expensesTotalPkr}")
            Divider()
            Text(tx("Current business position"), style = MaterialTheme.typography.titleMedium)
            ReportMetric("Active products", data.activeProducts.toString())
            ReportMetric("Stock quantity", data.stockQuantity.toString())
            ReportMetric("Customers", data.activeCustomers.toString())
            ReportMetric("Suppliers", data.activeSuppliers.toString())
            ReportMetric("Operating result after expenses", "Rs ${data.grossProfitPkr - data.expensesTotalPkr}")
            Text(tx("Profit figures subtract recorded sales returns and returned item cost. Purchase-price snapshots on older invoices may be zero, so historical profit can be understated or overstated. Purchase returns are shown separately and are not a cash-flow or accounting ledger adjustment."), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { shareReport(context, data, false) }, modifier = Modifier.weight(1f)) { Text(tx("Export CSV")) }
                OutlinedButton(onClick = { shareReport(context, data, true) }, modifier = Modifier.weight(1f)) { Text(tx("Export PDF")) }
            }
            OutlinedButton(onClick = { shareReportXlsx(context, data) }, modifier = Modifier.fillMaxWidth()) { Text(tx("Export Excel (.xlsx)")) }
        }
    }
}

@Composable
private fun ReportMetric(label: String, value: String) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(value, fontWeight = FontWeight.Bold)
        }
    }
}

private fun Long.toLocalDateText(): String = java.time.Instant.ofEpochMilli(this).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()

private fun shareReport(context: Context, data: OfflineReportSummary, asPdf: Boolean) {
    runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = if (asPdf) createReportPdf(dir, data) else createReportCsv(dir, data)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (asPdf) "application/pdf" else "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share SHOPNEX report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun reportRows(data: OfflineReportSummary): List<Pair<String, String>> = listOf(
    "From" to data.range.fromEpochMillis.toLocalDateText(),
    "To" to data.range.toEpochMillis.toLocalDateText(),
    "Sales (net of returns, PKR)" to data.salesTotalPkr.toString(),
    "Sales returns (PKR)" to data.salesReturnsPkr.toString(),
    "Sales received (PKR)" to data.salesPaidPkr.toString(),
    "Cost of goods sold (PKR)" to data.costOfGoodsSoldPkr.toString(),
    "Gross profit before expenses (PKR)" to data.grossProfitPkr.toString(),
    "Customer receipts (PKR)" to data.customerReceiptsPkr.toString(),
    "Supplier payments (PKR)" to data.supplierPaymentsPkr.toString(),
    "Customer balances (PKR)" to data.receivablesPkr.toString(),
    "Purchases (net of returns, PKR)" to data.purchasesTotalPkr.toString(),
    "Purchase returns (PKR)" to data.purchaseReturnsPkr.toString(),
    "Purchase paid (PKR)" to data.purchasesPaidPkr.toString(),
    "Supplier balances (PKR)" to data.payablesPkr.toString(),
    "Expenses (PKR)" to data.expensesTotalPkr.toString(),
    "Active products" to data.activeProducts.toString(),
    "Stock quantity" to data.stockQuantity.toString(),
    "Customers" to data.activeCustomers.toString(),
    "Suppliers" to data.activeSuppliers.toString()
)


private fun shareReportXlsx(context: Context, data: OfflineReportSummary) {
    runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = createReportXlsx(dir, data)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share SHOPNEX Excel report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun xmlEscape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

// Minimal standards-compliant XLSX package; values are stored as inline strings for broad compatibility.
private fun createReportXlsx(dir: File, data: OfflineReportSummary): File {
    val file = File(dir, "SHOPNEX-report-${System.currentTimeMillis()}.xlsx")
    val rows = listOf("Report" to "Value") + reportRows(data)
    val sheetRows = rows.mapIndexed { index, pair ->
        val rowNumber = index + 1
        val cells = listOf(pair.first, pair.second).mapIndexed { col, value ->
            val ref = (if (col == 0) "A" else "B") + rowNumber
            "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(value)}</t></is></c>"
        }.joinToString("")
        "<row r=\"$rowNumber\">$cells</row>"
    }.joinToString("")
    val entries = linkedMapOf(
        "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
        "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="SHOPNEX Report" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
        "xl/worksheets/sheet1.xml" to """<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$sheetRows</sheetData></worksheet>"""
    )
    ZipOutputStream(file.outputStream().buffered()).use { zip ->
        entries.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return file
}

private fun createReportCsv(dir: File, data: OfflineReportSummary): File {
    val file = File(dir, "SHOPNEX-report-${System.currentTimeMillis()}.csv")
    file.writeText(buildString {
        appendLine("Report,Value")
        reportRows(data).forEach { (key, value) -> appendLine("\"${key.replace("\"", "\"\"")}\",\"${value.replace("\"", "\"\"")}\"") }
    }, Charsets.UTF_8)
    return file
}

private fun createReportPdf(dir: File, data: OfflineReportSummary): File {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
    page.canvas.drawText("SHOPNEX - BUSINESS REPORT", 40f, 48f, paint.apply { textSize = 18f; isFakeBoldText = true })
    paint.textSize = 11f; paint.isFakeBoldText = false
    page.canvas.drawText("Generated from local offline records", 40f, 72f, paint)
    var y = 112f
    reportRows(data).forEach { (key, value) ->
        page.canvas.drawText(key, 40f, y, paint)
        page.canvas.drawText(value, 390f, y, paint)
        y += 30f
    }
    document.finishPage(page)
    val file = File(dir, "SHOPNEX-report-${System.currentTimeMillis()}.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    return file
}
