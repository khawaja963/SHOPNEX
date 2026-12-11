package com.shopnex.app.data.repository

import androidx.room.withTransaction
import com.shopnex.app.data.local.*
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Offline-first business operations. All money values are integer PKR.
 * This repository is the single write path for stock-affecting transactions.
 */
class ShopnexRepository(private val database: ShopnexDatabase) {
    private val products = database.productDao()
    private val customers = database.customerDao()
    private val suppliers = database.supplierDao()
    private val sales = database.salesDao()
    private val purchases = database.purchaseDao()
    private val expenses = database.expenseDao()
    private val profile = database.shopProfileDao()
    private val payments = database.partyPaymentDao()

    fun observeProducts() = products.observeAll()
    fun observeCustomers() = customers.observeAll()
    fun observeSuppliers() = suppliers.observeAll()
    fun observeSales() = sales.observeAll()
    fun observePurchases() = purchases.observeAll()
    fun observeExpenses() = expenses.observeAll()
    fun observeShopProfile() = profile.observe()
    fun observePaymentLedger() = payments.observeAll()
    suspend fun getSaleInvoice(id: Long): Pair<SaleEntity, List<SaleItemEntity>>? =
        sales.getById(id)?.let { sale -> sale to sales.getItems(id) }
    suspend fun getCustomerPurchaseHistory(customerId: Long): List<Pair<SaleEntity, List<SaleItemEntity>>> =
        sales.getCustomerSales(customerId).map { sale -> sale to sales.getItems(sale.id) }
    suspend fun getPurchaseInvoice(id: Long): Pair<PurchaseEntity, List<PurchaseItemEntity>>? =
        purchases.getById(id)?.let { purchase -> purchase to purchases.getItems(id) }
    suspend fun getShopProfile(): ShopProfileEntity? = database.shopProfileDao().getCurrent()

    suspend fun saveProduct(item: ProductEntity): Long {
        require(item.name.isNotBlank()) { "Product name is required" }
        require(item.quantity >= 0.0) { "Product quantity cannot be negative" }
        return if (item.id == 0L) products.insert(item) else {
            products.update(item.copy(updatedAt = System.currentTimeMillis(), needsSync = true))
            item.id
        }
    }

    suspend fun deleteProduct(id: Long) {
        products.softDelete(id, System.currentTimeMillis())
    }

    suspend fun adjustProductStock(id: Long, delta: Double) {
        require(delta != 0.0) { "Stock adjustment must not be zero" }
        val product = products.getById(id) ?: throw IllegalArgumentException("Product not found")
        require(product.quantity + delta >= 0.0) { "Stock cannot become negative" }
        products.adjustStock(id, delta, System.currentTimeMillis())
    }

    suspend fun findProductByScanCode(code: String): ProductEntity? =
        code.trim().takeIf { it.isNotEmpty() }?.let { products.findByScanCode(it) }

    suspend fun saveCustomer(item: CustomerEntity): Long {
        require(item.name.isNotBlank()) { "Customer name is required" }
        return if (item.id == 0L) customers.insert(item) else {
            customers.update(item.copy(updatedAt = System.currentTimeMillis(), needsSync = true)); item.id
        }
    }

    suspend fun saveSupplier(item: SupplierEntity): Long {
        require(item.name.isNotBlank()) { "Supplier name is required" }
        return if (item.id == 0L) suppliers.insert(item) else {
            suppliers.update(item.copy(updatedAt = System.currentTimeMillis(), needsSync = true)); item.id
        }
    }

    suspend fun saveExpense(item: ExpenseEntity): Long {
        require(item.title.isNotBlank()) { "Expense title is required" }
        require(item.amount >= 0L) { "Expense amount cannot be negative" }
        return if (item.id == 0L) expenses.insert(item) else {
            expenses.update(item.copy(updatedAt = System.currentTimeMillis(), needsSync = true)); item.id
        }
    }

    suspend fun saveShopProfile(item: ShopProfileEntity) {
        profile.save(item.copy(id = 1, updatedAt = System.currentTimeMillis()))
    }

