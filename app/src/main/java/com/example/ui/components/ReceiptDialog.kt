package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.resolvePerItemDiscounts
import com.example.printer.PrinterConnectionState
import com.example.printer.PrinterSettings
import com.example.ui.theme.MonoReceiptStyle
import com.example.util.ReceiptImageSharer
import com.example.util.formatRupiah
import com.example.util.formatTimestamp
import com.example.util.printTransactionInvoice
import kotlinx.coroutines.launch

@Composable
fun ReceiptDialog(
    transaction: PosTransaction,
    store: StoreProfile,
    allowVoid: Boolean,
    printerSettings: PrinterSettings,
    printerConnectionState: PrinterConnectionState,
    isPrintingThermal: Boolean,
    onPrintThermal: () -> Unit,
    onOpenPrinterSettings: () -> Unit,
    onSettleUnpaid: (PosTransaction, PaymentMethod, Long) -> Unit,
    onVoidTransaction: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val printUnavailableMsg = stringResource(R.string.receipt_print_unavailable)
    val shareFailedMsg = stringResource(R.string.receipt_share_failed)
    var showVoidConfirm by remember { mutableStateOf(false) }
    var showSettleDialog by remember { mutableStateOf(false) }
    var isSharingImage by remember { mutableStateOf(false) }
    val status = TransactionStatus.fromCode(transaction.status)
    val isVoid = status == TransactionStatus.VOID
    val isUnpaid = status == TransactionStatus.UNPAID

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = when {
                        isVoid -> Icons.Filled.Block
                        isUnpaid -> Icons.Filled.Schedule
                        else -> Icons.Filled.CheckCircle
                    },
                    contentDescription = null,
                    tint = when {
                        isVoid -> MaterialTheme.colorScheme.error
                        isUnpaid -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        isVoid -> stringResource(R.string.receipt_void_badge)
                        isUnpaid -> stringResource(R.string.receipt_unpaid_badge)
                        else -> stringResource(R.string.receipt_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = when {
                        isVoid -> MaterialTheme.colorScheme.error
                        isUnpaid -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Thermal paper card
                val paperBg = Color(0xFFFFFDF8)
                val paperInk = Color(0xFF1F2421)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(paperBg, RoundedCornerShape(10.dp))
                        .padding(14.dp),
                ) {
                    Text(
                        text = store.storeName.ifBlank { "KasirKu" }.uppercase(),
                        style = MonoReceiptStyle.copy(fontWeight = FontWeight.Bold),
                        color = paperInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (store.address.isNotBlank()) {
                        Text(
                            text = store.address,
                            style = MonoReceiptStyle,
                            color = paperInk.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (store.phone.isNotBlank()) {
                        Text(
                            text = "Telp: ${store.phone}",
                            style = MonoReceiptStyle,
                            color = paperInk.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = paperInk.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "No: ${transaction.receiptNumber}",
                        style = MonoReceiptStyle,
                        color = paperInk,
                    )
                    Text(
                        text = "Tgl: ${formatTimestamp(transaction.createdAt)}",
                        style = MonoReceiptStyle,
                        color = paperInk,
                    )
                    if (transaction.saleMode == com.example.data.model.SaleMode.WHOLESALE.code) {
                        Text(
                            text = "Mode: GROSIR",
                            style = MonoReceiptStyle.copy(fontWeight = FontWeight.Bold),
                            color = paperInk,
                        )
                    }
                    if (isUnpaid) {
                        Text(
                            text = "Status: BELUM DIBAYAR",
                            style = MonoReceiptStyle.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFFB45309),
                        )
                    }
                    if (transaction.customerName.isNotBlank()) {
                        Text(
                            text = "Plg: ${transaction.customerName}",
                            style = MonoReceiptStyle,
                            color = paperInk,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = paperInk.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(8.dp))

                    val perItemDiscounts = remember(transaction) { transaction.resolvePerItemDiscounts() }
                    transaction.items.forEachIndexed { idx, item ->
                        val itemDisc = perItemDiscounts.getOrElse(idx) { 0L }
                        val itemNet = (item.subtotal - itemDisc).coerceAtLeast(0L)
                        Text(
                            text = item.name,
                            style = MonoReceiptStyle.copy(fontWeight = FontWeight.Medium),
                            color = paperInk,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "  ${item.quantity} x ${formatRupiah(item.unitPrice)}",
                                style = MonoReceiptStyle,
                                color = paperInk.copy(alpha = 0.8f),
                            )
                            Text(
                                text = formatRupiah(item.subtotal),
                                style = MonoReceiptStyle,
                                color = paperInk,
                            )
                        }
                        if (itemDisc > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "  Diskon -${formatRupiah(itemDisc)}",
                                    style = MonoReceiptStyle,
                                    color = Color(0xFFB45309),
                                )
                                Text(
                                    text = formatRupiah(itemNet),
                                    style = MonoReceiptStyle.copy(fontWeight = FontWeight.Medium),
                                    color = paperInk,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = paperInk.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(8.dp))

                    if (transaction.taxAmount > 0L) {
                        val afterDisc = (transaction.subtotal - transaction.discountAmount).coerceAtLeast(0L)
                        ReceiptLine("Subtotal", formatRupiah(afterDisc), paperInk)
                        ReceiptLine("Pajak/PPN", formatRupiah(transaction.taxAmount), paperInk)
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    ReceiptLine("TOTAL", formatRupiah(transaction.totalAmount), paperInk, bold = true)
                    ReceiptLine(
                        "Metode",
                        PaymentMethod.fromCode(transaction.paymentMethod).label,
                        paperInk,
                    )
                    if (transaction.paymentMethod == PaymentMethod.CASH.code) {
                        ReceiptLine("Tunai", formatRupiah(transaction.cashReceived), paperInk)
                        ReceiptLine("Kembali", formatRupiah(transaction.changeAmount), paperInk)
                    }
                    if (transaction.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Catatan: ${transaction.note}",
                            style = MonoReceiptStyle,
                            color = paperInk.copy(alpha = 0.78f),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = store.receiptFooter.ifBlank { "Terima kasih telah berbelanja!" },
                        style = MonoReceiptStyle,
                        color = paperInk.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Serrated bottom edge accent
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                ) {
                    val teeth = 22
                    val step = size.width / teeth
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        for (i in 0 until teeth) {
                            lineTo(i * step + step / 2f, size.height)
                            lineTo((i + 1) * step, 0f)
                        }
                        close()
                    }
                    drawPath(path = path, color = Color(0xFFFFFDF8))
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (isUnpaid && transaction.id.isNotBlank()) {
                    Button(
                        onClick = { showSettleDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settle_unpaid_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.receipt_settle_action))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Button(
                    onClick = {
                        if (printerSettings.hasSavedPrinter) {
                            onPrintThermal()
                        } else {
                            onOpenPrinterSettings()
                        }
                    },
                    enabled = !isPrintingThermal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("print_thermal_button"),
                ) {
                    if (isPrintingThermal) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (printerConnectionState is PrinterConnectionState.Connected) {
                                Icons.Filled.BluetoothConnected
                            } else {
                                Icons.AutoMirrored.Filled.ReceiptLong
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val targetPrinter = (printerConnectionState as? PrinterConnectionState.Connected)?.device?.name
                        ?: printerSettings.savedName.takeIf { it.isNotBlank() }
                    Text(
                        text = if (targetPrinter != null) {
                            "${stringResource(R.string.printer_print_thermal)} ($targetPrinter)"
                        } else {
                            "${stringResource(R.string.printer_print_thermal)} (${stringResource(R.string.printer_choose_device)})"
                        }
                    )
                }

                if (printerConnectionState is PrinterConnectionState.Error) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onOpenPrinterSettings,
                        modifier = Modifier.testTag("receipt_fix_printer_button"),
                    ) {
                        Text(
                            text = "${printerConnectionState.message} (${stringResource(R.string.printer_choose_device)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                FilledTonalButton(
                    onClick = {
                        val started = printTransactionInvoice(context, transaction, store)
                        if (!started) {
                            Toast.makeText(context, printUnavailableMsg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("print_invoice_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Print,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.receipt_print_invoice))
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        enabled = !isSharingImage,
                        onClick = {
                            scope.launch {
                                isSharingImage = true
                                val uriResult = ReceiptImageSharer.createReceiptImageUri(
                                    context = context,
                                    transaction = transaction,
                                    store = store,
                                )
                                isSharingImage = false
                                uriResult
                                    .onSuccess { uri ->
                                        ReceiptImageSharer.launchImageShareChooser(
                                            context = context,
                                            imageUri = uri,
                                            receiptNumber = transaction.receiptNumber,
                                        )
                                    }
                                    .onFailure {
                                        Toast.makeText(context, shareFailedMsg, Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("share_receipt_button"),
                    ) {
                        if (isSharingImage) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.receipt_share))
                    }

                    FilledTonalButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("close_receipt_button"),
                    ) {
                        Text(stringResource(R.string.receipt_close))
                    }
                }

                if (allowVoid && !isVoid && transaction.id.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { showVoidConfirm = true },
                        modifier = Modifier.testTag("void_transaction_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.receipt_void_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    if (showSettleDialog) {
        var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
        var cashInput by remember(transaction.id) { mutableStateOf(transaction.totalAmount.toString()) }
        val cashAmount = cashInput.toLongOrNull() ?: 0L
        val isValidSettle = selectedMethod != PaymentMethod.CASH || cashAmount >= transaction.totalAmount

        AlertDialog(
            onDismissRequest = { showSettleDialog = false },
            title = { Text("Lunasi Transaksi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${transaction.receiptNumber} • Tagihan ${formatRupiah(transaction.totalAmount)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(PaymentMethod.CASH, PaymentMethod.QRIS, PaymentMethod.TRANSFER).forEach { method ->
                            FilterChip(
                                selected = selectedMethod == method,
                                onClick = { selectedMethod = method },
                                label = { Text(method.label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (selectedMethod == PaymentMethod.CASH) {
                        OutlinedTextField(
                            value = cashInput,
                            onValueChange = { cashInput = it.filter { ch -> ch.isDigit() }.take(12) },
                            label = { Text(stringResource(R.string.checkout_cash_received)) },
                            prefix = { Text("Rp ") },
                            singleLine = true,
                            isError = !isValidSettle,
                            supportingText = if (!isValidSettle) {
                                { Text(stringResource(R.string.checkout_insufficient_cash)) }
                            } else {
                                {
                                    val change = (cashAmount - transaction.totalAmount).coerceAtLeast(0L)
                                    Text("Kembalian: ${formatRupiah(change)}")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settle_cash_input"),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = isValidSettle,
                    onClick = {
                        showSettleDialog = false
                        val paid = if (selectedMethod == PaymentMethod.CASH) cashAmount else transaction.totalAmount
                        onSettleUnpaid(transaction, selectedMethod, paid)
                    },
                    modifier = Modifier.testTag("confirm_settle_button"),
                ) {
                    Text("Tandai Lunas")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettleDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showVoidConfirm) {
        AlertDialog(
            onDismissRequest = { showVoidConfirm = false },
            title = { Text("Batalkan Transaksi?") },
            text = { Text("Transaksi ${transaction.receiptNumber} akan ditandai VOID dan tidak masuk omzet.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showVoidConfirm = false
                        onVoidTransaction(transaction.id)
                    }
                ) {
                    Text(stringResource(R.string.common_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoidConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun ReceiptLine(
    label: String,
    value: String,
    ink: Color,
    bold: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = if (bold) MonoReceiptStyle.copy(fontWeight = FontWeight.Bold) else MonoReceiptStyle,
            color = ink,
        )
        Text(
            text = value,
            style = if (bold) MonoReceiptStyle.copy(fontWeight = FontWeight.Bold) else MonoReceiptStyle,
            color = ink,
        )
    }
}
