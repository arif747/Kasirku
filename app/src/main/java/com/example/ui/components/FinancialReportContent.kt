package com.example.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Expense
import com.example.data.model.PosTransaction
import com.example.data.model.Product
import com.example.data.model.StoreProfile
import com.example.ui.screens.TransactionHistoryCard
import com.example.ui.theme.MonoPriceStyle
import com.example.util.FinancialReportCalculator
import com.example.util.FinancialReportSummary
import com.example.util.PeriodBucket
import com.example.util.ReportPeriod
import com.example.util.formatRupiah
import com.example.util.printFinancialReport

@Composable
fun FinancialReportContent(
    transactions: List<PosTransaction>,
    storeProfile: StoreProfile,
    onSelectTransaction: (PosTransaction) -> Unit,
    expenses: List<Expense> = emptyList(),
    productsById: Map<String, Product> = emptyMap(),
    onOpenExpenses: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val printUnavailableMsg = stringResource(R.string.receipt_print_unavailable)
    var period by remember { mutableStateOf(ReportPeriod.DAILY) }
    var periodOffset by remember { mutableIntStateOf(0) }

    val summary = remember(transactions, expenses, productsById, period, periodOffset) {
        FinancialReportCalculator.buildReport(
            transactions = transactions,
            period = period,
            offset = periodOffset,
            expenses = expenses,
            productsById = productsById,
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Period selector (Harian / Mingguan / Bulanan)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReportPeriod.entries.forEach { item ->
                    val selected = period == item
                    FilterChip(
                        selected = selected,
                        onClick = {
                            period = item
                            periodOffset = 0
                        },
                        label = {
                            Text(
                                text = item.label,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_period_${item.name}"),
                    )
                }
            }
        }

        // Date Range Navigator
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { periodOffset -= 1 },
                        modifier = Modifier.testTag("report_prev_period_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Periode Sebelumnya",
                        )
                    }

                    Text(
                        text = summary.periodTitle,
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(
                        onClick = { if (periodOffset < 0) periodOffset += 1 },
                        enabled = periodOffset < 0,
                        modifier = Modifier.testTag("report_next_period_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Periode Berikutnya",
                        )
                    }
                }
            }
        }

        // Hero Net Revenue Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary,
                            )
                        )
                    )
                    .padding(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${stringResource(R.string.report_net_revenue)} (${summary.period.label})",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                    Text(
                        text = formatRupiah(summary.netRevenue),
                        style = MonoPriceStyle.copy(
                            fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ReportHeroMetric(
                            label = "Transaksi Sukses",
                            value = "${summary.completedCount}x",
                            modifier = Modifier.weight(1f),
                        )
                        ReportHeroMetric(
                            label = "Item Terjual",
                            value = "${summary.totalItemsSold} pcs",
                            modifier = Modifier.weight(1f),
                        )
                        ReportHeroMetric(
                            label = "Rata-rata",
                            value = formatRupiah(summary.averageOrderValue),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Export Actions (Cetak Laporan & Bagikan)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val started = printFinancialReport(context, summary, storeProfile)
                        if (!started) {
                            Toast.makeText(context, printUnavailableMsg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("print_report_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Print,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.report_print_pdf), maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        val text = FinancialReportCalculator.buildShareableReportText(summary, storeProfile)
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Bagikan Laporan Keuangan"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("share_report_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.report_share_summary), maxLines = 1)
                }
            }
        }

        // Laba Kotor & Laba Bersih Card
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    .testTag("report_profit_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Laba Kotor & Laba Bersih",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.report_gross_profit),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = formatRupiah(summary.grossProfit),
                                    style = MonoPriceStyle.copy(fontWeight = FontWeight.Bold),
                                    color = if (summary.grossProfit >= 0L) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val netPositive = summary.netProfit >= 0L
                        Surface(
                            color = if (netPositive) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.report_net_profit),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (netPositive) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = formatRupiah(summary.netProfit),
                                    style = MonoPriceStyle.copy(fontWeight = FontWeight.Bold),
                                    color = if (netPositive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    FinancialLine(
                        label = stringResource(R.string.report_cogs),
                        value = formatRupiah(summary.totalCostOfGoods),
                    )
                    FinancialLine(
                        label = "${stringResource(R.string.report_expenses)} (${summary.expenseCount}x)",
                        value = "-${formatRupiah(summary.totalExpenses)}",
                        valueColor = if (summary.totalExpenses > 0L) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )

                    if (summary.itemsMissingCostCount > 0) {
                        Text(
                            text = "${summary.itemsMissingCostCount} item terjual belum memiliki harga modal (HPP dihitung Rp 0).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FilledTonalButton(
                        onClick = onOpenExpenses,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_open_expenses_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Receipt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Catat / Kelola Pengeluaran")
                    }
                }
            }
        }

        // Revenue Trend Chart
        item {
            ReportTrendChartCard(
                buckets = summary.buckets,
                period = summary.period,
            )
        }

        // Financial Summary Breakdown (Gross, Discount, Tax, Void)
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Rincian Keuangan",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_gross_sales),
                        value = formatRupiah(summary.grossSales),
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_total_discount),
                        value = "-${formatRupiah(summary.totalDiscount)}",
                        valueColor = MaterialTheme.colorScheme.tertiary,
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_total_tax),
                        value = formatRupiah(summary.totalTax),
                    )
                    HorizontalDivider()
                    FinancialLine(
                        label = stringResource(R.string.report_net_revenue),
                        value = formatRupiah(summary.netRevenue),
                        bold = true,
                        valueColor = MaterialTheme.colorScheme.primary,
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_cogs),
                        value = formatRupiah(summary.totalCostOfGoods),
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_gross_profit),
                        value = formatRupiah(summary.grossProfit),
                        bold = true,
                        valueColor = MaterialTheme.colorScheme.primary,
                    )
                    FinancialLine(
                        label = "${stringResource(R.string.report_expenses)} (${summary.expenseCount}x)",
                        value = "-${formatRupiah(summary.totalExpenses)}",
                        valueColor = MaterialTheme.colorScheme.error,
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_net_profit),
                        value = formatRupiah(summary.netProfit),
                        bold = true,
                        valueColor = if (summary.netProfit >= 0L) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                    HorizontalDivider()
                    FinancialLine(
                        label = stringResource(R.string.report_unpaid_summary),
                        value = "${summary.unpaidCount}x (${formatRupiah(summary.unpaidAmount)})",
                        valueColor = if (summary.unpaidCount > 0) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    FinancialLine(
                        label = stringResource(R.string.report_void_summary),
                        value = "${summary.voidCount}x (${formatRupiah(summary.voidAmount)})",
                        valueColor = if (summary.voidCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        // Payment Method Breakdown
        item {
            PaymentBreakdownCard(summary = summary)
        }

        // Retail vs Wholesale Breakdown
        item {
            ModeBreakdownCard(summary = summary)
        }

        // Top Products
        if (summary.topProducts.isNotEmpty()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.report_top_products),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        summary.topProducts.forEachIndexed { index, item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = "#${index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${item.quantity} terjual",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    text = formatRupiah(item.revenue),
                                    style = MonoPriceStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Empty state or Period Transactions Header
        if (summary.transactions.isEmpty()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Assessment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.report_empty_period),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = "Daftar Invoice Periode Ini (${summary.transactions.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(summary.transactions, key = { "rep_${it.id}" }) { tx ->
                TransactionHistoryCard(
                    tx = tx,
                    storeProfile = storeProfile,
                    onClick = { onSelectTransaction(tx) },
                )
            }
        }
    }
}

