package com.shopnex.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<ProductEntity>>
    @Query("SELECT * FROM products WHERE id = :id AND isDeleted = 0 LIMIT 1") suspend fun getById(id: Long): ProductEntity?
    @Query("SELECT * FROM products WHERE (barcode = :code OR qrCode = :code) AND isDeleted = 0 LIMIT 1") suspend fun findByScanCode(code: String): ProductEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(item: ProductEntity): Long
    @Update suspend fun update(item: ProductEntity)
    @Query("UPDATE products SET isDeleted = 1, updatedAt = :now, needsSync = 1 WHERE id = :id") suspend fun softDelete(id: Long, now: Long = System.currentTimeMillis())
    @Query("UPDATE products SET quantity = quantity + :delta, updatedAt = :now, needsSync = 1 WHERE id = :id") suspend fun adjustStock(id: Long, delta: Double, now: Long = System.currentTimeMillis())
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<CustomerEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(item: CustomerEntity): Long
    @Update suspend fun update(item: CustomerEntity)
    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1") suspend fun getById(id: Long): CustomerEntity?
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<SupplierEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(item: SupplierEntity): Long
    @Update suspend fun update(item: SupplierEntity)
    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1") suspend fun getById(id: Long): SupplierEntity?
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY occurredAt DESC") fun observeAll(): Flow<List<ExpenseEntity>>
    @Insert suspend fun insert(item: ExpenseEntity): Long
    @Update suspend fun update(item: ExpenseEntity)
    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE occurredAt BETWEEN :from AND :to") suspend fun totalBetween(from: Long, to: Long): Long
}

@Dao
interface SalesDao {
    @Query("SELECT * FROM sales WHERE isCancelled = 0 ORDER BY occurredAt DESC") fun observeAll(): Flow<List<SaleEntity>>
    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1") suspend fun getById(id: Long): SaleEntity?
    @Query("SELECT * FROM sales WHERE customerId = :customerId AND isCancelled = 0 ORDER BY occurredAt DESC") suspend fun getCustomerSales(customerId: Long): List<SaleEntity>
    @Query("SELECT * FROM sales WHERE invoiceNumber = :number LIMIT 1") suspend fun getByInvoiceNumber(number: String): SaleEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSale(item: SaleEntity): Long
    @Insert suspend fun insertItems(items: List<SaleItemEntity>)
    @Query("SELECT * FROM sale_items WHERE saleId = :saleId ORDER BY id") suspend fun getItems(saleId: Long): List<SaleItemEntity>
    @Query("SELECT * FROM sales WHERE occurredAt BETWEEN :from AND :to AND isCancelled = 0 ORDER BY occurredAt") fun observeBetween(from: Long, to: Long): Flow<List<SaleEntity>>
    @Query("SELECT COALESCE(SUM(grandTotal), 0) FROM sales WHERE occurredAt BETWEEN :from AND :to AND isCancelled = 0") suspend fun totalSalesBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(CAST(ROUND(si.quantity * si.unitCostAtSale) AS INTEGER)), 0) FROM sale_items si INNER JOIN sales s ON s.id = si.saleId WHERE s.occurredAt BETWEEN :from AND :to AND s.isCancelled = 0") suspend fun costOfGoodsSoldBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(paidAmount), 0) FROM sales WHERE occurredAt BETWEEN :from AND :to AND isCancelled = 0") suspend fun totalSalesPaidBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(remainingBalance), 0) FROM sales WHERE occurredAt BETWEEN :from AND :to AND isCancelled = 0") suspend fun totalReceivablesBetween(from: Long, to: Long): Long
    @Query("UPDATE sales SET isCancelled = 1, updatedAt = :now, needsSync = 1 WHERE id = :id") suspend fun cancel(id: Long, now: Long = System.currentTimeMillis())
    @Query("UPDATE sales SET paidAmount = :paid, remainingBalance = :balance, updatedAt = :now, needsSync = 1 WHERE id = :id") suspend fun updatePaymentTotals(id: Long, paid: Long, balance: Long, now: Long = System.currentTimeMillis())
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchases ORDER BY occurredAt DESC") fun observeAll(): Flow<List<PurchaseEntity>>
    @Insert suspend fun insertPurchase(item: PurchaseEntity): Long
    @Insert suspend fun insertItems(items: List<PurchaseItemEntity>)
    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId ORDER BY id") suspend fun getItems(purchaseId: Long): List<PurchaseItemEntity>
    @Query("SELECT * FROM purchases WHERE occurredAt BETWEEN :from AND :to ORDER BY occurredAt") fun observeBetween(from: Long, to: Long): Flow<List<PurchaseEntity>>
    @Query("SELECT COALESCE(SUM(grandTotal), 0) FROM purchases WHERE occurredAt BETWEEN :from AND :to") suspend fun totalPurchasesBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(paidAmount), 0) FROM purchases WHERE occurredAt BETWEEN :from AND :to") suspend fun totalPurchasesPaidBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(remainingBalance), 0) FROM purchases WHERE occurredAt BETWEEN :from AND :to") suspend fun totalPayablesBetween(from: Long, to: Long): Long
    @Query("UPDATE purchases SET paidAmount = :paid, remainingBalance = :balance, updatedAt = :now, needsSync = 1 WHERE id = :id") suspend fun updatePaymentTotals(id: Long, paid: Long, balance: Long, now: Long = System.currentTimeMillis())
    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1") suspend fun getById(id: Long): PurchaseEntity?
}

