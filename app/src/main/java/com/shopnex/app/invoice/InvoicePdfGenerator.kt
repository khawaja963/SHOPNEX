package com.shopnex.app.invoice

import android.content.Context
import android.graphics.Paint
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.shopnex.app.data.local.SaleEntity
import com.shopnex.app.data.local.SaleItemEntity
import com.shopnex.app.data.local.ShopProfileEntity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Creates a real PDF from the persisted invoice snapshot. A4 is used for sharing; receipt widths are separate reflowed layouts. */
object InvoicePdfGenerator {
    enum class Paper { A4, MM_58, MM_80 }

    fun create(
        context: Context,
        sale: SaleEntity,
        items: List<SaleItemEntity>,
        profile: ShopProfileEntity?,
        paper: Paper = Paper.A4
    ): File {
        require(items.isNotEmpty()) { "Invoice has no saved line items" }
        val width = when (paper) { Paper.A4 -> 595; Paper.MM_58 -> 164; Paper.MM_80 -> 227 }
        val margin = if (paper == Paper.A4) 42f else 10f
        val rowHeight = if (paper == Paper.A4) 25f else 32f
        val pageHeight = if (paper == Paper.A4) 842 else (260 + items.size * rowHeight + 180).toInt().coerceAtLeast(500)
        val doc = PdfDocument()
        val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.DKGRAY; textSize = if (paper == Paper.A4) 10f else 8f }
        val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(7, 26, 58); textSize = if (paper == Paper.A4) 20f else 13f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD) }
        val bold = Paint(regular).apply { typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD) }
        val date = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date(sale.occurredAt))
        val chunks = if (paper == Paper.A4) items.chunked(18) else listOf(items)
        chunks.forEachIndexed { pageIndex, chunk ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(width, pageHeight, pageIndex + 1).create())
            val c = page.canvas
            var y = 42f
            if (pageIndex == 0) {
                if (profile?.showLogoOnInvoice == true) {
                    val logoFile = profile.logoPath?.let(::File)
                    val logo = logoFile?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    if (logo != null) {
                        val maxSide = if (paper == Paper.A4) 64f else 38f
                        val scale = minOf(maxSide / logo.width, maxSide / logo.height)
                        val w = logo.width * scale; val h = logo.height * scale
                        c.drawBitmap(logo, null, RectF(margin, y, margin + w, y + h), Paint(Paint.ANTI_ALIAS_FLAG))
                        y += h + 10f
                        logo.recycle()
                    }
                }
                if (profile?.showShopNameOnInvoice == true && profile.shopName.isNotBlank()) { c.drawText(profile.shopName, margin, y, heading); y += 25f }
                else { c.drawText("INVOICE", margin, y, heading); y += 25f }
                if (profile?.showAddressOnInvoice == true) profile.address?.takeIf { it.isNotBlank() }?.let { c.drawText(it.take(90), margin, y, regular); y += 14f }
                if (profile?.showMobileOnInvoice == true) profile.mobileNumber?.takeIf { it.isNotBlank() }?.let { c.drawText("Phone: $it", margin, y, regular); y += 14f }
                y += 8f
                c.drawText("INVOICE: ${sale.invoiceNumber}", margin, y, bold); y += 16f
                c.drawText("Date: $date", margin, y, regular); y += 16f
                c.drawText("Customer: ${sale.customerName?.ifBlank { "Walk-in" } ?: "Walk-in"}", margin, y, regular); y += 14f
                sale.customerPhone?.takeIf { it.isNotBlank() }?.let { c.drawText("Mobile: $it", margin, y, regular); y += 14f }
                y += 8f
            } else {
                c.drawText("INVOICE ${sale.invoiceNumber} (continued)", margin, y, bold); y += 25f
            }
            c.drawLine(margin, y, width - margin, y, regular); y += 17f
            val compact = paper != Paper.A4
            if (compact) {
                c.drawText("Item", margin, y, bold); c.drawText("Qty", width * .53f, y, bold); c.drawText("Amount", width - margin - 48f, y, bold)
            } else {
                c.drawText("ITEM DESCRIPTION", margin, y, bold); c.drawText("QTY", width - 210f, y, bold); c.drawText("UNIT", width - 150f, y, bold); c.drawText("TOTAL", width - 85f, y, bold)
            }
            y += 10f; c.drawLine(margin, y, width - margin, y, regular); y += 17f
            chunk.forEach { item ->
                val itemName = item.productName.take(if (compact) 17 else 38)
                if (compact) {
                    c.drawText(itemName, margin, y, regular)
                    c.drawText(formatQty(item.quantity), width * .53f, y, regular)
                    c.drawText(item.lineTotal.toString(), width - margin - 48f, y, regular)
                } else {
                    c.drawText(itemName, margin, y, regular)
                    c.drawText(formatQty(item.quantity), width - 210f, y, regular)
                    c.drawText(item.unitPrice.toString(), width - 150f, y, regular)
                    c.drawText(item.lineTotal.toString(), width - 85f, y, regular)
                }
                y += rowHeight
            }
            if (pageIndex == chunks.lastIndex) {
                y += 8f; c.drawLine(margin, y, width - margin, y, regular); y += 20f
                fun totalLine(label: String, value: Long, strong: Boolean = false) {
                    c.drawText(label, margin, y, if (strong) bold else regular)
                    val valueText = "Rs ${value}"
                    c.drawText(valueText, width - margin - (if (compact) 65f else 100f), y, if (strong) bold else regular)
                    y += if (compact) 18f else 22f
                }
                totalLine("Subtotal", sale.subtotal)
                totalLine("Overall discount", sale.discount)
                totalLine("GRAND TOTAL", sale.grandTotal, true)
                totalLine("Paid", sale.paidAmount)
                totalLine("Balance due", sale.remainingBalance, true)
                y += 20f
                c.drawText("Thank you for your business.", margin, y, regular)
            }
            doc.finishPage(page)
        }
        val folder = File(context.cacheDir, "invoices").apply { mkdirs() }
        val suffix = when (paper) { Paper.A4 -> "A4"; Paper.MM_58 -> "58mm"; Paper.MM_80 -> "80mm" }
        val safeInvoice = sale.invoiceNumber.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(folder, "SHOPNEX-$safeInvoice-$suffix.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun shareUri(context: Context, file: File) = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    private fun formatQty(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}