@Composable
private fun ReportHeroMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MonoPriceStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReportTrendChartCard(
    buckets: List<PeriodBucket>,
    period: ReportPeriod,
) {
    val maxRevenue = remember(buckets) {
        buckets.maxOfOrNull { it.revenue }?.coerceAtLeast(1L) ?: 1L
    }
    val hasData = remember(buckets) { buckets.any { it.revenue > 0L } }
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.report_trend_title)} (${period.label})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (hasData) {
                    Text(
                        text = "Puncak: ${formatRupiah(maxRevenue)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (buckets.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                ) {
                    val count = buckets.size
                    val slotWidth = size.width / count
                    val barWidth = (slotWidth * 0.56f).coerceAtLeast(10f)
                    val topPad = 8f
                    val chartHeight = (size.height - topPad).coerceAtLeast(1f)

                    buckets.forEachIndexed { index, bucket ->
                        val left = index * slotWidth + (slotWidth - barWidth) / 2f
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(left, topPad),
                            size = Size(barWidth, chartHeight),
                            cornerRadius = CornerRadius(12f, 12f),
                        )

                        if (bucket.revenue > 0L) {
                            val ratio = (bucket.revenue.toFloat() / maxRevenue.toFloat()).coerceIn(0.06f, 1f)
                            val barHeight = chartHeight * ratio
                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(left, size.height - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(12f, 12f),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    buckets.forEach { bucket ->
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentBreakdownCard(summary: FinancialReportSummary) {
    val total = summary.netRevenue.coerceAtLeast(1L)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.report_payment_breakdown),
                style = MaterialTheme.typography.titleMedium,
            )
            BreakdownProgressRow(
                icon = Icons.Filled.Payments,
                label = "Tunai (${summary.cashCount}x)",
                amount = summary.cashRevenue,
                fraction = if (summary.netRevenue > 0L) summary.cashRevenue.toFloat() / total else 0f,
                color = MaterialTheme.colorScheme.primary,
            )
            BreakdownProgressRow(
                icon = Icons.Filled.QrCode2,
                label = "QRIS (${summary.qrisCount}x)",
                amount = summary.qrisRevenue,
                fraction = if (summary.netRevenue > 0L) summary.qrisRevenue.toFloat() / total else 0f,
                color = MaterialTheme.colorScheme.secondary,
            )
            BreakdownProgressRow(
                icon = Icons.Filled.SwapHoriz,
                label = "Transfer (${summary.transferCount}x)",
                amount = summary.transferRevenue,
                fraction = if (summary.netRevenue > 0L) summary.transferRevenue.toFloat() / total else 0f,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun ModeBreakdownCard(summary: FinancialReportSummary) {
    val total = summary.netRevenue.coerceAtLeast(1L)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.report_mode_breakdown),
                style = MaterialTheme.typography.titleMedium,
            )
            BreakdownProgressRow(
                icon = Icons.Filled.Storefront,
                label = "Eceran (${summary.retailCount}x)",
                amount = summary.retailRevenue,
                fraction = if (summary.netRevenue > 0L) summary.retailRevenue.toFloat() / total else 0f,
                color = MaterialTheme.colorScheme.primary,
            )
            BreakdownProgressRow(
                icon = Icons.Filled.LocalShipping,
                label = "Grosir (${summary.wholesaleCount}x)",
                amount = summary.wholesaleRevenue,
                fraction = if (summary.netRevenue > 0L) summary.wholesaleRevenue.toFloat() / total else 0f,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun BreakdownProgressRow(
    icon: ImageVector,
    label: String,
    amount: Long,
    fraction: Float,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = formatRupiah(amount),
                style = MonoPriceStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun FinancialLine(
    label: String,
    value: String,
    bold: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (bold) MonoPriceStyle.copy(fontWeight = FontWeight.Bold) else MonoPriceStyle,
            color = valueColor,
        )
    }
}
