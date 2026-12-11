package com.shopnex.app.invoice

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.shopnex.app.data.local.SaleEntity
import com.shopnex.app.data.local.SaleItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.UUID

/** Basic ESC/POS printing to an already-paired classic Bluetooth SPP thermal printer. */
object BluetoothThermalPrinter {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun pairedPrinters(context: Context): List<BluetoothDevice> {
        require(hasConnectPermission(context)) { "Bluetooth permission is required." }
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: throw IllegalStateException("This phone does not support Bluetooth.")
        check(adapter.isEnabled) { "Please turn on Bluetooth first." }
        return adapter.bondedDevices.orEmpty().sortedBy { it.name ?: it.address }
    }

    fun hasConnectPermission(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    suspend fun print(
        context: Context,
        device: BluetoothDevice,
        sale: SaleEntity,
        items: List<SaleItemEntity>,
        paperWidthMm: Int
    ) = withContext(Dispatchers.IO) {
        require(paperWidthMm == 58 || paperWidthMm == 80) { "Choose 58mm or 80mm paper." }
        require(items.isNotEmpty()) { "Invoice has no items to print." }
        require(hasConnectPermission(context)) { "Bluetooth permission is required." }
        val socket: BluetoothSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        try {
            socket.connect()
            socket.outputStream.use { out -> writeReceipt(out, sale, items, paperWidthMm) }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun writeReceipt(out: OutputStream, sale: SaleEntity, items: List<SaleItemEntity>, width: Int) {
        val columns = if (width == 58) 32 else 48
        fun cmd(vararg bytes: Int) = out.write(bytes.map { it.toByte() }.toByteArray())
        fun line(value: String = "") {
            val safe = value.replace(Regex("[^\\x20-\\x7E]"), "?")
            out.write(safe.toByteArray(Charsets.US_ASCII)); out.write(byteArrayOf(10))
        }
        fun rule() = line("-".repeat(columns))
        fun money(value: Long) = "Rs $value"
        cmd(0x1B, 0x40) // initialize
        cmd(0x1B, 0x61, 0x01) // center
        cmd(0x1B, 0x45, 0x01)
        line("SHOPNEX")
        cmd(0x1B, 0x45, 0x00)
        line("SMART BUSINESS MANAGEMENT")
        cmd(0x1B, 0x61, 0x00)
        rule()
        line("INVOICE: ${sale.invoiceNumber}")
        line("DATE: ${java.text.SimpleDateFormat("dd MMM yyyy HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(sale.occurredAt))}")
        line("CUSTOMER: ${(sale.customerName ?: "Walk-in").take(columns - 10)}")
        rule()
        items.forEach { item ->
            line(item.productName.take(columns))
            val qty = if (item.quantity % 1.0 == 0.0) item.quantity.toLong().toString() else item.quantity.toString()
            val detail = "$qty x ${item.unitPrice}"
            val total = money(item.lineTotal)
            val spaces = (columns - detail.length - total.length).coerceAtLeast(1)
            line(detail + " ".repeat(spaces) + total)
        }
        rule()
        fun total(label: String, value: Long, bold: Boolean = false) {
            cmd(0x1B, 0x45, if (bold) 1 else 0)
            val right = money(value)
            val left = label.take((columns - right.length - 1).coerceAtLeast(1))
            line(left + " ".repeat((columns - left.length - right.length).coerceAtLeast(1)) + right)
            cmd(0x1B, 0x45, 0)
        }
        total("Subtotal", sale.subtotal)
        total("Overall discount", sale.discount)
        total("GRAND TOTAL", sale.grandTotal, true)
        total("Paid", sale.paidAmount)
        total("Balance due", sale.remainingBalance, true)
        rule()
        cmd(0x1B, 0x61, 0x01)
        line("Thank you for your business!")
        line(" "); line(" "); line(" ")
        cmd(0x1D, 0x56, 0x00) // full cut, ignored by printers without a cutter
        out.flush()
    }
}
