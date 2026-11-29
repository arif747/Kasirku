package com.example.printer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.model.PosTransaction
import com.example.data.model.StoreProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class BluetoothPrinterDevice(
    val name: String,
    val address: String,
    val isBonded: Boolean = true,
)

data class PrinterSettings(
    val savedName: String = "",
    val savedAddress: String = "",
    val paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
    val autoCut: Boolean = false,
) {
    val hasSavedPrinter: Boolean
        get() = savedAddress.isNotBlank()
}

sealed interface PrinterConnectionState {
    data object Disconnected : PrinterConnectionState
    data class Connecting(val deviceName: String) : PrinterConnectionState
    data class Connected(val device: BluetoothPrinterDevice) : PrinterConnectionState
    data class Error(val message: String) : PrinterConnectionState
}

class BluetoothPrinterManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val ioMutex = Mutex()
    private var activeSocket: BluetoothSocket? = null
    private var discoveryReceiver: BroadcastReceiver? = null

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<PrinterSettings> = _settings.asStateFlow()

    private val _connectionState = MutableStateFlow<PrinterConnectionState>(PrinterConnectionState.Disconnected)
    val connectionState: StateFlow<PrinterConnectionState> = _connectionState.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<BluetoothPrinterDevice>>(emptyList())
    val pairedDevices: StateFlow<List<BluetoothPrinterDevice>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BluetoothPrinterDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<BluetoothPrinterDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private fun loadSettings(): PrinterSettings = PrinterSettings(
        savedName = prefs.getString(KEY_PRINTER_NAME, "").orEmpty(),
        savedAddress = prefs.getString(KEY_PRINTER_ADDRESS, "").orEmpty(),
        paperWidth = ThermalPaperWidth.fromCode(prefs.getString(KEY_PAPER_WIDTH, null)),
        autoCut = prefs.getBoolean(KEY_AUTO_CUT, false),
    )

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun hasConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED && hasConnectPermission()
        } else {
            true
        }

    fun requiredConnectPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            emptyArray()
        }

    fun requiredScanPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            emptyArray()
        }

    fun updatePaperWidth(width: ThermalPaperWidth) {
        prefs.edit().putString(KEY_PAPER_WIDTH, width.code).apply()
        _settings.update { it.copy(paperWidth = width) }
    }

    fun updateAutoCut(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CUT, enabled).apply()
        _settings.update { it.copy(autoCut = enabled) }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: run {
            _pairedDevices.value = emptyList()
            return
        }
        if (!hasConnectPermission() || !adapter.isEnabled) {
            _pairedDevices.value = emptyList()
            return
        }
        try {
            val bonded = adapter.bondedDevices.orEmpty()
                .map { device ->
                    BluetoothPrinterDevice(
                        name = device.name?.takeIf { it.isNotBlank() } ?: "Perangkat Bluetooth",
                        address = device.address,
                        isBonded = true,
                    )
                }
                .sortedWith(
                    compareByDescending<BluetoothPrinterDevice> { looksLikePrinter(it.name) }
                        .thenBy { it.name.lowercase() }
                )
            _pairedDevices.value = bonded
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission reading bonded Bluetooth devices", e)
            _pairedDevices.value = emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val adapter = bluetoothAdapter ?: return
        if (!hasScanPermission() || !adapter.isEnabled) return

        stopDiscovery()
        _discoveredDevices.value = emptyList()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        if (device != null && hasConnectPermission()) {
                            val address = device.address ?: return
                            val name = runCatching { device.name }.getOrNull()
                                ?.takeIf { it.isNotBlank() } ?: "Perangkat ($address)"
                            val item = BluetoothPrinterDevice(
                                name = name,
                                address = address,
                                isBonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                            )
                            _discoveredDevices.update { current ->
                                if (current.any { it.address == address } ||
                                    _pairedDevices.value.any { it.address == address }
                                ) {
                                    current
                                } else {
                                    current + item
                                }
                            }
                        }
                    }

                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        _isScanning.value = false
                    }
                }
            }
        }

        discoveryReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            _isScanning.value = adapter.startDiscovery()
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to start Bluetooth discovery", e)
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        val adapter = bluetoothAdapter
        if (adapter != null && hasScanPermission()) {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            }
        }
        discoveryReceiver?.let { receiver ->
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        discoveryReceiver = null
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothPrinterDevice): Result<BluetoothPrinterDevice> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val adapter = bluetoothAdapter
                ?: return@withLock Result.failure(IllegalStateException("Perangkat ini tidak mendukung Bluetooth."))
            if (!adapter.isEnabled) {
                val msg = "Bluetooth sedang nonaktif. Aktifkan Bluetooth terlebih dahulu."
                _connectionState.value = PrinterConnectionState.Error(msg)
                return@withLock Result.failure(IllegalStateException(msg))
            }
            if (!hasConnectPermission()) {
                val msg = "Izin Bluetooth belum diberikan."
                _connectionState.value = PrinterConnectionState.Error(msg)
                return@withLock Result.failure(SecurityException(msg))
            }

            _connectionState.value = PrinterConnectionState.Connecting(device.name)
            stopDiscovery()
            closeActiveSocketQuietly()

            try {
                val btDevice = adapter.getRemoteDevice(device.address)
                val socket = btDevice.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.connect()
                activeSocket = socket

                val resolvedName = runCatching { btDevice.name }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: device.name
                val connectedDevice = device.copy(name = resolvedName, isBonded = true)

                prefs.edit()
                    .putString(KEY_PRINTER_NAME, connectedDevice.name)
                    .putString(KEY_PRINTER_ADDRESS, connectedDevice.address)
                    .apply()
                _settings.update {
                    it.copy(savedName = connectedDevice.name, savedAddress = connectedDevice.address)
                }
                _connectionState.value = PrinterConnectionState.Connected(connectedDevice)
                refreshPairedDevices()
                Result.success(connectedDevice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed connecting to thermal printer ${device.address}", e)
                closeActiveSocketQuietly()
                val msg = "Gagal terhubung ke ${device.name}. Pastikan printer menyala dan berada dekat HP."
                _connectionState.value = PrinterConnectionState.Error(msg)
                Result.failure(IOException(msg, e))
            }
        }
    }

    suspend fun connectSavedPrinter(): Result<BluetoothPrinterDevice> {
        val currentSettings = _settings.value
        if (!currentSettings.hasSavedPrinter) {
            return Result.failure(IllegalStateException("Belum ada printer termal yang dipilih."))
        }
        return connect(
            BluetoothPrinterDevice(
                name = currentSettings.savedName.ifBlank { "Printer Termal" },
                address = currentSettings.savedAddress,
                isBonded = true,
            )
        )
    }

    fun disconnect() {
        closeActiveSocketQuietly()
        _connectionState.value = PrinterConnectionState.Disconnected
    }

    fun clearSavedPrinter() {
        disconnect()
        prefs.edit()
            .remove(KEY_PRINTER_NAME)
            .remove(KEY_PRINTER_ADDRESS)
            .apply()
        _settings.update { it.copy(savedName = "", savedAddress = "") }
    }

    suspend fun printTestPage(storeName: String): Result<String> {
        val cfg = _settings.value
        val activeDeviceName = (_connectionState.value as? PrinterConnectionState.Connected)?.device?.name
            ?: cfg.savedName.ifBlank { "Printer Termal" }
        val payload = EscPosFormatter.buildTestPrintBytes(
            storeName = storeName,
            printerName = activeDeviceName,
            paperWidth = cfg.paperWidth,
            autoCut = cfg.autoCut,
        )
        return sendBytesToPrinter(payload).map {
            "Tes cetak dikirim ke $it."
        }
    }

    suspend fun printReceipt(tx: PosTransaction, store: StoreProfile): Result<String> {
        val cfg = _settings.value
        val payload = EscPosFormatter.buildReceiptBytes(
            tx = tx,
            store = store,
            paperWidth = cfg.paperWidth,
            autoCut = cfg.autoCut,
        )
        return sendBytesToPrinter(payload).map {
            "Struk ${tx.receiptNumber} dicetak ke $it."
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendBytesToPrinter(bytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val adapter = bluetoothAdapter
                ?: return@withLock Result.failure(IllegalStateException("Perangkat tidak mendukung Bluetooth."))
            if (!adapter.isEnabled) {
                return@withLock Result.failure(IllegalStateException("Bluetooth sedang nonaktif. Aktifkan Bluetooth terlebih dahulu."))
            }
            if (!hasConnectPermission()) {
                return@withLock Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
            }

            // Ensure socket is connected (reconnect automatically to saved printer if needed)
            var socket = activeSocket
            var targetName = (_connectionState.value as? PrinterConnectionState.Connected)?.device?.name.orEmpty()

            if (socket == null || !socket.isConnected) {
                val cfg = _settings.value
                if (!cfg.hasSavedPrinter) {
                    return@withLock Result.failure(
                        IllegalStateException("Belum ada printer termal dipilih. Atur di Pengaturan Toko.")
                    )
                }
                closeActiveSocketQuietly()
                try {
                    _connectionState.value = PrinterConnectionState.Connecting(cfg.savedName.ifBlank { cfg.savedAddress })
                    val btDevice = adapter.getRemoteDevice(cfg.savedAddress)
                    val newSocket = btDevice.createRfcommSocketToServiceRecord(SPP_UUID)
                    newSocket.connect()
                    activeSocket = newSocket
                    socket = newSocket
                    targetName = runCatching { btDevice.name }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: cfg.savedName.ifBlank { cfg.savedAddress }
                    _connectionState.value = PrinterConnectionState.Connected(
                        BluetoothPrinterDevice(targetName, cfg.savedAddress, isBonded = true)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Auto-reconnect to printer failed", e)
                    closeActiveSocketQuietly()
                    val msg = "Printer ${cfg.savedName.ifBlank { cfg.savedAddress }} tidak merespons. Pastikan printer menyala."
                    _connectionState.value = PrinterConnectionState.Error(msg)
                    return@withLock Result.failure(IOException(msg, e))
                }
            }

            try {
                val outStream = socket!!.outputStream
                outStream.write(bytes)
                outStream.flush()
                Result.success(targetName.ifBlank { "Printer Termal" })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error writing ESC/POS bytes to socket", e)
                closeActiveSocketQuietly()
                val msg = "Koneksi printer terputus saat mencetak. Coba hubungkan ulang."
                _connectionState.value = PrinterConnectionState.Error(msg)
                Result.failure(IOException(msg, e))
            }
        }
    }

    private fun closeActiveSocketQuietly() {
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    fun release() {
        stopDiscovery()
        closeActiveSocketQuietly()
    }

    private fun looksLikePrinter(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("print") ||
            lower.contains("rpp") ||
            lower.contains("mtp") ||
            lower.contains("mpt") ||
            lower.contains("pos") ||
            lower.contains("eppos") ||
            lower.contains("xp-") ||
            lower.contains("zjiang") ||
            lower.contains("blueprint") ||
            lower.contains("rongta") ||
            lower.contains("bt-")
    }

    companion object {
        private const val TAG = "BtPrinterMgr"
        private const val PREFS_NAME = "kasirku_printer_prefs"
        private const val KEY_PRINTER_NAME = "printer_name"
        private const val KEY_PRINTER_ADDRESS = "printer_address"
        private const val KEY_PAPER_WIDTH = "paper_width"
        private const val KEY_AUTO_CUT = "auto_cut"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
