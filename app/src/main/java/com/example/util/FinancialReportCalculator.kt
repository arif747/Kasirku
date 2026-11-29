package com.example.util

import com.example.data.model.Expense
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.Product
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ReportPeriod(val label: String) {
    DAILY("Harian"),
    WEEKLY("Mingguan"),
    MONTHLY("Bulanan"),
}

data class PeriodBucket(
    val label: String,
    val revenue: Long,
    val transactionCount: Int,
)

data class TopProductStat(
    val name: String,
    val quantity: Long,
    val revenue: Long,
)

data class FinancialReportSummary(
    val period: ReportPeriod,
    val periodTitle: String,
    val netRevenue: Long,
    val grossSales: Long,
    val totalDiscount: Long,
    val totalTax: Long,
    val totalCostOfGoods: Long,
    val grossProfit: Long,
    val totalExpenses: Long,
    val netProfit: Long,
    val expenseCount: Int,
    val itemsMissingCostCount: Int,
    val completedCount: Int,
    val unpaidCount: Int,
    val unpaidAmount: Long,
    val voidCount: Int,
    val voidAmount: Long,
    val totalItemsSold: Long,
    val averageOrderValue: Long,
    val cashRevenue: Long,
    val cashCount: Int,
    val qrisRevenue: Long,
    val qrisCount: Int,
    val transferRevenue: Long,
    val transferCount: Int,
    val retailRevenue: Long,
    val retailCount: Int,
    val wholesaleRevenue: Long,
    val wholesaleCount: Int,
    val buckets: List<PeriodBucket>,
    val topProducts: List<TopProductStat>,
    val transactions: List<PosTransaction>,
    val expenses: List<Expense>,
)

object FinancialReportCalculator {

    private val idLocale = Locale.forLanguageTag("id-ID")

