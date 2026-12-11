package com.shopnex.app.reports

import com.shopnex.app.data.local.ShopnexDatabase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Date ranges are inclusive and use the device's local timezone. */
data class ReportRange(val fromEpochMillis: Long, val toEpochMillis: Long) {
    init { require(fromEpochMillis <= toEpochMillis) { "Start date must not be after end date" } }

    companion object {
        fun custom(from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): ReportRange {
            require(!to.isBefore(from)) { "End date must not be before start date" }
            val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            return ReportRange(start, end)
        }
        fun today(zone: ZoneId = ZoneId.systemDefault()): ReportRange = LocalDate.now(zone).let { custom(it, it, zone) }
        fun month(year: Int, month: Int, zone: ZoneId = ZoneId.systemDefault()): ReportRange {
            val first = LocalDate.of(year, month, 1)
            return custom(first, first.withDayOfMonth(first.lengthOfMonth()), zone)
        }
        fun year(year: Int, zone: ZoneId = ZoneId.systemDefault()): ReportRange =
            custom(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), zone)
    }
}

data class OfflineReportSummary(
    val range: ReportRange,
    val salesTotalPkr: Long,
    val salesPaidPkr: Long,
    val costOfGoodsSoldPkr: Long,
    val grossProfitPkr: Long,
    val salesReturnsPkr: Long,
    val purchaseReturnsPkr: Long,
    val customerReceiptsPkr: Long,
    val supplierPaymentsPkr: Long,
    val receivablesPkr: Long,
    val purchasesTotalPkr: Long,
    val purchasesPaidPkr: Long,
    val payablesPkr: Long,
    val expensesTotalPkr: Long,
    val activeProducts: Int,
    val stockQuantity: Double,
    val activeCustomers: Int,
    val activeSuppliers: Int
)

/** Runs entirely against the local Room database; it works without internet access. */
class OfflineReportService(private val database: ShopnexDatabase) {
    suspend fun summary(range: ReportRange): OfflineReportSummary {
        val sales = database.salesDao()
        val purchases = database.purchaseDao()
        val expenses = database.expenseDao()
        val reports = database.reportsDao()
        val returns = database.returnsDao()
        val salesReturns = returns.salesReturnsBetween(range.fromEpochMillis, range.toEpochMillis)
        val returnedCost = returns.returnedCostBetween(range.fromEpochMillis, range.toEpochMillis)
        return OfflineReportSummary(
            range = range,
            salesTotalPkr = sales.totalSalesBetween(range.fromEpochMillis, range.toEpochMillis) - salesReturns,
            salesPaidPkr = sales.totalSalesPaidBetween(range.fromEpochMillis, range.toEpochMillis),
            costOfGoodsSoldPkr = sales.costOfGoodsSoldBetween(range.fromEpochMillis, range.toEpochMillis) - returnedCost,
            grossProfitPkr = (sales.totalSalesBetween(range.fromEpochMillis, range.toEpochMillis) - salesReturns) - (sales.costOfGoodsSoldBetween(range.fromEpochMillis, range.toEpochMillis) - returnedCost),
            salesReturnsPkr = salesReturns,
            purchaseReturnsPkr = returns.purchaseReturnsBetween(range.fromEpochMillis, range.toEpochMillis),
            customerReceiptsPkr = database.partyPaymentDao().totalBetween(range.fromEpochMillis, range.toEpochMillis, "CUSTOMER_RECEIPT"),
            supplierPaymentsPkr = database.partyPaymentDao().totalBetween(range.fromEpochMillis, range.toEpochMillis, "SUPPLIER_PAYMENT"),
            receivablesPkr = sales.totalReceivablesBetween(range.fromEpochMillis, range.toEpochMillis),
            purchasesTotalPkr = purchases.totalPurchasesBetween(range.fromEpochMillis, range.toEpochMillis) - returns.purchaseReturnsBetween(range.fromEpochMillis, range.toEpochMillis),
            purchasesPaidPkr = purchases.totalPurchasesPaidBetween(range.fromEpochMillis, range.toEpochMillis),
            payablesPkr = purchases.totalPayablesBetween(range.fromEpochMillis, range.toEpochMillis),
            expensesTotalPkr = expenses.totalBetween(range.fromEpochMillis, range.toEpochMillis),
            activeProducts = reports.activeProductCount(),
            stockQuantity = reports.totalStockQuantity(),
            activeCustomers = reports.activeCustomerCount(),
            activeSuppliers = reports.activeSupplierCount()
        )
    }
}
