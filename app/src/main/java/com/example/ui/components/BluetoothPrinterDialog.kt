package com.example.ui.components

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.printer.BluetoothPrinterDevice
import com.example.printer.BluetoothPrinterManager
import com.example.printer.PrinterConnectionState
import com.example.printer.PrinterSettings
import kotlinx.coroutines.launch

@Composable
fun BluetoothPrinterDialog(
    printerManager: BluetoothPrinterManager,
    settings: PrinterSettings,
    connectionState: PrinterConnectionState,
    pairedDevices: List<BluetoothPrinterDevice>,
    discoveredDevices: List<BluetoothPrinterDevice>,
    isScanning: Boolean,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasConnectPerm by remember { mutableStateOf(printerManager.hasConnectPermission()) }
    var hasScanPerm by remember { mutableStateOf(printerManager.hasScanPermission()) }
    var btEnabled by remember { mutableStateOf(printerManager.isBluetoothEnabled()) }
    var startDiscoveryAfterPermission by remember { mutableStateOf(false) }

    fun syncState() {
        hasConnectPerm = printerManager.hasConnectPermission()
        hasScanPerm = printerManager.hasScanPermission()
        btEnabled = printerManager.isBluetoothEnabled()
        if (hasConnectPerm && btEnabled) {
            printerManager.refreshPairedDevices()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        syncState()
        if (startDiscoveryAfterPermission && printerManager.hasScanPermission() && printerManager.isBluetoothEnabled()) {
            printerManager.startDiscovery()
        }
        startDiscoveryAfterPermission = false
    }

    val btSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        syncState()
    }

    DisposableEffect(lifecycleOwner) {
        syncState()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            printerManager.stopDiscovery()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bluetooth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.printer_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("bt_dialog_close_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.receipt_close),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.printer_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Live connection state banner
                PrinterConnectionBanner(
                    connectionState = connectionState,
                    settings = settings,
                    onDisconnect = { printerManager.disconnect() },
                    onForgetSaved = { printerManager.clearSavedPrinter() },
                )

                when {
                    !printerManager.isBluetoothSupported() -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BluetoothDisabled,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = "Perangkat ini tidak memiliki modul Bluetooth.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }

                    !hasConnectPerm -> {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.printer_permission_required),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Button(
                                    onClick = {
                                        startDiscoveryAfterPermission = false
                                        val perms = printerManager.requiredScanPermissions()
                                        if (perms.isNotEmpty()) {
                                            permissionLauncher.launch(perms)
                                        } else {
                                            syncState()
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("bt_grant_permission_button"),
                                ) {
                                    Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.printer_grant_permission))
                                }
                            }
                        }
                    }

                    !btEnabled -> {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.printer_bt_disabled),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Button(
                                    onClick = {
                                        btSettingsLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("bt_enable_button"),
                                ) {
                                    Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.printer_enable_bt))
                                }
                            }
                        }
                    }

                    else -> {
                        // Scan & System Bluetooth Settings controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (isScanning) {
                                        printerManager.stopDiscovery()
                                    } else if (hasScanPerm) {
                                        printerManager.startDiscovery()
                                    } else {
                                        startDiscoveryAfterPermission = true
                                        val perms = printerManager.requiredScanPermissions()
                                        if (perms.isNotEmpty()) {
                                            permissionLauncher.launch(perms)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("bt_scan_button"),
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.printer_scanning), maxLines = 1)
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.BluetoothSearching,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.printer_scan_nearby), maxLines = 1)
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    btSettingsLauncher.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("bt_system_settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = stringResource(R.string.printer_open_bt_settings),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.printer_open_bt_settings), maxLines = 1)
                            }
                        }

                        HorizontalDivider()

                        Text(
                            text = stringResource(R.string.printer_paired_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )

                        if (pairedDevices.isEmpty()) {
                            Text(
                                text = stringResource(R.string.printer_empty_paired),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                pairedDevices.forEach { device ->
                                    BluetoothDeviceRow(
                                        device = device,
                                        connectionState = connectionState,
                                        isSaved = settings.savedAddress == device.address,
                                        onClick = {
                                            scope.launch {
                                                printerManager.connect(device)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        if (discoveredDevices.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.printer_discovered_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                discoveredDevices.forEach { device ->
                                    BluetoothDeviceRow(
                                        device = device,
                                        connectionState = connectionState,
                                        isSaved = settings.savedAddress == device.address,
                                        onClick = {
                                            scope.launch {
                                                printerManager.connect(device)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("bt_dialog_close_button"),
                    ) {
                        Text(stringResource(R.string.receipt_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun PrinterConnectionBanner(
    connectionState: PrinterConnectionState,
    settings: PrinterSettings,
    onDisconnect: () -> Unit,
    onForgetSaved: () -> Unit,
) {
    val containerColor = when (connectionState) {
        is PrinterConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
        is PrinterConnectionState.Connecting -> MaterialTheme.colorScheme.secondaryContainer
        is PrinterConnectionState.Error -> MaterialTheme.colorScheme.errorContainer
        PrinterConnectionState.Disconnected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    val contentColor = when (connectionState) {
        is PrinterConnectionState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
        is PrinterConnectionState.Connecting -> MaterialTheme.colorScheme.onSecondaryContainer
        is PrinterConnectionState.Error -> MaterialTheme.colorScheme.onErrorContainer
        PrinterConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val statusText = when (connectionState) {
        is PrinterConnectionState.Connected ->
            stringResource(R.string.printer_status_connected, connectionState.device.name)
        is PrinterConnectionState.Connecting ->
            stringResource(R.string.printer_status_connecting, connectionState.deviceName)
        is PrinterConnectionState.Error -> connectionState.message
        PrinterConnectionState.Disconnected -> if (settings.hasSavedPrinter) {
            stringResource(R.string.printer_status_saved, settings.savedName.ifBlank { settings.savedAddress })
        } else {
            stringResource(R.string.printer_status_disconnected)
        }
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (connectionState) {
                    is PrinterConnectionState.Connecting -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = contentColor,
                    )

                    is PrinterConnectionState.Connected -> Icon(
                        imageVector = Icons.Filled.BluetoothConnected,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )

                    else -> Icon(
                        imageVector = Icons.Filled.Print,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    modifier = Modifier.weight(1f),
                )
            }

            if (connectionState is PrinterConnectionState.Connected || settings.hasSavedPrinter) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (connectionState is PrinterConnectionState.Connected) {
                        TextButton(
                            onClick = onDisconnect,
                            modifier = Modifier.testTag("bt_banner_disconnect_button"),
                        ) {
                            Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.printer_disconnect))
                        }
                    }
                    if (settings.hasSavedPrinter) {
                        TextButton(
                            onClick = onForgetSaved,
                            modifier = Modifier.testTag("bt_banner_forget_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Lupakan",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothDeviceRow(
    device: BluetoothPrinterDevice,
    connectionState: PrinterConnectionState,
    isSaved: Boolean,
    onClick: () -> Unit,
) {
    val isConnected = (connectionState as? PrinterConnectionState.Connected)?.device?.address == device.address
    val isConnecting = connectionState is PrinterConnectionState.Connecting

    Surface(
        color = if (isConnected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (isConnected || isSaved) 1.5.dp else 1.dp,
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(enabled = !isConnecting, onClick = onClick)
            .testTag("bt_device_${device.address}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = CircleShape,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isConnected) Icons.Filled.BluetoothConnected else Icons.Filled.Print,
                        contentDescription = null,
                        tint = if (isConnected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = device.address,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val badgeText = when {
                isConnected -> "Terhubung"
                isSaved -> "Tersimpan"
                device.isBonded -> "Paired"
                else -> "Baru"
            }
            Surface(
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