    fun computeRange(
        period: ReportPeriod,
        offset: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Pair<Long, Long> {
        val cal = Calendar.getInstance(timeZone, idLocale).apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        when (period) {
            ReportPeriod.DAILY -> {
                cal.add(Calendar.DAY_OF_YEAR, offset)
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_YEAR, 1)
                return start to cal.timeInMillis
            }

            ReportPeriod.WEEKLY -> {
                val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
                val daysSinceMonday = (dayOfWeek - Calendar.MONDAY + 7) % 7
                cal.add(Calendar.DAY_OF_YEAR, -daysSinceMonday + (offset * 7))
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_YEAR, 7)
                return start to cal.timeInMillis
            }

            ReportPeriod.MONTHLY -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, offset)
                val start = cal.timeInMillis
                cal.add(Calendar.MONTH, 1)
                return start to cal.timeInMillis
            }
        }
    }

    fun formatPeriodTitle(
        period: ReportPeriod,
        offset: Int,
        startMillis: Long,
        endMillisExclusive: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val startDate = Date(startMillis)
        return when (period) {
            ReportPeriod.DAILY -> {
                val fmt = SimpleDateFormat("EEE, dd MMM yyyy", idLocale).apply { this.timeZone = timeZone }
                val formatted = fmt.format(startDate)
                when (offset) {
                    0 -> "$formatted (Hari Ini)"
                    -1 -> "$formatted (Kemarin)"
                    else -> formatted
                }
            }

            ReportPeriod.WEEKLY -> {
                val endDate = Date(endMillisExclusive - 1L)
                val startFmt = SimpleDateFormat("dd MMM", idLocale).apply { this.timeZone = timeZone }
                val endFmt = SimpleDateFormat("dd MMM yyyy", idLocale).apply { this.timeZone = timeZone }
                val base = "${startFmt.format(startDate)} – ${endFmt.format(endDate)}"
                if (offset == 0) "$base (Minggu Ini)" else base
            }

            ReportPeriod.MONTHLY -> {
                val fmt = SimpleDateFormat("MMMM yyyy", idLocale).apply { this.timeZone = timeZone }
                val base = fmt.format(startDate)
                if (offset == 0) "$base (Bulan Ini)" else base
            }
        }
    }

    fun buildReport(
        transactions: List<PosTransaction>,
        period: ReportPeriod,
        offset: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        expenses: List<Expense> = emptyList(),
        productsById: Map<String, Product> = emptyMap(),
    ): FinancialReportSummary {
        val (startMillis, endMillis) = computeRange(period, offset, nowMillis, timeZone)
        val periodTitle = formatPeriodTitle(period, offset, startMillis, endMillis, timeZone)

        val inPeriod = transactions
            .filter { tx ->
                val ts = tx.createdAt?.toDate()?.time ?: return@filter false
                ts in startMillis until endMillis
            }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

        val expensesInPeriod = expenses
            .filter { exp ->
                val ts = exp.createdAt?.toDate()?.time ?: return@filter false
                ts in startMillis until endMillis
            }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

        val completed = inPeriod.filter {
            TransactionStatus.fromCode(it.status) == TransactionStatus.COMPLETED
        }
        val unpaid = inPeriod.filter {
            TransactionStatus.fromCode(it.status) == TransactionStatus.UNPAID
        }
        val voided = inPeriod.filter {
            TransactionStatus.fromCode(it.status) == TransactionStatus.VOID
        }

        val netRevenue = completed.sumOf { it.totalAmount }
        val grossSales = completed.sumOf { it.subtotal }
        val totalDiscount = completed.sumOf { it.discountAmount }
        val totalTax = completed.sumOf { it.taxAmount }
        val totalItemsSold = completed.sumOf { it.itemCount }
        val avgOrder = if (completed.isEmpty()) 0L else netRevenue / completed.size

        var totalCostOfGoods = 0L
        var itemsMissingCostCount = 0
        completed.forEach { tx ->
            tx.items.forEach { item ->
                val unitCost = if (item.costPrice > 0L) {
                    item.costPrice
                } else {
                    productsById[item.productId]?.costPrice ?: 0L
                }
                if (unitCost <= 0L) {
                    itemsMissingCostCount++
                } else {
                    totalCostOfGoods += (unitCost * item.quantity.coerceAtLeast(0L))
                }
            }
        }
        val salesAfterDiscount = (grossSales - totalDiscount).coerceAtLeast(0L)
        val grossProfit = salesAfterDiscount - totalCostOfGoods
        val totalExpenses = expensesInPeriod.sumOf { it.amount.coerceAtLeast(0L) }
        val netProfit = grossProfit - totalExpenses

        val cashTxs = completed.filter { PaymentMethod.fromCode(it.paymentMethod) == PaymentMethod.CASH }
        val qrisTxs = completed.filter { PaymentMethod.fromCode(it.paymentMethod) == PaymentMethod.QRIS }
        val transferTxs = completed.filter { PaymentMethod.fromCode(it.paymentMethod) == PaymentMethod.TRANSFER }

        val wholesaleTxs = completed.filter { SaleMode.fromCode(it.saleMode) == SaleMode.WHOLESALE }
        val retailTxs = completed.filter { SaleMode.fromCode(it.saleMode) != SaleMode.WHOLESALE }

        val buckets = buildBuckets(
            completedTransactions = completed,
            period = period,
            startMillis = startMillis,
            endMillisExclusive = endMillis,
            timeZone = timeZone,
        )

        val productAccumulator = linkedMapOf<String, Pair<Long, Long>>()
        completed.forEach { tx ->
            tx.items.forEach { item ->
                val key = item.name.ifBlank { "Produk" }
                val prev = productAccumulator[key] ?: (0L to 0L)
                productAccumulator[key] = (prev.first + item.quantity) to (prev.second + item.subtotal)
            }
        }
        val topProducts = productAccumulator.entries
            .map { (name, pair) -> TopProductStat(name = name, quantity = pair.first, revenue = pair.second) }
            .sortedByDescending { it.revenue }
            .take(5)

        return FinancialReportSummary(
            period = period,
            periodTitle = periodTitle,
            netRevenue = netRevenue,
            grossSales = grossSales,
            totalDiscount = totalDiscount,
            totalTax = totalTax,
            totalCostOfGoods = totalCostOfGoods,
            grossProfit = grossProfit,
            totalExpenses = totalExpenses,
            netProfit = netProfit,
            expenseCount = expensesInPeriod.size,
            itemsMissingCostCount = itemsMissingCostCount,
            completedCount = completed.size,
            unpaidCount = unpaid.size,
            unpaidAmount = unpaid.sumOf { it.totalAmount },
            voidCount = voided.size,
            voidAmount = voided.sumOf { it.totalAmount },
            totalItemsSold = totalItemsSold,
            averageOrderValue = avgOrder,
            cashRevenue = cashTxs.sumOf { it.totalAmount },
            cashCount = cashTxs.size,
            qrisRevenue = qrisTxs.sumOf { it.totalAmount },
            qrisCount = qrisTxs.size,
            transferRevenue = transferTxs.sumOf { it.totalAmount },
            transferCount = transferTxs.size,
            retailRevenue = retailTxs.sumOf { it.totalAmount },
            retailCount = retailTxs.size,
            wholesaleRevenue = wholesaleTxs.sumOf { it.totalAmount },
            wholesaleCount = wholesaleTxs.size,
            buckets = buckets,
            topProducts = topProducts,
            transactions = inPeriod,
            expenses = expensesInPeriod,
        )
    }

    private fun buildBuckets(
        completedTransactions: List<PosTransaction>,
        period: ReportPeriod,
        startMillis: Long,
        endMillisExclusive: Long,
        timeZone: TimeZone,
    ): List<PeriodBucket> {
        val cal = Calendar.getInstance(timeZone, idLocale)
        return when (period) {
            ReportPeriod.DAILY -> {
                val labels = listOf("Pagi\n00-11", "Siang\n11-15", "Sore\n15-19", "Malam\n19-24")
                val totals = LongArray(4)
                val counts = IntArray(4)
                completedTransactions.forEach { tx ->
                    val ts = tx.createdAt?.toDate()?.time ?: return@forEach
                    cal.timeInMillis = ts
                    val hour = cal.get(Calendar.HOUR_OF_DAY)
                    val idx = when {
                        hour < 11 -> 0
                        hour < 15 -> 1
                        hour < 19 -> 2
                        else -> 3
                    }
                    totals[idx] += tx.totalAmount
                    counts[idx]++
                }
                labels.indices.map { i ->
                    PeriodBucket(label = labels[i], revenue = totals[i], transactionCount = counts[i])
                }
            }

            ReportPeriod.WEEKLY -> {
                val labels = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
                val totals = LongArray(7)
                val counts = IntArray(7)
                val dayMillis = 24L * 60L * 60L * 1000L
                completedTransactions.forEach { tx ->
                    val ts = tx.createdAt?.toDate()?.time ?: return@forEach
                    val idx = ((ts - startMillis) / dayMillis).toInt().coerceIn(0, 6)
                    totals[idx] += tx.totalAmount
                    counts[idx]++
                }
                labels.indices.map { i ->
                    PeriodBucket(label = labels[i], revenue = totals[i], transactionCount = counts[i])
                }
            }

            ReportPeriod.MONTHLY -> {
                cal.timeInMillis = endMillisExclusive - 1L
                val daysInMonth = cal.get(Calendar.DAY_OF_MONTH)
                val weekCount = ((daysInMonth - 1) / 7) + 1
                val totals = LongArray(weekCount)
                val counts = IntArray(weekCount)
                completedTransactions.forEach { tx ->
                    val ts = tx.createdAt?.toDate()?.time ?: return@forEach
                    cal.timeInMillis = ts
                    val dom = cal.get(Calendar.DAY_OF_MONTH)
                    val idx = ((dom - 1) / 7).coerceIn(0, weekCount - 1)
                    totals[idx] += tx.totalAmount
                    counts[idx]++
                }
                (0 until weekCount).map { i ->
                    val startDay = i * 7 + 1
                    val endDay = minOf((i + 1) * 7, daysInMonth)
                    PeriodBucket(
                        label = "Mg ${i + 1}\n($startDay-$endDay)",
                        revenue = totals[i],
                        transactionCount = counts[i],
                    )
                }
            }
        }
    }

    fun buildShareableReportText(
        summary: FinancialReportSummary,
        store: StoreProfile,
    ): String = buildString {
        appendLine("================================")
        appendLine("LAPORAN KEUANGAN (${summary.period.label.uppercase(idLocale)})")
        appendLine(store.storeName.ifBlank { "KasirKu" }.uppercase(idLocale))
        appendLine("Periode : ${summary.periodTitle}")
        appendLine("================================")
        appendLine("Omzet Bersih     : ${formatRupiah(summary.netRevenue)}")
        appendLine("Penjualan Kotor  : ${formatRupiah(summary.grossSales)}")
        appendLine("Total Diskon     : -${formatRupiah(summary.totalDiscount)}")
        appendLine("Total Pajak      : ${formatRupiah(summary.totalTax)}")
        appendLine("Modal (HPP)      : ${formatRupiah(summary.totalCostOfGoods)}")
        appendLine("Laba Kotor       : ${formatRupiah(summary.grossProfit)}")
        appendLine("Pengeluaran (${summary.expenseCount}x): -${formatRupiah(summary.totalExpenses)}")
        appendLine("Laba Bersih      : ${formatRupiah(summary.netProfit)}")
        appendLine("Transaksi Sukses : ${summary.completedCount}x (${summary.totalItemsSold} item)")
        appendLine("Rata-rata Order  : ${formatRupiah(summary.averageOrderValue)}")
        if (summary.unpaidCount > 0) {
            appendLine("Belum Dibayar    : ${summary.unpaidCount}x (${formatRupiah(summary.unpaidAmount)})")
        }
        if (summary.voidCount > 0) {
            appendLine("Dibatalkan       : ${summary.voidCount}x (${formatRupiah(summary.voidAmount)})")
        }
        appendLine("--------------------------------")
        appendLine("RINCIAN PEMBAYARAN")
        appendLine("• Tunai    : ${formatRupiah(summary.cashRevenue)} (${summary.cashCount}x)")
        appendLine("• QRIS     : ${formatRupiah(summary.qrisRevenue)} (${summary.qrisCount}x)")
        appendLine("• Transfer : ${formatRupiah(summary.transferRevenue)} (${summary.transferCount}x)")
        appendLine("--------------------------------")
        appendLine("TIPE PENJUALAN")
        appendLine("• Eceran : ${formatRupiah(summary.retailRevenue)} (${summary.retailCount}x)")
        appendLine("• Grosir : ${formatRupiah(summary.wholesaleRevenue)} (${summary.wholesaleCount}x)")
        if (summary.topProducts.isNotEmpty()) {
            appendLine("--------------------------------")
            appendLine("PRODUK TERLARIS")
            summary.topProducts.forEachIndexed { index, item ->
                appendLine("${index + 1}. ${item.name} (${item.quantity}x) = ${formatRupiah(item.revenue)}")
            }
        }
        appendLine("================================")
    }
}