@Dao
interface ShopProfileDao {
    @Query("SELECT * FROM shop_profile WHERE id = 1 LIMIT 1") fun observe(): Flow<ShopProfileEntity?>
    @Query("SELECT * FROM shop_profile WHERE id = 1 LIMIT 1") suspend fun getCurrent(): ShopProfileEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(profile: ShopProfileEntity)
}

@Dao
interface ReportsDao {
    @Query("SELECT COUNT(*) FROM products WHERE isDeleted = 0") suspend fun activeProductCount(): Int
    @Query("SELECT COALESCE(SUM(quantity), 0) FROM products WHERE isDeleted = 0") suspend fun totalStockQuantity(): Double
    @Query("SELECT COUNT(*) FROM customers WHERE isDeleted = 0") suspend fun activeCustomerCount(): Int
    @Query("SELECT COUNT(*) FROM suppliers WHERE isDeleted = 0") suspend fun activeSupplierCount(): Int
}


@Dao
interface PartyPaymentDao {
    @Insert suspend fun insert(payment: PartyPaymentEntity): Long
    @Query("SELECT * FROM party_payments ORDER BY occurredAt DESC") fun observeAll(): Flow<List<PartyPaymentEntity>>
    @Query("SELECT COALESCE(SUM(amount), 0) FROM party_payments WHERE occurredAt BETWEEN :from AND :to AND paymentType = :type") suspend fun totalBetween(from: Long, to: Long, type: String): Long
}


@Dao
interface ReturnsDao {
    @Insert suspend fun insertSaleReturn(item: SaleReturnEntity): Long
    @Insert suspend fun insertSaleReturnItems(items: List<SaleReturnItemEntity>)
    @Insert suspend fun insertPurchaseReturn(item: PurchaseReturnEntity): Long
    @Insert suspend fun insertPurchaseReturnItems(items: List<PurchaseReturnItemEntity>)
    @Query("SELECT COALESCE(SUM(quantity), 0) FROM sale_return_items WHERE saleItemId = :saleItemId") suspend fun returnedSaleQuantity(saleItemId: Long): Double
    @Query("SELECT COALESCE(SUM(quantity), 0) FROM purchase_return_items WHERE purchaseItemId = :purchaseItemId") suspend fun returnedPurchaseQuantity(purchaseItemId: Long): Double
    @Query("SELECT COALESCE(SUM(totalAmount), 0) FROM sale_returns WHERE occurredAt BETWEEN :from AND :to") suspend fun salesReturnsBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(CAST(ROUND(quantity * unitCostAtSale) AS INTEGER)), 0) FROM sale_return_items sri INNER JOIN sale_returns sr ON sr.id = sri.returnId WHERE sr.occurredAt BETWEEN :from AND :to") suspend fun returnedCostBetween(from: Long, to: Long): Long
    @Query("SELECT COALESCE(SUM(totalAmount), 0) FROM purchase_returns WHERE occurredAt BETWEEN :from AND :to") suspend fun purchaseReturnsBetween(from: Long, to: Long): Long
    @Query("SELECT * FROM sale_returns ORDER BY occurredAt DESC") fun observeSaleReturns(): Flow<List<SaleReturnEntity>>
    @Query("SELECT * FROM purchase_returns ORDER BY occurredAt DESC") fun observePurchaseReturns(): Flow<List<PurchaseReturnEntity>>
}