    /** Saves sale and line items atomically, then decreases stock in the same DB transaction. */
    suspend fun createSale(
        invoiceNumber: String,
        customerId: Long?,
        customerName: String?,
        customerPhone: String?,
        lines: List<SaleDraftLine>,
        discount: Long,
        paidAmount: Long,
        occurredAt: Long = System.currentTimeMillis()
    ): Long = database.withTransaction {
        require(invoiceNumber.isNotBlank()) { "Invoice number is required" }
        require(lines.isNotEmpty()) { "At least one invoice item is required" }
        require(discount >= 0L && paidAmount >= 0L) { "Discount and paid amount cannot be negative" }
        val prepared = lines.map { line ->
            require(line.quantity > 0.0) { "Item quantity must be greater than zero" }
            require(line.unitPrice >= 0L) { "Unit price cannot be negative" }
            val product = line.productId?.let { products.getById(it) }
            if (line.productId != null) {
                require(product != null) { "A selected product no longer exists" }
                require(product.quantity >= line.quantity) { "Insufficient stock for ${product.name}" }
            }
            val amount = BigDecimal.valueOf(line.unitPrice)
                .multiply(BigDecimal.valueOf(line.quantity))
                .setScale(0, RoundingMode.HALF_UP).longValueExact()
            Triple(line, product, amount)
        }
        val subtotal = prepared.sumOf { it.third }
        require(discount <= subtotal) { "Discount cannot exceed subtotal" }
        val total = subtotal - discount
        require(paidAmount <= total) { "Paid amount cannot exceed invoice total" }
        val now = System.currentTimeMillis()
        val saleId = sales.insertSale(
            SaleEntity(
                invoiceNumber = invoiceNumber,
                customerId = customerId,
                customerName = customerName,
                customerPhone = customerPhone,
                subtotal = subtotal,
                discount = discount,
                grandTotal = total,
                paidAmount = paidAmount,
                remainingBalance = total - paidAmount,
                occurredAt = occurredAt,
                updatedAt = now
            )
        )
        sales.insertItems(prepared.map { (line, product, amount) ->
            SaleItemEntity(
                saleId = saleId,
                productId = line.productId,
                productName = product?.name ?: line.productName,
                quantity = line.quantity,
                unitPrice = line.unitPrice,
                lineTotal = amount,
                unitCostAtSale = product?.purchasePrice ?: 0L
            )
        })
        prepared.forEach { (line, product, _) ->
            if (product != null) products.adjustStock(product.id, -line.quantity, now)
        }
        saleId
    }

    /** Cancels a saved sale once and restores its product quantities atomically. */
    suspend fun cancelSale(saleId: Long) = database.withTransaction {
        val sale = sales.getById(saleId) ?: throw IllegalArgumentException("Invoice was not found")
        if (sale.isCancelled) return@withTransaction
        val items = sales.getItems(saleId)
        val now = System.currentTimeMillis()
        sales.cancel(saleId, now)
        items.forEach { item ->
            item.productId?.let { productId ->
                products.adjustStock(productId, item.quantity, now)
            }
        }
    }

    fun observePartyPayments() = payments.observeAll()
    fun observeSalesReturns() = database.returnsDao().observeSaleReturns()
    fun observePurchaseReturns() = database.returnsDao().observePurchaseReturns()

