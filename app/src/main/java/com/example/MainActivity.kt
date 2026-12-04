package com.example

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.data.local.LocalPosRepository
import com.example.data.model.UiState
import com.example.data.repository.PosDataSource
import com.example.data.repository.PosRepository
import com.example.printer.BluetoothPrinterManager
import com.example.ui.components.AdMobBannerBar
import com.example.ui.components.BackupManagementDialog
import com.example.ui.components.BluetoothPrinterDialog
import com.example.ui.components.ReceiptDialog
import com.example.ui.components.RestorePreviewDialog
import com.example.ui.components.ScanResiDialog
import com.example.ui.components.ensureMobileAdsInitialized
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PosRegisterScreen
import com.example.ui.screens.ProductsScreen
import com.example.ui.screens.StoreSettingsScreen
import com.example.ui.screens.WholesaleScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemePalette
import com.example.ui.theme.KasirKuTheme
import com.example.ui.viewmodel.KasirViewModel
import com.example.util.BackupFileHelper
import com.example.util.BackupMetadataStore
import com.example.util.CategoryPresetStore
import com.example.util.PosBackupBundle
import com.example.util.PosBackupCodec
import com.example.util.isToday
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private const val PREFS_NAME = "kasirku_prefs"
private const val KEY_LOCAL_MODE = "is_local_mode"
private const val KEY_THEME_PALETTE = "theme_palette"
private const val KEY_THEME_MODE = "theme_mode"
private const val LOCAL_USER_ID = "local_merchant"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            LaunchedEffect(Unit) {
                ensureMobileAdsInitialized(applicationContext)
            }
            val prefs = remember {
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            var themePalette by remember {
                mutableStateOf(AppThemePalette.fromCode(prefs.getString(KEY_THEME_PALETTE, null)))
            }
            var themeMode by remember {
                mutableStateOf(AppThemeMode.fromCode(prefs.getString(KEY_THEME_MODE, null)))
            }

            KasirKuTheme(
                palette = themePalette,
                themeMode = themeMode,
            ) {
                AppNavigation(
                    themePalette = themePalette,
                    themeMode = themeMode,
                    onThemePaletteChange = { selected ->
                        themePalette = selected
                        prefs.edit().putString(KEY_THEME_PALETTE, selected.code).apply()
                    },
                    onThemeModeChange = { selected ->
                        themeMode = selected
                        prefs.edit().putString(KEY_THEME_MODE, selected.code).apply()
                    },
                )
            }
        }
    }
}

private enum class KasirTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    KASIR(R.string.nav_kasir, Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale, "nav_tab_kasir"),
    GROSIR(R.string.nav_grosir, Icons.Filled.LocalShipping, Icons.Outlined.LocalShipping, "nav_tab_grosir"),
    PRODUK(R.string.nav_produk, Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "nav_tab_produk"),
    RIWAYAT(R.string.nav_riwayat, Icons.Filled.History, Icons.Outlined.History, "nav_tab_riwayat"),
    TOKO(R.string.nav_toko, Icons.Filled.Apps, Icons.Outlined.Apps, "nav_tab_toko"),
}

@Composable
fun AppNavigation(
    themePalette: AppThemePalette = AppThemePalette.EMERALD,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemePaletteChange: (AppThemePalette) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    auth: FirebaseAuth = Firebase.auth,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    var isLocalMode by remember {
        mutableStateOf(prefs.getBoolean(KEY_LOCAL_MODE, false))
    }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    when {
        user != null -> {
            key("google_${user.uid}") {
                KasirMainShell(
                    sessionKey = "google_${user.uid}",
                    currentUserId = user.uid,
                    isLocalMode = false,
                    themePalette = themePalette,
                    themeMode = themeMode,
                    onThemePaletteChange = onThemePaletteChange,
                    onThemeModeChange = onThemeModeChange,
                    onSwitchToGoogleAuth = {},
                )
            }
        }

        isLocalMode -> {
            key("local_guest") {
                KasirMainShell(
                    sessionKey = "local_guest",
                    currentUserId = LOCAL_USER_ID,
                    isLocalMode = true,
                    themePalette = themePalette,
                    themeMode = themeMode,
                    onThemePaletteChange = onThemePaletteChange,
                    onThemeModeChange = onThemeModeChange,
                    onSwitchToGoogleAuth = {
                        prefs.edit().putBoolean(KEY_LOCAL_MODE, false).apply()
                        isLocalMode = false
                    },
                )
            }
        }

        else -> {
            AuthScreen(
                onAuthSuccess = {
                    prefs.edit().putBoolean(KEY_LOCAL_MODE, false).apply()
                    isLocalMode = false
                },
                onContinueWithoutAccount = {
                    prefs.edit().putBoolean(KEY_LOCAL_MODE, true).apply()
                    isLocalMode = true
                },
            )
        }
    }
}

