package com.shopnex.app.invoice

import com.shopnex.app.tx
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.media.AudioManager
import android.media.ToneGenerator
import com.google.zxing.integration.android.IntentIntegrator
import com.shopnex.app.data.local.ProductEntity
import com.shopnex.app.data.repository.SaleDraftLine
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

/** Multi-line offline invoice composer. All final stock and amount validation is repeated in repository transaction. */
@Composable
fun InvoiceComposer(
    products: List<ProductEntity>,
    customers: List<Pair<Long, String>>,
    modifier: Modifier = Modifier,
    onSave: suspend (String, Long?, String, String, List<SaleDraftLine>, Long, Long) -> Unit,
    onScanCode: suspend (String) -> ProductEntity?
) {
    data class Draft(val productId: Long, val productName: String, val quantity: String, val unitPrice: String)
    var selectedProduct by remember { mutableStateOf(products.firstOrNull()?.id?.toString().orEmpty()) }
    var quantity by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var selectedCustomerId by remember { mutableStateOf<Long?>(null) }
    var customerMenu by remember { mutableStateOf(false) }
    var invoiceNumber by remember { mutableStateOf("SN-${System.currentTimeMillis()}") }
    var discount by remember { mutableStateOf("0") }
    var paid by remember { mutableStateOf("0") }
    var drafts by remember { mutableStateOf(listOf<Draft>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editQty by remember { mutableStateOf("") }
    var editPrice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }
    DisposableEffect(Unit) { onDispose { toneGenerator.release() } }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val scan = IntentIntegrator.parseActivityResult(result.resultCode, result.data)
        val code = scan?.contents?.trim().orEmpty()
        if (code.isNotBlank()) {
            scope.launch {
                runCatching {
                    val product = onScanCode(code)
                    if (product == null) {
                        message = "Product Not Found: $code"
                    } else {
                        val existing = drafts.indexOfFirst { it.productId == product.id }
                        drafts = if (existing >= 0) drafts.toMutableList().also { old ->
                            val next = (old[existing].quantity.toBigDecimal() + BigDecimal.ONE).stripTrailingZeros().toPlainString()
                            old[existing] = old[existing].copy(quantity = next)
                        } else drafts + Draft(product.id, product.name, "1", product.salePrice.toString())
                        selectedProduct = product.id.toString()
                        price = product.salePrice.toString()
                        quantity = "1"
                        toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
                        message = "Scanned and added: ${product.name}"
                    }
                }.onFailure { message = it.message ?: "Unable to process scanned code." }
            }
        }
    }
    val selected = products.firstOrNull { it.id.toString() == selectedProduct }
    LaunchedEffect(products) { if (products.none { it.id.toString() == selectedProduct }) selectedProduct = products.firstOrNull()?.id?.toString().orEmpty() }
    val subtotal = drafts.sumOf { d ->
        val q = d.quantity.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val p = d.unitPrice.toLongOrNull() ?: 0L
        q.multiply(BigDecimal.valueOf(p)).setScale(0, RoundingMode.HALF_UP).toLong()
    }
    val discountValue = discount.toLongOrNull() ?: 0L
    val total = (subtotal - discountValue).coerceAtLeast(0L)

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(tx("Create Invoice"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(invoiceNumber, { invoiceNumber = it }, label = { Text(tx("Invoice number")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { customerMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(if (selectedCustomerId == null) "Choose saved customer (optional)" else customers.firstOrNull { it.first == selectedCustomerId }?.second ?: "Choose customer") }
        DropdownMenu(expanded = customerMenu, onDismissRequest = { customerMenu = false }) {
            DropdownMenuItem(text = { Text(tx("Walk-in / New customer")) }, onClick = { selectedCustomerId = null; customerName = ""; customerPhone = ""; customerMenu = false })
            customers.forEach { customer -> DropdownMenuItem(text = { Text(customer.second) }, onClick = { selectedCustomerId = customer.first; customerName = customer.second; customerMenu = false }) }
        }
        OutlinedTextField(customerName, { customerName = it; selectedCustomerId = null }, label = { Text(tx("Customer name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(customerPhone, { customerPhone = it }, label = { Text(tx("Customer mobile")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Text(tx("Add invoice item"), fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = {
            val activity = context as? Activity
            if (activity == null) message = "Camera scanner is unavailable in this screen."
            else {
                val intent = IntentIntegrator(activity).apply {
                    setDesiredBarcodeFormats(IntentIntegrator.ALL_CODE_TYPES)
                    setPrompt("Scan product barcode or QR code")
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                }.createScanIntent()
                scanLauncher.launch(intent)
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(tx("Scan Barcode / QR Code")) }
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(selected?.let { "${it.name} • Stock ${it.quantity}" } ?: "Select product") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            products.forEach { p -> DropdownMenuItem(text = { Text("${p.name} • Stock ${p.quantity}") }, onClick = { selectedProduct = p.id.toString(); price = p.salePrice.toString(); expanded = false }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(quantity, { quantity = it }, label = { Text(tx("Qty")) }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            OutlinedTextField(price, { price = it }, label = { Text(tx("Unit price (PKR)")) }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        }
        Button(enabled = selected != null, onClick = {
            val q = quantity.toBigDecimalOrNull(); val p = price.toLongOrNull()
            if (q == null || q <= BigDecimal.ZERO || p == null || p < 0) message = "Enter a valid quantity and unit price."
            else {
                val existing = drafts.indexOfFirst { it.productId == selected!!.id }
                val item = Draft(selected!!.id, selected!!.name, q.stripTrailingZeros().toPlainString(), p.toString())
                drafts = if (existing >= 0) drafts.toMutableList().also { old ->
                    val combined = (old[existing].quantity.toBigDecimal() + q).stripTrailingZeros().toPlainString()
                    old[existing] = old[existing].copy(quantity = combined, unitPrice = p.toString())
                } else drafts + item
                message = "Item added to invoice."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(tx("Add Item")) }

        Text(tx("Invoice items (${drafts.size})"), fontWeight = FontWeight.SemiBold)
        if (drafts.isEmpty()) Text(tx("No items added yet."), style = MaterialTheme.typography.bodySmall)
        drafts.forEachIndexed { index, item ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Text(item.productName, fontWeight = FontWeight.Bold)
                    Text("${item.quantity} × Rs ${item.unitPrice} = Rs ${runCatching { item.quantity.toBigDecimal().multiply(BigDecimal(item.unitPrice)).setScale(0, RoundingMode.HALF_UP).toPlainString() }.getOrDefault("0")}")
                    Row {
                        TextButton(onClick = { editingIndex = index; editQty = item.quantity; editPrice = item.unitPrice }) { Text(tx("Edit")) }
                        TextButton(onClick = { drafts = drafts.filterIndexed { i, _ -> i != index }; message = "Item removed." }) { Text(tx("Delete")) }
                    }
                }
            }
        }
        OutlinedTextField(discount, { discount = it }, label = { Text(tx("Overall discount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        OutlinedTextField(paid, { paid = it }, label = { Text(tx("Paid amount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        HorizontalDivider()
        SummaryLine("Subtotal", subtotal)
        SummaryLine("Discount", discountValue)
        SummaryLine("Grand total", total)
        SummaryLine("Remaining balance", (total - (paid.toLongOrNull() ?: 0L)).coerceAtLeast(0L))
        if (message.isNotBlank()) Text(tx(message), color = MaterialTheme.colorScheme.primary)
        Button(enabled = !busy && drafts.isNotEmpty(), onClick = {
            val disc = discount.toLongOrNull(); val payment = paid.toLongOrNull()
            if (invoiceNumber.isBlank() || disc == null || disc < 0 || payment == null || payment < 0) message = "Check invoice number, discount and paid amount."
            else if (disc > subtotal || payment > subtotal - disc) message = "Discount or paid amount exceeds the invoice total."
            else {
                busy = true
                scope.launch {
                    runCatching {
                        val lines = drafts.map { SaleDraftLine(it.productId, it.productName, it.quantity.toDouble(), it.unitPrice.toLong()) }
                        onSave(invoiceNumber.trim(), selectedCustomerId, customerName.trim(), customerPhone.trim(), lines, disc, payment)
                        drafts = emptyList(); customerName = ""; customerPhone = ""; selectedCustomerId = null; discount = "0"; paid = "0"; invoiceNumber = "SN-${System.currentTimeMillis()}"
                        message = "Invoice saved successfully."
                    }.onFailure { message = it.message ?: "Invoice could not be saved." }
                    busy = false
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(tx("Save Invoice")) }
    }

    editingIndex?.let { index ->
        AlertDialog(onDismissRequest = { editingIndex = null }, title = { Text(tx("Edit invoice item")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(editQty, { editQty = it }, label = { Text(tx("Quantity")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(editPrice, { editPrice = it }, label = { Text(tx("Unit price (PKR)")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }, confirmButton = { TextButton(onClick = {
            val q = editQty.toBigDecimalOrNull(); val p = editPrice.toLongOrNull()
            if (q != null && q > BigDecimal.ZERO && p != null && p >= 0) drafts = drafts.toMutableList().also { it[index] = it[index].copy(quantity = q.stripTrailingZeros().toPlainString(), unitPrice = p.toString()) }
            editingIndex = null
        }) { Text(tx("Save")) } }, dismissButton = { TextButton(onClick = { editingIndex = null }) { Text(tx("Cancel")) } })
    }
}

@Composable
private fun SummaryLine(label: String, amount: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(tx(label), fontWeight = if (label == "Grand total") FontWeight.Bold else FontWeight.Normal)
        Text("Rs $amount", fontWeight = if (label == "Grand total") FontWeight.Bold else FontWeight.Normal)
    }
}