    /** Return selected quantities from an original invoice; stock is restored atomically. */
    suspend fun createSalesReturn(saleId: Long, quantitiesBySaleItem: Map<Long, Double>, note: String? = null): Long = database.withTransaction {
        require(quantitiesBySaleItem.isNotEmpty()) { "Select at least one item to return" }
        val sale = sales.getById(saleId) ?: throw IllegalArgumentException("Invoice not found")
        require(!sale.isCancelled) { "Cancelled invoices cannot be returned" }
        val originalItems = sales.getItems(saleId).associateBy { it.id }
        val now = System.currentTimeMillis()
        val prepared = quantitiesBySaleItem.map { (itemId, qty) ->
            require(qty > 0.0) { "Return quantity must be greater than zero" }
            val original = originalItems[itemId] ?: throw IllegalArgumentException("Invoice item not found")
            val alreadyReturned = database.returnsDao().returnedSaleQuantity(itemId)
            require(alreadyReturned + qty <= original.quantity + 0.000001) { "Return quantity exceeds sold quantity for ${original.productName}" }
            val grossLineReturn = BigDecimal.valueOf(original.lineTotal)
                .multiply(BigDecimal.valueOf(qty))
                .divide(BigDecimal.valueOf(original.quantity), 8, RoundingMode.HALF_UP)
            val netFactor = if (sale.subtotal > 0L) BigDecimal.valueOf(sale.grandTotal).divide(BigDecimal.valueOf(sale.subtotal), 8, RoundingMode.HALF_UP) else BigDecimal.ZERO
            val amount = grossLineReturn.multiply(netFactor).setScale(0, RoundingMode.HALF_UP).longValueExact()
            Triple(original, qty, amount)
        }
        val total = prepared.sumOf { it.third }
        val returnId = database.returnsDao().insertSaleReturn(SaleReturnEntity(saleId = sale.id, invoiceNumber = sale.invoiceNumber, totalAmount = total, note = note, occurredAt = now))
        database.returnsDao().insertSaleReturnItems(prepared.map { (item, qty, amount) -> SaleReturnItemEntity(returnId = returnId, saleItemId = item.id, productId = item.productId, productName = item.productName, quantity = qty, unitPrice = item.unitPrice, unitCostAtSale = item.unitCostAtSale, lineTotal = amount) })
        prepared.forEach { (item, qty, _) -> item.productId?.let { products.adjustStock(it, qty, now) } }
        // Apply the return against unpaid balance first; record any overpaid portion as a refund liability.
        val appliedToBalance = minOf(sale.remainingBalance, total)
        sales.updatePaymentTotals(sale.id, sale.paidAmount, sale.remainingBalance - appliedToBalance, now)
        val refundDue = total - appliedToBalance
        if (refundDue > 0L) payments.insert(PartyPaymentEntity(
            paymentType = "CUSTOMER_REFUND_DUE", partyType = "CUSTOMER", partyId = sale.customerId,
            partyName = sale.customerName ?: "Walk-in", linkedSaleId = sale.id, amount = refundDue,
            note = "Refund/credit due for sales return ${sale.invoiceNumber}", occurredAt = now, updatedAt = now
        ))
        return returnId
    }

    /** Return items to supplier; returned quantities are removed from current stock. */
    suspend fun createPurchaseReturn(purchaseId: Long, quantitiesByPurchaseItem: Map<Long, Double>, note: String? = null): Long = database.withTransaction {
        require(quantitiesByPurchaseItem.isNotEmpty()) { "Select at least one item to return" }
        val purchase = purchases.getById(purchaseId) ?: throw IllegalArgumentException("Purchase not found")
        val originalItems = purchases.getItems(purchaseId).associateBy { it.id }
        val now = System.currentTimeMillis()
        val prepared = quantitiesByPurchaseItem.map { (itemId, qty) ->
            require(qty > 0.0) { "Return quantity must be greater than zero" }
            val original = originalItems[itemId] ?: throw IllegalArgumentException("Purchase item not found")
            val alreadyReturned = database.returnsDao().returnedPurchaseQuantity(itemId)
            require(alreadyReturned + qty <= original.quantity + 0.000001) { "Return quantity exceeds purchased quantity for ${original.productName}" }
            if (original.productId != null) {
                val product = products.getById(original.productId) ?: throw IllegalArgumentException("Product unavailable: ${original.productName}")
                require(product.quantity >= qty) { "Insufficient stock to return ${original.productName}" }
            }
            val grossLineReturn = BigDecimal.valueOf(original.lineTotal)
                .multiply(BigDecimal.valueOf(qty))
                .divide(BigDecimal.valueOf(original.quantity), 8, RoundingMode.HALF_UP)
            val netFactor = if (purchase.subtotal > 0L) BigDecimal.valueOf(purchase.grandTotal).divide(BigDecimal.valueOf(purchase.subtotal), 8, RoundingMode.HALF_UP) else BigDecimal.ZERO
            val amount = grossLineReturn.multiply(netFactor).setScale(0, RoundingMode.HALF_UP).longValueExact()
            Triple(original, qty, amount)
        }
        val total = prepared.sumOf { it.third }
        val returnId = database.returnsDao().insertPurchaseReturn(PurchaseReturnEntity(purchaseId = purchase.id, totalAmount = total, note = note, occurredAt = now))
        database.returnsDao().insertPurchaseReturnItems(prepared.map { (item, qty, amount) -> PurchaseReturnItemEntity(returnId = returnId, purchaseItemId = item.id, productId = item.productId, productName = item.productName, quantity = qty, unitCost = item.unitCost, lineTotal = amount) })
        prepared.forEach { (item, qty, _) -> item.productId?.let { products.adjustStock(it, -qty, now) } }
        returnId
    }

