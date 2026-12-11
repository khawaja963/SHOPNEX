package com.shopnex.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** All amounts are stored as integer PKR to avoid floating-point rounding errors. */
@Entity(tableName = "products", indices = [Index(value = ["barcode"], unique = true), Index(value = ["qrCode"], unique = true)])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val barcode: String? = null,
    val qrCode: String? = null,
    val quantity: Double = 0.0,
    val purchasePrice: Long = 0,
    val salePrice: Long = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true,
    val isDeleted: Boolean = false
)

@Entity(tableName = "customers", indices = [Index(value = ["phone"])])
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true,
    val isDeleted: Boolean = false
)

@Entity(tableName = "suppliers", indices = [Index(value = ["phone"])])
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true,
    val isDeleted: Boolean = false
)

@Entity(tableName = "expenses", indices = [Index("occurredAt")])
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Long,
    val note: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true
)

@Entity(tableName = "sales", indices = [Index("invoiceNumber", unique = true), Index("occurredAt"), Index("customerId")])
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: String,
    val customerId: Long? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val subtotal: Long,
    val discount: Long = 0,
    val grandTotal: Long,
    val paidAmount: Long = 0,
    val remainingBalance: Long,
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true,
    val isCancelled: Boolean = false
)

@Entity(tableName = "sale_items", indices = [Index("saleId"), Index("productId")])
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitPrice: Long,
    val lineTotal: Long,
    /** Purchase cost snapshot at sale time for historical gross-profit reporting. */
    @ColumnInfo(defaultValue = "0") val unitCostAtSale: Long = 0
)

@Entity(tableName = "purchases", indices = [Index("occurredAt"), Index("supplierId")])
data class PurchaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long? = null,
    val supplierName: String? = null,
    val subtotal: Long,
    val discount: Long = 0,
    val grandTotal: Long,
    val paidAmount: Long = 0,
    val remainingBalance: Long,
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true
)

@Entity(tableName = "purchase_items", indices = [Index("purchaseId"), Index("productId")])
data class PurchaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long,
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitCost: Long,
    val lineTotal: Long
)

@Entity(tableName = "shop_profile")
data class ShopProfileEntity(
    @PrimaryKey val id: Int = 1,
    val shopName: String = "",
    val logoPath: String? = null,
    val address: String? = null,
    val mobileNumber: String? = null,
    val showShopNameOnInvoice: Boolean = true,
    val showLogoOnInvoice: Boolean = true,
    val showAddressOnInvoice: Boolean = true,
    val showMobileOnInvoice: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)


@Entity(tableName = "party_payments", indices = [Index("partyType"), Index("partyId"), Index("occurredAt")])
data class PartyPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** CUSTOMER_RECEIPT or SUPPLIER_PAYMENT */
    val paymentType: String,
    val partyType: String,
    val partyId: Long? = null,
    val partyName: String,
    val linkedSaleId: Long? = null,
    val linkedPurchaseId: Long? = null,
    val amount: Long,
    val note: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)


@Entity(tableName = "sale_returns", indices = [Index("saleId"), Index("occurredAt")])
data class SaleReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val invoiceNumber: String,
    val totalAmount: Long,
    val note: String? = null,
    val occurredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sale_return_items", indices = [Index("returnId"), Index("saleItemId"), Index("productId")])
data class SaleReturnItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val returnId: Long,
    val saleItemId: Long,
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitPrice: Long,
    val unitCostAtSale: Long,
    val lineTotal: Long
)

@Entity(tableName = "purchase_returns", indices = [Index("purchaseId"), Index("occurredAt")])
data class PurchaseReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long,
    val totalAmount: Long,
    val note: String? = null,
    val occurredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "purchase_return_items", indices = [Index("returnId"), Index("purchaseItemId"), Index("productId")])
data class PurchaseReturnItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val returnId: Long,
    val purchaseItemId: Long,
    val productId: Long? = null,
    val productName: String,
    val quantity: Double,
    val unitCost: Long,
    val lineTotal: Long
)
