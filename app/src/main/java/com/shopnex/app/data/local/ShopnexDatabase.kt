package com.shopnex.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProductEntity::class, CustomerEntity::class, SupplierEntity::class,
        ExpenseEntity::class, SaleEntity::class, SaleItemEntity::class,
        PurchaseEntity::class, PurchaseItemEntity::class, ShopProfileEntity::class, PartyPaymentEntity::class,
        SaleReturnEntity::class, SaleReturnItemEntity::class, PurchaseReturnEntity::class, PurchaseReturnItemEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class ShopnexDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun salesDao(): SalesDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun shopProfileDao(): ShopProfileDao
    abstract fun reportsDao(): ReportsDao
    abstract fun partyPaymentDao(): PartyPaymentDao
    abstract fun returnsDao(): ReturnsDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sale_items ADD COLUMN unitCostAtSale INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS party_payments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, paymentType TEXT NOT NULL, partyType TEXT NOT NULL, partyId INTEGER, partyName TEXT NOT NULL, linkedSaleId INTEGER, linkedPurchaseId INTEGER, amount INTEGER NOT NULL, note TEXT, occurredAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_party_payments_partyType ON party_payments(partyType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_party_payments_partyId ON party_payments(partyId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_party_payments_occurredAt ON party_payments(occurredAt)")
            }
        }
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS sale_returns (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, saleId INTEGER NOT NULL, invoiceNumber TEXT NOT NULL, totalAmount INTEGER NOT NULL, note TEXT, occurredAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_returns_saleId ON sale_returns(saleId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_returns_occurredAt ON sale_returns(occurredAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sale_return_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, returnId INTEGER NOT NULL, saleItemId INTEGER NOT NULL, productId INTEGER, productName TEXT NOT NULL, quantity REAL NOT NULL, unitPrice INTEGER NOT NULL, unitCostAtSale INTEGER NOT NULL, lineTotal INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_items_returnId ON sale_return_items(returnId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_items_saleItemId ON sale_return_items(saleItemId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_items_productId ON sale_return_items(productId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS purchase_returns (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, purchaseId INTEGER NOT NULL, totalAmount INTEGER NOT NULL, note TEXT, occurredAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_purchaseId ON purchase_returns(purchaseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_occurredAt ON purchase_returns(occurredAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS purchase_return_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, returnId INTEGER NOT NULL, purchaseItemId INTEGER NOT NULL, productId INTEGER, productName TEXT NOT NULL, quantity REAL NOT NULL, unitCost INTEGER NOT NULL, lineTotal INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_returnId ON purchase_return_items(returnId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_purchaseItemId ON purchase_return_items(purchaseItemId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_productId ON purchase_return_items(productId)")
            }
        }
        @Volatile private var INSTANCE: ShopnexDatabase? = null

        fun getInstance(context: Context): ShopnexDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                ShopnexDatabase::class.java,
                "shopnex.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
        }
    }
}