    /** Records an additional customer receipt against a saved invoice. */
    suspend fun receiveCustomerPayment(saleId: Long, amount: Long, note: String? = null) = database.withTransaction {
        require(amount > 0L) { "Payment must be greater than zero" }
        val sale = sales.getById(saleId) ?: throw IllegalArgumentException("Invoice not found")
        require(!sale.isCancelled) { "Cancelled invoices cannot receive payments" }
        require(amount <= sale.remainingBalance) { "Payment exceeds the remaining balance" }
        val now = System.currentTimeMillis()
        payments.insert(PartyPaymentEntity(paymentType = "CUSTOMER_RECEIPT", partyType = "CUSTOMER", partyId = sale.customerId, partyName = sale.customerName ?: "Walk-in", linkedSaleId = sale.id, amount = amount, note = note, occurredAt = now, updatedAt = now))
        sales.updatePaymentTotals(sale.id, sale.paidAmount + amount, sale.remainingBalance - amount, now)
    }

    /** Records a supplier payment against a saved purchase. */
    suspend fun paySupplier(purchaseId: Long, amount: Long, note: String? = null) = database.withTransaction {
        require(amount > 0L) { "Payment must be greater than zero" }
        val purchase = purchases.getById(purchaseId) ?: throw IllegalArgumentException("Purchase not found")
        require(amount <= purchase.remainingBalance) { "Payment exceeds the remaining balance" }
        val now = System.currentTimeMillis()
        payments.insert(PartyPaymentEntity(paymentType = "SUPPLIER_PAYMENT", partyType = "SUPPLIER", partyName = purchase.supplierName ?: "Supplier", linkedPurchaseId = purchase.id, amount = amount, note = note, occurredAt = now, updatedAt = now))
        purchases.updatePaymentTotals(purchase.id, purchase.paidAmount + amount, purchase.remainingBalance - amount, now)
    }

    /** Saves purchase and line items atomically, then increases stock in the same DB transaction. */
    suspend fun createPurchase(
        supplierId: Long?,
        supplierName: String?,
        lines: List<PurchaseDraftLine>,
        discount: Long,
        paidAmount: Long,
        occurredAt: Long = System.currentTimeMillis()
    ): Long = database.withTransaction {
        require(lines.isNotEmpty()) { "At least one purchase item is required" }
        require(discount >= 0L && paidAmount >= 0L) { "Discount and paid amount cannot be negative" }
        val prepared = lines.map { line ->
            require(line.quantity > 0.0) { "Item quantity must be greater than zero" }
            require(line.unitCost >= 0L) { "Unit cost cannot be negative" }
            val product = line.productId?.let { products.getById(it) }
            if (line.productId != null) require(product != null) { "A selected product no longer exists" }
            val amount = BigDecimal.valueOf(line.unitCost)
                .multiply(BigDecimal.valueOf(line.quantity))
                .setScale(0, RoundingMode.HALF_UP).longValueExact()
            Triple(line, product, amount)
        }
        val subtotal = prepared.sumOf { it.third }
        require(discount <= subtotal) { "Discount cannot exceed subtotal" }
        val total = subtotal - discount
        require(paidAmount <= total) { "Paid amount cannot exceed purchase total" }
        val now = System.currentTimeMillis()
        val purchaseId = purchases.insertPurchase(
            PurchaseEntity(
                supplierId = supplierId,
                supplierName = supplierName,
                subtotal = subtotal,
                discount = discount,
                grandTotal = total,
                paidAmount = paidAmount,
                remainingBalance = total - paidAmount,
                occurredAt = occurredAt,
                updatedAt = now
            )
        )
        purchases.insertItems(prepared.map { (line, product, amount) ->
            PurchaseItemEntity(
                purchaseId = purchaseId,
                productId = line.productId,
                productName = product?.name ?: line.productName,
                quantity = line.quantity,
                unitCost = line.unitCost,
                lineTotal = amount
            )
        })
        prepared.forEach { (line, product, _) ->
            if (product != null) products.adjustStock(product.id, line.quantity, now)
        }
        purchaseId
    }
}

data class SaleDraftLine(
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitPrice: Long
)

data class PurchaseDraftLine(
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitCost: Long
)
