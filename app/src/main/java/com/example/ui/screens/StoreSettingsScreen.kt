package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.signOut
import com.example.data.model.StoreProfile
import com.example.printer.PrinterConnectionState
import com.example.printer.PrinterSettings
import com.example.printer.ThermalPaperWidth
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemePalette
import com.example.util.LastBackupInfo
import com.example.util.formatRupiah
import com.example.util.formatTimestamp
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoreSettingsScreen(
    storeProfile: StoreProfile,
    isLocalMode: Boolean,
    isSaving: Boolean,
    themePalette: AppThemePalette,
    themeMode: AppThemeMode,
    printerSettings: PrinterSettings,
    printerConnectionState: PrinterConnectionState,
    isPrintingThermal: Boolean,
    onThemePaletteChange: (AppThemePalette) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onPaperWidthChange: (ThermalPaperWidth) -> Unit,
    onAutoCutChange: (Boolean) -> Unit,
    onOpenPrinterPicker: () -> Unit,
    onDisconnectPrinter: () -> Unit,
    onTestPrint: () -> Unit,
    onSaveProfile: (StoreProfile) -> Unit,
    onSwitchToGoogleAuth: () -> Unit,
    todayExpensesTotal: Long = 0L,
    expenseCount: Int = 0,
    productCount: Int = 0,
    transactionCount: Int = 0,
    lastBackupInfo: LastBackupInfo? = null,
    onOpenExpenses: () -> Unit = {},
    onOpenReports: () -> Unit = {},
    onOpenScanResi: () -> Unit = {},
    onOpenBackupDialog: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onShareBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val user = if (isLocalMode) null else Firebase.auth.currentUser

    var storeName by remember(storeProfile) { mutableStateOf(storeProfile.storeName) }
    var address by remember(storeProfile) { mutableStateOf(storeProfile.address) }
    var phone by remember(storeProfile) { mutableStateOf(storeProfile.phone) }
    var taxText by remember(storeProfile) {
        mutableStateOf(if (storeProfile.taxPercent > 0.0) storeProfile.taxPercent.toString() else "0")
    }
    var receiptFooter by remember(storeProfile) { mutableStateOf(storeProfile.receiptFooter) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.store_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            // Menu Lainnya Hub (Pengeluaran, Laporan Laba Rugi, Scan Resi, Printer Bluetooth)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.other_menu_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    OtherMenuActionRow(
                        icon = Icons.Filled.Receipt,
                        title = stringResource(R.string.other_menu_expenses),
                        subtitle = if (expenseCount > 0) {
                            "Hari ini: ${formatRupiah(todayExpensesTotal)} • $expenseCount catatan"
                        } else {
                            stringResource(R.string.other_menu_expenses_desc)
                        },
                        badgeText = if (todayExpensesTotal > 0L) formatRupiah(todayExpensesTotal) else null,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                        onClick = onOpenExpenses,
                        testTagName = "menu_open_expenses_button",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    OtherMenuActionRow(
                        icon = Icons.Filled.Assessment,
                        title = stringResource(R.string.other_menu_reports),
                        subtitle = stringResource(R.string.other_menu_reports_desc),
                        badgeText = null,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                        onClick = onOpenReports,
                        testTagName = "menu_open_reports_button",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    OtherMenuActionRow(
                        icon = Icons.Filled.DocumentScanner,
                        title = stringResource(R.string.other_menu_scan_resi),
                        subtitle = stringResource(R.string.other_menu_scan_resi_desc),
                        badgeText = null,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                        onClick = onOpenScanResi,
                        testTagName = "menu_open_scan_resi_button",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    OtherMenuActionRow(
                        icon = Icons.Filled.Bluetooth,
                        title = stringResource(R.string.other_menu_printer),
                        subtitle = if (printerConnectionState is PrinterConnectionState.Connected) {
                            "Terhubung: ${printerConnectionState.device.name}"
                        } else if (printerSettings.hasSavedPrinter) {
                            "Tersimpan: ${printerSettings.savedName.ifBlank { printerSettings.savedAddress }}"
                        } else {
                            "Hubungkan printer termal 58mm / 80mm"
                        },
                        badgeText = null,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                        onClick = onOpenPrinterPicker,
                        testTagName = "menu_open_printer_button",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    OtherMenuActionRow(
                        icon = Icons.Filled.Backup,
                        title = stringResource(R.string.other_menu_backup),
                        subtitle = if (lastBackupInfo != null) {
                            "Terakhir: ${formatTimestamp(Timestamp(Date(lastBackupInfo.timestampMillis)))}"
                        } else {
                            stringResource(R.string.other_menu_backup_desc)
                        },
                        badgeText = if (productCount + transactionCount + expenseCount > 0) {
                            "${productCount + transactionCount + expenseCount} data"
                        } else {
                            null
                        },
                        iconTint = MaterialTheme.colorScheme.secondary,
                        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                        onClick = onOpenBackupDialog,
                        testTagName = "menu_open_backup_button",
                    )
                }
            }

            // Account / Mode Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = if (isLocalMode) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isLocalMode) Icons.Filled.PhoneAndroid else Icons.Filled.Person,
                                contentDescription = null,
                                tint = if (isLocalMode) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isLocalMode) {
                                stringResource(R.string.store_local_mode_title)
                            } else {
                                user?.displayName?.ifBlank { "Pemilik Toko" } ?: "Pemilik Toko"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (isLocalMode) {
                                stringResource(R.string.store_local_mode_desc)
                            } else {
                                user?.email ?: "Akun Google Terhubung"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Theme & Appearance Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.store_theme_section),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    Text(
                        text = stringResource(R.string.store_theme_mode_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            val selected = themeMode == mode
                            val icon = when (mode) {
                                AppThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                                AppThemeMode.LIGHT -> Icons.Filled.LightMode
                                AppThemeMode.DARK -> Icons.Filled.DarkMode
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onThemeModeChange(mode) },
                                label = { Text(mode.label, maxLines = 1) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_${mode.code.lowercase()}"),
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.store_theme_palette_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppThemePalette.entries.forEach { palette ->
                            val selected = themePalette == palette
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clickable { onThemePaletteChange(palette) }
                                    .testTag("theme_palette_${palette.code.lowercase()}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.previewPrimary)
                                            .border(2.dp, palette.previewSecondary, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = palette.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bluetooth Thermal Printer Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (printerConnectionState is PrinterConnectionState.Connected) {
                                Icons.Filled.BluetoothConnected
                            } else {
                                Icons.Filled.Print
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.printer_section_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    val statusContainerColor = when (printerConnectionState) {
                        is PrinterConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
                        is PrinterConnectionState.Error -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                    val statusContentColor = when (printerConnectionState) {
                        is PrinterConnectionState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
                        is PrinterConnectionState.Error -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val statusSummary = when (printerConnectionState) {
                        is PrinterConnectionState.Connected ->
                            stringResource(R.string.printer_status_connected, printerConnectionState.device.name)
                        is PrinterConnectionState.Connecting ->
                            stringResource(R.string.printer_status_connecting, printerConnectionState.deviceName)
                        is PrinterConnectionState.Error ->
                            printerConnectionState.message
                        PrinterConnectionState.Disconnected -> if (printerSettings.hasSavedPrinter) {
                            stringResource(
                                R.string.printer_status_saved,
                                printerSettings.savedName.ifBlank { printerSettings.savedAddress }
                            )
                        } else {
                            stringResource(R.string.printer_status_disconnected)
                        }
                    }

                    Surface(
                        color = statusContainerColor,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = statusSummary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = statusContentColor,
                            )
                            if (printerSettings.hasSavedPrinter) {
                                Text(
                                    text = "MAC: ${printerSettings.savedAddress}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusContentColor.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.printer_paper_width_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThermalPaperWidth.entries.forEach { widthOption ->
                            FilterChip(
                                selected = printerSettings.paperWidth == widthOption,
                                onClick = { onPaperWidthChange(widthOption) },
                                label = { Text(widthOption.label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("printer_width_${widthOption.code.lowercase()}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.printer_auto_cut_label),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = printerSettings.autoCut,
                            onCheckedChange = onAutoCutChange,
                            modifier = Modifier.testTag("printer_auto_cut_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onOpenPrinterPicker,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("open_bluetooth_printer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bluetooth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.printer_choose_device), maxLines = 1)
                        }

                        Button(
                            onClick = onTestPrint,
                            enabled = !isPrintingThermal && printerSettings.hasSavedPrinter,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_print_thermal_button"),
                        ) {
                            if (isPrintingThermal) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Print,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.printer_test_print), maxLines = 1)
                        }
                    }

                    if (printerConnectionState is PrinterConnectionState.Connected) {
                        OutlinedButton(
                            onClick = onDisconnectPrinter,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("disconnect_thermal_printer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LinkOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.printer_disconnect))
                        }
                    }
                }
            }

            // Backup & Pemulihan Data Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.backup_section_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "$productCount Produk • $transactionCount Transaksi • $expenseCount Pengeluaran",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (lastBackupInfo != null) {
                                    val stamp = formatTimestamp(Timestamp(Date(lastBackupInfo.timestampMillis)))
                                    stringResource(R.string.backup_last_saved, stamp)
                                } else {
                                    stringResource(R.string.backup_never)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (lastBackupInfo != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onExportBackup,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("backup_export_file_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.backup_export_file), maxLines = 1)
                        }

                        FilledTonalButton(
                            onClick = onShareBackup,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.75f)
                                .height(48.dp)
                                .testTag("backup_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = stringResource(R.string.backup_share_file),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Kirim", maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onImportBackup,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("backup_import_file_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.backup_import_file))
                    }
                }
            }

            // Store Profile Form
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Storefront,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Identitas Toko & Struk",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    OutlinedTextField(
                        value = storeName,
                        onValueChange = { storeName = it.take(60) },
                        label = { Text(stringResource(R.string.store_name_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("store_name_input"),
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it.take(150) },
                        label = { Text(stringResource(R.string.store_address_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("store_address_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.take(30) },
                            label = { Text(stringResource(R.string.store_phone_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("store_phone_input"),
                        )
                        OutlinedTextField(
                            value = taxText,
                            onValueChange = { raw ->
                                taxText = raw.filter { it.isDigit() || it == '.' }.take(5)
                            },
                            label = { Text(stringResource(R.string.store_tax_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("store_tax_input"),
                        )
                    }

                    OutlinedTextField(
                        value = receiptFooter,
                        onValueChange = { receiptFooter = it.take(120) },
                        label = { Text(stringResource(R.string.store_footer_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("store_footer_input"),
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        enabled = !isSaving && storeName.trim().isNotEmpty(),
                        onClick = {
                            val parsedTax = (taxText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 30.0)
                            onSaveProfile(
                                storeProfile.copy(
                                    storeName = storeName.trim(),
                                    address = address.trim(),
                                    phone = phone.trim(),
                                    taxPercent = parsedTax,
                                    receiptFooter = receiptFooter.trim(),
                                )
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_store_button"),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.store_save))
                    }
                }
            }

            if (isLocalMode) {
                OutlinedButton(
                    onClick = onSwitchToGoogleAuth,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("switch_to_google_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Login,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.store_switch_to_google))
                }
            } else {
                OutlinedButton(
                    onClick = { signOut(credentialManager, scope) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.store_sign_out))
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Creator Credit Footer in Menu Lainnya
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        RoundedCornerShape(12.dp),
                    )
                    .testTag("app_creator_credit"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.store_creator_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.store_creator_name),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OtherMenuActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String?,
    iconTint: Color,
    iconContainer: Color,
    onClick: () -> Unit,
    testTagName: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            color = iconContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(42.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badgeText != null) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
