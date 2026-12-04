package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Expense
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.Product
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.UiState
import com.example.ui.components.FinancialReportContent
import com.example.ui.theme.MonoPriceStyle
import com.example.util.formatRupiah
import com.example.util.formatTimestamp
import com.example.util.isToday
import com.example.util.printTransactionInvoice

private enum class HistorySubTab(val labelRes: Int) {
    TRANSACTIONS(R.string.history_tab_transactions),
    REPORTS(R.string.history_tab_reports),
}

private enum class HistoryFilter(val label: String) {
    ALL("Semua"),
    UNPAID("Belum Dibayar"),
    TODAY("Hari Ini"),
    COMPLETED("Selesai"),
    VOID("Dibatalkan"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    transactionsState: UiState<List<PosTransaction>>,
    storeProfile: StoreProfile,
    onSelectTransaction: (PosTransaction) -> Unit,
    onOpenScanResi: () -> Unit,
    expensesState: UiState<List<Expense>> = UiState.Success(emptyList()),
    productsById: Map<String, Product> = emptyMap(),
    isSaving: Boolean = false,
    reportsJumpCounter: Int = 0,
    onDeleteTransaction: (PosTransaction) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onOpenExpenses: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var activeSubTab by rememberSaveable { mutableStateOf(HistorySubTab.TRANSACTIONS) }
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var transactionPendingDelete by remember { mutableStateOf<PosTransaction?>(null) }

    LaunchedEffect(reportsJumpCounter) {
        if (reportsJumpCounter > 0) {
            activeSubTab = HistorySubTab.REPORTS
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = onOpenScanResi,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("scan_resi_history_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.DocumentScanner,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.scan_resi_button))
            }
        }

        PrimaryTabRow(selectedTabIndex = activeSubTab.ordinal) {
            HistorySubTab.entries.forEach { tab ->
                val selected = activeSubTab == tab
                Tab(
                    selected = selected,
                    onClick = { activeSubTab = tab },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (tab == HistorySubTab.TRANSACTIONS) {
                                    Icons.AutoMirrored.Filled.ReceiptLong
                                } else {
                                    Icons.Filled.Assessment
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(stringResource(tab.labelRes))
                        }
                    },
                    modifier = Modifier.testTag(
                        if (tab == HistorySubTab.TRANSACTIONS) "history_subtab_transactions"
                        else "history_subtab_reports"
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (transactionsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = transactionsState.message,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            is UiState.Success -> {
                val allTransactions = transactionsState.data
                val allExpenses = (expensesState as? UiState.Success)?.data.orEmpty()

                if (activeSubTab == HistorySubTab.REPORTS) {
                    FinancialReportContent(
                        transactions = allTransactions,
                        storeProfile = storeProfile,
                        onSelectTransaction = onSelectTransaction,
                        expenses = allExpenses,
                        productsById = productsById,
                        onOpenExpenses = onOpenExpenses,
                    )
                } else {
                    val todayCompleted = remember(allTransactions) {
                        allTransactions.filter {
                            isToday(it.createdAt) && TransactionStatus.fromCode(it.status) == TransactionStatus.COMPLETED
                        }
                    }
                    val todayRevenue = remember(todayCompleted) {
                        todayCompleted.sumOf { it.totalAmount }
                    }
                    val avgOrder = remember(todayCompleted, todayRevenue) {
                        if (todayCompleted.isEmpty()) 0L else todayRevenue / todayCompleted.size
                    }
                    val cashToday = remember(todayCompleted) {
                        todayCompleted.filter { it.paymentMethod == PaymentMethod.CASH.code }.sumOf { it.totalAmount }
                    }
                    val nonCashToday = remember(todayRevenue, cashToday) {
                        (todayRevenue - cashToday).coerceAtLeast(0L)
                    }
                    val unpaidAll = remember(allTransactions) {
                        allTransactions.filter {
                            TransactionStatus.fromCode(it.status) == TransactionStatus.UNPAID
                        }
                    }
                    val unpaidTotal = remember(unpaidAll) { unpaidAll.sumOf { it.totalAmount } }

                    // Today's Omzet Hero Gradient Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.history_today_revenue),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                                Surface(
                                    color = Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { activeSubTab = HistorySubTab.REPORTS }
                                        .testTag("open_reports_shortcut"),
                                ) {
                                    Text(
                                        text = "Laporan Lengkap →",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            Text(
                                text = formatRupiah(todayRevenue),
                                style = MonoPriceStyle.copy(
                                    fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = Color.White,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                MiniHeroMetric(
                                    label = stringResource(R.string.history_today_tx),
                                    value = "${todayCompleted.size}x",
                                    modifier = Modifier.weight(1f),
                                )
                                MiniHeroMetric(
                                    label = stringResource(R.string.history_avg_order),
                                    value = formatRupiah(avgOrder),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                MiniHeroMetric(
                                    label = "Tunai",
                                    value = formatRupiah(cashToday),
                                    modifier = Modifier.weight(1f),
                                )
                                MiniHeroMetric(
                                    label = "QRIS / Transfer",
                                    value = formatRupiah(nonCashToday),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    if (unpaidAll.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { filter = HistoryFilter.UNPAID }
                                .testTag("unpaid_alert_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.history_unpaid_banner,
                                        unpaidAll.size,
                                        formatRupiah(unpaidTotal),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "Lihat →",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(HistoryFilter.entries) { item ->
                            val chipLabel = if (item == HistoryFilter.UNPAID && unpaidAll.isNotEmpty()) {
                                "${item.label} (${unpaidAll.size})"
                            } else {
                                item.label
                            }
                            FilterChip(
                                selected = filter == item,
                                onClick = { filter = item },
                                label = { Text(chipLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (item == HistoryFilter.UNPAID) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    selectedLabelColor = if (item == HistoryFilter.UNPAID) {
                                        MaterialTheme.colorScheme.onTertiary
                                    } else {
                                        MaterialTheme.colorScheme.onPrimary
                                    },
                                ),
                                modifier = Modifier.testTag("history_filter_${item.name.lowercase()}"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val filtered = remember(allTransactions, filter) {
                        when (filter) {
                            HistoryFilter.ALL -> allTransactions
                            HistoryFilter.UNPAID -> allTransactions.filter {
                                TransactionStatus.fromCode(it.status) == TransactionStatus.UNPAID
                            }
                            HistoryFilter.TODAY -> allTransactions.filter { isToday(it.createdAt) }
                            HistoryFilter.COMPLETED -> allTransactions.filter {
                                TransactionStatus.fromCode(it.status) == TransactionStatus.COMPLETED
                            }
                            HistoryFilter.VOID -> allTransactions.filter {
                                TransactionStatus.fromCode(it.status) == TransactionStatus.VOID
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Daftar Transaksi (${filtered.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (allTransactions.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearConfirm = true },
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("clear_history_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.history_clear_all),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.history_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.history_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filtered, key = { it.id }) { tx ->
                                TransactionHistoryCard(
                                    tx = tx,
                                    storeProfile = storeProfile,
                                    deleteEnabled = !isSaving,
                                    onClick = { onSelectTransaction(tx) },
                                    onDeleteClick = { transactionPendingDelete = tx },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.history_clear_confirm_title)) },
            text = { Text(stringResource(R.string.history_clear_confirm_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_history_button"),
                ) {
                    Text(stringResource(R.string.history_clear_all), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val pendingDelete = transactionPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { transactionPendingDelete = null },
            title = { Text(stringResource(R.string.history_delete_one_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.history_delete_one_desc,
                        pendingDelete.receiptNumber,
                        formatRupiah(pendingDelete.totalAmount),
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        transactionPendingDelete = null
                        onDeleteTransaction(pendingDelete)
                    },
                    modifier = Modifier.testTag("confirm_delete_tx_button"),
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { transactionPendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun MiniHeroMetric(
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
                color = Color.White.copy(alpha = 0.8f),
            )
            Text(
                text = value,
                style = MonoPriceStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                color = Color.White,
            )
        }
    }
}

@Composable
fun TransactionHistoryCard(
    tx: PosTransaction,
    storeProfile: StoreProfile,
    deleteEnabled: Boolean = true,
    onClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val printUnavailableMsg = stringResource(R.string.receipt_print_unavailable)
    val txStatus = TransactionStatus.fromCode(tx.status)
    val isVoid = txStatus == TransactionStatus.VOID
    val isUnpaid = txStatus == TransactionStatus.UNPAID
    val methodLabel = PaymentMethod.fromCode(tx.paymentMethod).label

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isUnpaid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.medium,
            )
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("tx_card_${tx.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 10.dp, end = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tx.receiptNumber,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Surface(
                        color = when {
                            isVoid -> MaterialTheme.colorScheme.errorContainer
                            isUnpaid -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = when {
                                isVoid -> "VOID"
                                isUnpaid -> "BELUM DIBAYAR"
                                else -> methodLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isVoid -> MaterialTheme.colorScheme.onErrorContainer
                                isUnpaid -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (tx.saleMode == SaleMode.WHOLESALE.code) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = "GROSIR",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = buildString {
                        append(formatTimestamp(tx.createdAt))
                        append(" • ${tx.itemCount} item")
                        if (tx.customerName.isNotBlank()) append(" • ${tx.customerName}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatRupiah(tx.totalAmount),
                    style = MonoPriceStyle,
                    color = when {
                        isVoid -> MaterialTheme.colorScheme.error
                        isUnpaid -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.padding(end = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val started = printTransactionInvoice(context, tx, storeProfile)
                            if (!started) {
                                Toast.makeText(context, printUnavailableMsg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("print_tx_${tx.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Print,
                            contentDescription = "Cetak Invoice ${tx.receiptNumber}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onDeleteClick != null && tx.id.isNotBlank()) {
                        IconButton(
                            onClick = onDeleteClick,
                            enabled = deleteEnabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_tx_${tx.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Hapus Transaksi ${tx.receiptNumber}",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