@Composable
private fun KasirMainShell(
    sessionKey: String,
    currentUserId: String,
    isLocalMode: Boolean,
    themePalette: AppThemePalette,
    themeMode: AppThemeMode,
    onThemePaletteChange: (AppThemePalette) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onSwitchToGoogleAuth: () -> Unit,
) {
    val viewModel: KasirViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dataSource: PosDataSource = if (isLocalMode) {
                    LocalPosRepository(app)
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    PosRepository(db)
                }
                KasirViewModel(dataSource, currentUserId)
            }
        }
    )

    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val storeProfile by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val cartState by viewModel.cartState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val activeReceipt by viewModel.activeReceipt.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val resiScanState by viewModel.resiScanState.collectAsStateWithLifecycle()

    val productsList = remember(productsState) {
        (productsState as? UiState.Success)?.data.orEmpty()
    }
    val productsById = remember(productsList) {
        productsList.associateBy { it.id }
    }
    val allTransactions = remember(transactionsState) {
        (transactionsState as? UiState.Success)?.data.orEmpty()
    }
    val allExpenses = remember(expensesState) {
        (expensesState as? UiState.Success)?.data.orEmpty()
    }
    val todayExpensesTotal = remember(allExpenses) {
        allExpenses.filter { isToday(it.createdAt) }.sumOf { it.amount }
    }

    var currentTab by rememberSaveable { mutableStateOf(KasirTab.KASIR) }
    var showExpensesScreen by rememberSaveable { mutableStateOf(false) }
    var reportsJumpCounter by rememberSaveable { mutableIntStateOf(0) }
    var showScanResiDialog by rememberSaveable { mutableStateOf(false) }
    var showBluetoothPrinterDialog by rememberSaveable { mutableStateOf(false) }
    var showBackupDialog by rememberSaveable { mutableStateOf(false) }
    var isPrintingThermal by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val shellContext = LocalContext.current
    val scope = rememberCoroutineScope()

    var isProcessingBackup by remember { mutableStateOf(false) }
    var pendingBackupJson by remember { mutableStateOf<String?>(null) }
    var pendingBackupBundle by remember { mutableStateOf<PosBackupBundle?>(null) }
    var pendingRestoreBundle by remember { mutableStateOf<PosBackupBundle?>(null) }
    var lastBackupInfo by remember {
        mutableStateOf(BackupMetadataStore.load(shellContext))
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val json = pendingBackupJson
        val bundle = pendingBackupBundle
        pendingBackupJson = null
        pendingBackupBundle = null
        if (uri == null || json == null || bundle == null) return@rememberLauncherForActivityResult

        scope.launch {
            isProcessingBackup = true
            val result = BackupFileHelper.writeBackupToUri(shellContext, uri, json)
            isProcessingBackup = false
            result.onSuccess {
                lastBackupInfo = BackupMetadataStore.recordBackup(shellContext, bundle)
                showBackupDialog = false
                viewModel.showMessage(
                    "Backup berhasil disimpan (${bundle.products.size} produk, ${bundle.transactions.size} transaksi)."
                )
            }.onFailure { err ->
                viewModel.showMessage(err.localizedMessage ?: "Gagal menyimpan file backup.")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isProcessingBackup = true
            val rawResult = BackupFileHelper.readBackupFromUri(shellContext, uri)
            isProcessingBackup = false
            rawResult.onSuccess { rawJson ->
                val parsed = PosBackupCodec.decodeFromJson(rawJson)
                parsed.onSuccess { bundle ->
                    pendingRestoreBundle = bundle
                }.onFailure { err ->
                    viewModel.showMessage(err.localizedMessage ?: "File backup tidak valid.")
                }
            }.onFailure { err ->
                viewModel.showMessage(err.localizedMessage ?: "Gagal membaca file backup.")
            }
        }
    }

    val triggerExportBackup = {
        val presets = CategoryPresetStore.load(shellContext)
        val bundle = viewModel.buildCurrentBackupBundle(isLocalMode, presets)
        pendingBackupBundle = bundle
        pendingBackupJson = PosBackupCodec.encodeToJson(bundle)
        exportBackupLauncher.launch(PosBackupCodec.defaultBackupFileName(bundle.exportedAtMillis))
    }

    val triggerShareBackup = {
        if (!isProcessingBackup) {
            scope.launch {
                isProcessingBackup = true
                val presets = CategoryPresetStore.load(shellContext)
                val bundle = viewModel.buildCurrentBackupBundle(isLocalMode, presets)
                val json = PosBackupCodec.encodeToJson(bundle)
                val fileName = PosBackupCodec.defaultBackupFileName(bundle.exportedAtMillis)
                val uriResult = BackupFileHelper.createShareableBackupUri(shellContext, fileName, json)
                isProcessingBackup = false
                uriResult.onSuccess { uri ->
                    lastBackupInfo = BackupMetadataStore.recordBackup(shellContext, bundle)
                    BackupFileHelper.launchBackupShareChooser(shellContext, uri, fileName)
                }.onFailure { err ->
                    viewModel.showMessage(err.localizedMessage ?: "Gagal menyiapkan file backup untuk dibagikan.")
                }
            }
        }
    }

    val triggerImportBackup = {
        if (!isProcessingBackup && !isSaving) {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }

    val printerManager = remember(shellContext.applicationContext) {
        BluetoothPrinterManager(shellContext.applicationContext)
    }
    DisposableEffect(printerManager) {
        onDispose { printerManager.release() }
    }
    val printerSettings by printerManager.settings.collectAsStateWithLifecycle()
    val printerConnectionState by printerManager.connectionState.collectAsStateWithLifecycle()
    val pairedPrinters by printerManager.pairedDevices.collectAsStateWithLifecycle()
    val discoveredPrinters by printerManager.discoveredDevices.collectAsStateWithLifecycle()
    val isScanningPrinters by printerManager.isScanning.collectAsStateWithLifecycle()

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    BackHandler(enabled = showExpensesScreen || currentTab != KasirTab.KASIR) {
        if (showExpensesScreen) {
            showExpensesScreen = false
        } else {
            currentTab = KasirTab.KASIR
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AdMobBannerBar(
                        modifier = if (useNavRail) {
                            Modifier.navigationBarsPadding()
                        } else {
                            Modifier
                        },
                    )
                    if (!useNavRail) {
                        NavigationBar {
                            KasirTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        showExpensesScreen = false
                                        currentTab = tab
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.tag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail {
                        KasirTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    showExpensesScreen = false
                                    currentTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (showExpensesScreen) {
                        ExpensesScreen(
                            expensesState = expensesState,
                            isSaving = isSaving,
                            onSaveExpense = viewModel::saveExpense,
                            onDeleteExpense = viewModel::deleteExpense,
                            onClearAllExpenses = viewModel::clearAllExpenses,
                            onBack = { showExpensesScreen = false },
                        )
                    } else when (currentTab) {
                        KasirTab.KASIR -> PosRegisterScreen(
                            productsState = productsState,
                            storeProfile = storeProfile,
                            cart = cartState,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            isSaving = isSaving,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onCategorySelect = viewModel::selectCategory,
                            onAddToCart = viewModel::addToCart,
                            onAddCustomItem = viewModel::addCustomItemToCart,
                            onIncrementCartItem = viewModel::incrementCartItem,
                            onDecrementCartItem = viewModel::decrementCartItem,
                            onRemoveFromCart = viewModel::removeFromCart,
                            onClearCart = viewModel::clearCart,
                            onDiscountChange = viewModel::updateDiscount,
                            onItemDiscountChange = viewModel::updateItemDiscount,
                            onCustomerNameChange = viewModel::updateCustomerName,
                            onNoteChange = viewModel::updateNote,
                            onPaymentMethodChange = viewModel::updatePaymentMethod,
                            onCashReceivedChange = viewModel::updateCashReceivedInput,
                            onComputeTotals = viewModel::computeTotals,
                            onConfirmPay = { viewModel.completeCheckout() },
                            onSeedStarterProducts = viewModel::seedStarterProducts,
                            onNavigateToProducts = { currentTab = KasirTab.PRODUK },
                            onOpenScanResi = {
                                viewModel.clearResiScan()
                                showScanResiDialog = true
                            },
                        )

                        KasirTab.GROSIR -> WholesaleScreen(
                            productsState = productsState,
                            storeProfile = storeProfile,
                            cart = cartState,
                            isSaving = isSaving,
                            onAddWholesale = viewModel::addWholesaleToCart,
                            onIncrementCartItem = viewModel::incrementCartItem,
                            onDecrementCartItem = viewModel::decrementCartItem,
                            onRemoveFromCart = viewModel::removeFromCart,
                            onClearCart = viewModel::clearCart,
                            onDiscountChange = viewModel::updateDiscount,
                            onItemDiscountChange = viewModel::updateItemDiscount,
                            onCustomerNameChange = viewModel::updateCustomerName,
                            onNoteChange = viewModel::updateNote,
                            onPaymentMethodChange = viewModel::updatePaymentMethod,
                            onCashReceivedChange = viewModel::updateCashReceivedInput,
                            onComputeTotals = viewModel::computeTotals,
                            onConfirmPay = { viewModel.completeCheckout() },
                            onSeedStarterProducts = viewModel::seedStarterProducts,
                            onNavigateToProducts = { currentTab = KasirTab.PRODUK },
                        )

                        KasirTab.PRODUK -> ProductsScreen(
                            productsState = productsState,
                            isSaving = isSaving,
                            onSaveProduct = viewModel::saveProduct,
                            onDeleteProduct = viewModel::deleteProduct,
                            onSeedStarterProducts = viewModel::seedStarterProducts,
                        )

                        KasirTab.RIWAYAT -> HistoryScreen(
                            transactionsState = transactionsState,
                            storeProfile = storeProfile,
                            onSelectTransaction = viewModel::showReceipt,
                            onOpenScanResi = {
                                viewModel.clearResiScan()
                                showScanResiDialog = true
                            },
                            expensesState = expensesState,
                            productsById = productsById,
                            isSaving = isSaving,
                            reportsJumpCounter = reportsJumpCounter,
                            onDeleteTransaction = viewModel::deleteTransaction,
                            onClearHistory = viewModel::clearTransactionHistory,
                            onOpenExpenses = { showExpensesScreen = true },
                        )

                        KasirTab.TOKO -> StoreSettingsScreen(
                            storeProfile = storeProfile,
                            isLocalMode = isLocalMode,
                            isSaving = isSaving,
                            themePalette = themePalette,
                            themeMode = themeMode,
                            printerSettings = printerSettings,
                            printerConnectionState = printerConnectionState,
                            isPrintingThermal = isPrintingThermal,
                            onThemePaletteChange = onThemePaletteChange,
                            onThemeModeChange = onThemeModeChange,
                            onPaperWidthChange = printerManager::updatePaperWidth,
                            onAutoCutChange = printerManager::updateAutoCut,
                            onOpenPrinterPicker = { showBluetoothPrinterDialog = true },
                            onDisconnectPrinter = {
                                printerManager.disconnect()
                                scope.launch {
                                    snackbarHostState.showSnackbar("Koneksi printer termal diputus.")
                                }
                            },
                            onTestPrint = {
                                if (!isPrintingThermal) {
                                    scope.launch {
                                        isPrintingThermal = true
                                        val result = printerManager.printTestPage(storeProfile.storeName)
                                        isPrintingThermal = false
                                        snackbarHostState.showSnackbar(
                                            result.getOrElse { it.message ?: "Gagal mengirim tes cetak." }
                                        )
                                    }
                                }
                            },
                            onSaveProfile = viewModel::saveStoreProfile,
                            onSwitchToGoogleAuth = onSwitchToGoogleAuth,
                            todayExpensesTotal = todayExpensesTotal,
                            expenseCount = allExpenses.size,
                            productCount = productsList.size,
                            transactionCount = allTransactions.size,
                            lastBackupInfo = lastBackupInfo,
                            onOpenExpenses = { showExpensesScreen = true },
                            onOpenReports = {
                                showExpensesScreen = false
                                reportsJumpCounter++
                                currentTab = KasirTab.RIWAYAT
                            },
                            onOpenScanResi = {
                                viewModel.clearResiScan()
                                showScanResiDialog = true
                            },
                            onOpenBackupDialog = { showBackupDialog = true },
                            onExportBackup = triggerExportBackup,
                            onShareBackup = triggerShareBackup,
                            onImportBackup = triggerImportBackup,
                        )
                    }
                }
            }
        }
    }

    val receipt = activeReceipt
    if (receipt != null) {
        ReceiptDialog(
            transaction = receipt,
            store = storeProfile,
            allowVoid = currentTab == KasirTab.RIWAYAT,
            printerSettings = printerSettings,
            printerConnectionState = printerConnectionState,
            isPrintingThermal = isPrintingThermal,
            onPrintThermal = {
                if (!isPrintingThermal) {
                    scope.launch {
                        isPrintingThermal = true
                        val result = printerManager.printReceipt(receipt, storeProfile)
                        isPrintingThermal = false
                        val msg = result.getOrElse { it.message ?: "Gagal mencetak struk termal." }
                        Toast.makeText(shellContext, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onOpenPrinterSettings = { showBluetoothPrinterDialog = true },
            onSettleUnpaid = viewModel::settleUnpaidTransaction,
            onVoidTransaction = viewModel::voidTransaction,
            onDismiss = viewModel::dismissReceipt,
        )
    }

    if (showScanResiDialog) {
        ScanResiDialog(
            scanState = resiScanState,
            isSaving = isSaving,
            onScanImageUri = viewModel::scanResiImage,
            onApplyBarcode = viewModel::applyLiveScannedBarcode,
            onRecordTransaction = { scanned ->
                viewModel.recordScannedResi(scanned) {
                    showScanResiDialog = false
                }
            },
            onLoadToCart = { scanned ->
                if (viewModel.loadScannedResiIntoCart(scanned)) {
                    showScanResiDialog = false
                    currentTab = KasirTab.KASIR
                }
            },
            onDismiss = {
                viewModel.clearResiScan()
                showScanResiDialog = false
            },
        )
    }

    if (showBluetoothPrinterDialog) {
        BluetoothPrinterDialog(
            printerManager = printerManager,
            settings = printerSettings,
            connectionState = printerConnectionState,
            pairedDevices = pairedPrinters,
            discoveredDevices = discoveredPrinters,
            isScanning = isScanningPrinters,
            onDismiss = { showBluetoothPrinterDialog = false },
        )
    }

    if (showBackupDialog) {
        BackupManagementDialog(
            productCount = productsList.size,
            transactionCount = allTransactions.size,
            expenseCount = allExpenses.size,
            lastBackupInfo = lastBackupInfo,
            isBusy = isProcessingBackup || isSaving,
            onExportFile = triggerExportBackup,
            onShareFile = triggerShareBackup,
            onImportFile = triggerImportBackup,
            onDismiss = { showBackupDialog = false },
        )
    }

    val restoreCandidate = pendingRestoreBundle
    if (restoreCandidate != null) {
        RestorePreviewDialog(
            bundle = restoreCandidate,
            isRestoring = isSaving,
            onConfirmRestore = { mode ->
                viewModel.restoreFromBackup(restoreCandidate, mode) {
                    if (restoreCandidate.categoryPresets.isNotEmpty()) {
                        CategoryPresetStore.save(shellContext, restoreCandidate.categoryPresets)
                    }
                    pendingRestoreBundle = null
                    showBackupDialog = false
                }
            },
            onDismiss = {
                if (!isSaving) pendingRestoreBundle = null
            },
        )
    }
}
