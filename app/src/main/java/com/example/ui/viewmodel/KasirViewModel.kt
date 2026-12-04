package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.FirebaseResiScannerService
import com.example.data.ai.ResiScanUiState
import com.example.data.ai.ResiScanner
import com.example.data.ai.ScannedResiResult
import com.example.data.model.CartItem
import com.example.data.model.Expense
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.UiState
import com.example.data.repository.PosDataSource
import com.example.util.PosBackupBundle
import com.example.util.PosBackupCodec
import com.example.util.RestoreMode
import com.example.util.RestoreResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CartUiState(
    val items: List<CartItem> = emptyList(),
    val saleMode: SaleMode = SaleMode.RETAIL,
    val discountAmount: Long = 0L,
    val customerName: String = "",
    val note: String = "",
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val cashReceivedInput: String = "",
    val isProcessing: Boolean = false,
) {
    val itemCount: Long get() = items.sumOf { it.quantity }
    val subtotal: Long get() = items.sumOf { it.subtotal }
    val totalWholesaleSavings: Long get() = items.sumOf { it.savingsAmount }
}

class KasirViewModel(
    private val repository: PosDataSource,
    private val currentUserId: String,
    private val resiScanner: ResiScanner = FirebaseResiScannerService(),
) : ViewModel() {

    val productsState: StateFlow<UiState<List<Product>>> =
        repository.observeProducts(currentUserId)
            .map<List<Product>, UiState<List<Product>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing products", root)
                emit(UiState.Error(root.localizedMessage ?: "Gagal memuat produk"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val transactionsState: StateFlow<UiState<List<PosTransaction>>> =
        repository.observeTransactions(currentUserId)
            .map<List<PosTransaction>, UiState<List<PosTransaction>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing transactions", root)
                emit(UiState.Error(root.localizedMessage ?: "Gagal memuat riwayat transaksi"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val expensesState: StateFlow<UiState<List<Expense>>> =
        repository.observeExpenses(currentUserId)
            .map<List<Expense>, UiState<List<Expense>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing expenses", root)
                emit(UiState.Error(root.localizedMessage ?: "Gagal memuat pengeluaran"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val storeProfileState: StateFlow<StoreProfile> =
        repository.observeStoreProfile(currentUserId)
            .map { it ?: StoreProfile(userId = currentUserId) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing store profile", firestoreError ?: error)
                emit(StoreProfile(userId = currentUserId))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = StoreProfile(userId = currentUserId),
            )

    private val _cartState = MutableStateFlow(CartUiState())
    val cartState: StateFlow<CartUiState> = _cartState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("Semua")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _activeReceipt = MutableStateFlow<PosTransaction?>(null)
    val activeReceipt: StateFlow<PosTransaction?> = _activeReceipt.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _resiScanState = MutableStateFlow<ResiScanUiState>(ResiScanUiState.Idle)
    val resiScanState: StateFlow<ResiScanUiState> = _resiScanState.asStateFlow()

    private var activeScanJob: Job? = null

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun addToCart(product: Product, variant: ProductVariant? = null) {
        addProductWithQty(
            product = product,
            qtyToAdd = 1L,
            forceWholesale = false,
            variant = variant,
        )
    }

    fun addWholesaleToCart(product: Product, qtyToAdd: Long, variant: ProductVariant? = null) {
        addProductWithQty(
            product = product,
            qtyToAdd = qtyToAdd.coerceAtLeast(1L),
            forceWholesale = product.wholesalePrice > 0L,
            variant = variant,
        )
    }

    private fun addProductWithQty(
        product: Product,
        qtyToAdd: Long,
        forceWholesale: Boolean,
        variant: ProductVariant? = null,
    ) {
        if (product.trackStock && product.stock <= 0L) {
            _statusMessage.value = "${product.name} sedang habis stoknya."
            return
        }
        val cleanVariantId = variant?.id?.trim().orEmpty()
        val cleanVariantName = variant?.name?.trim().orEmpty()
        val targetCartKey = if (cleanVariantId.isNotBlank()) "${product.id}__${cleanVariantId}" else product.id
        val effectiveRetailPrice = product.effectivePriceFor(variant)
        val effectiveCostPrice = product.effectiveCostPriceFor(variant)

        _cartState.update { state ->
            val otherVariantsQty = state.items
                .filter { it.productId == product.id && it.cartKey != targetCartKey }
                .sumOf { it.quantity }
            val existing = state.items.firstOrNull { it.cartKey == targetCartKey }
            val updatedItems = if (existing != null) {
                val targetQty = existing.quantity + qtyToAdd
                if (product.trackStock && (otherVariantsQty + targetQty) > product.stock) {
                    _statusMessage.value = "Stok ${product.name} tersisa ${product.stock} ${product.unit}."
                    return@update state
                }
                state.items.map { item ->
                    if (item.cartKey == targetCartKey) {
                        item.copy(
                            quantity = targetQty,
                            forceWholesale = item.forceWholesale || forceWholesale,
                        )
                    } else {
                        item
                    }
                }
            } else {
                if (product.trackStock && (otherVariantsQty + qtyToAdd) > product.stock) {
                    _statusMessage.value = "Stok ${product.name} tersisa ${product.stock} ${product.unit}."
                    return@update state
                }
                state.items + CartItem(
                    productId = product.id,
                    name = product.name,
                    retailPrice = effectiveRetailPrice,
                    costPrice = effectiveCostPrice,
                    wholesalePrice = product.wholesalePrice,
                    wholesaleMinQty = product.wholesaleMinQty,
                    wholesaleUnit = product.wholesaleUnit,
                    forceWholesale = forceWholesale,
                    quantity = qtyToAdd,
                    unit = product.unit,
                    trackStock = product.trackStock,
                    availableStock = product.stock,
                    variantId = cleanVariantId,
                    variantName = cleanVariantName,
                )
            }
            val nextMode = if (forceWholesale || updatedItems.any { it.wholesaleActive }) {
                SaleMode.WHOLESALE
            } else {
                state.saleMode
            }
            state.copy(items = updatedItems, saleMode = nextMode)
        }
    }

    fun addCustomItemToCart(name: String, price: Long, quantity: Long) {
        val cleanName = name.trim().take(80)
        if (cleanName.isEmpty() || price < 0L || quantity < 1L) {
            _statusMessage.value = "Nama dan harga item manual harus valid."
            return
        }
        val customId = "custom_${System.currentTimeMillis()}"
        _cartState.update { state ->
            state.copy(
                items = state.items + CartItem(
                    productId = customId,
                    name = cleanName,
                    retailPrice = price,
                    quantity = quantity,
                    unit = "pcs",
                    trackStock = false,
                    availableStock = 9999L,
                )
            )
        }
    }

    fun incrementCartItem(cartKey: String) {
        _cartState.update { state ->
            val targetItem = state.items.firstOrNull { it.cartKey == cartKey || it.productId == cartKey }
                ?: return@update state
            val totalQtyForProduct = state.items
                .filter { it.productId == targetItem.productId }
                .sumOf { it.quantity }
            val updated = state.items.map { item ->
                if (item.cartKey == targetItem.cartKey) {
                    if (item.trackStock && totalQtyForProduct >= item.availableStock) {
                        _statusMessage.value = "Mencapai batas stok (${item.availableStock} ${item.unit})."
                        item
                    } else {
                        item.copy(quantity = item.quantity + 1L)
                    }
                } else {
                    item
                }
            }
            state.copy(items = updated)
        }
    }

    fun decrementCartItem(cartKey: String) {
        _cartState.update { state ->
            val updated = state.items.mapNotNull { item ->
                if (item.cartKey == cartKey || (cartKey == item.productId && item.variantId.isBlank())) {
                    if (item.quantity <= 1L) null else item.copy(quantity = item.quantity - 1L)
                } else {
                    item
                }
            }
            val nextMode = if (updated.isEmpty()) SaleMode.RETAIL else state.saleMode
            state.copy(items = updated, saleMode = nextMode)
        }
    }

    fun removeFromCart(cartKey: String) {
        _cartState.update { state ->
            val updated = state.items.filterNot {
                it.cartKey == cartKey || (cartKey == it.productId && it.variantId.isBlank())
            }
            val nextMode = if (updated.isEmpty()) SaleMode.RETAIL else state.saleMode
            state.copy(items = updated, saleMode = nextMode)
        }
    }

    fun clearCart() {
        _cartState.value = CartUiState()
    }

    fun updateDiscount(amount: Long) {
        _cartState.update { it.copy(discountAmount = amount.coerceAtLeast(0L)) }
    }

    fun updateItemDiscount(cartKey: String, amount: Long) {
        _cartState.update { state ->
            val updated = state.items.map { item ->
                if (item.cartKey == cartKey || (cartKey == item.productId && item.variantId.isBlank())) {
                    item.copy(unitDiscountAmount = amount.coerceIn(0L, item.unitPrice.coerceAtLeast(0L)))
                } else {
                    item
                }
            }
            state.copy(items = updated)
        }
    }

    fun updateCustomerName(name: String) {
        _cartState.update { it.copy(customerName = name.take(60)) }
    }

    fun updateNote(note: String) {
        _cartState.update { it.copy(note = note.take(150)) }
    }

    fun updatePaymentMethod(method: PaymentMethod) {
        _cartState.update { it.copy(paymentMethod = method) }
    }

    fun updateCashReceivedInput(input: String) {
        val digitsOnly = input.filter { it.isDigit() }.take(12)
        _cartState.update { it.copy(cashReceivedInput = digitsOnly) }
    }

    fun computeTotals(cart: CartUiState, store: StoreProfile): Triple<Long, Long, Long> {
        val itemDiscounts = cart.items.sumOf { it.effectiveDiscount }
        val cleanDiscount = (itemDiscounts + cart.discountAmount).coerceIn(0L, cart.subtotal)
        val afterDiscount = (cart.subtotal - cleanDiscount).coerceAtLeast(0L)
        val taxAmount = ((afterDiscount * store.taxPercent) / 100.0).toLong().coerceAtLeast(0L)
        val total = (afterDiscount + taxAmount).coerceAtLeast(0L)
        return Triple(cleanDiscount, taxAmount, total)
    }

    fun completeCheckout(onSuccess: () -> Unit = {}) {
        val cart = _cartState.value
        if (cart.items.isEmpty() || cart.isProcessing) return

        val store = storeProfileState.value
        val (cleanDiscount, taxAmount, totalAmount) = computeTotals(cart, store)
        val cashReceived = when (cart.paymentMethod) {
            PaymentMethod.CASH -> cart.cashReceivedInput.toLongOrNull() ?: totalAmount
            PaymentMethod.UNPAID -> 0L
            else -> totalAmount
        }

        if (cart.paymentMethod == PaymentMethod.CASH && cashReceived < totalAmount) {
            _statusMessage.value = "Uang diterima kurang dari total tagihan."
            return
        }

        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val productsById = currentProducts.associateBy { it.id }
        val effectiveMode = if (cart.saleMode == SaleMode.WHOLESALE || cart.items.any { it.wholesaleActive }) {
            SaleMode.WHOLESALE
        } else {
            SaleMode.RETAIL
        }

        _cartState.update { it.copy(isProcessing = true) }
        viewModelScope.launch {
            val result = repository.completeCheckout(
                userId = currentUserId,
                cartItems = cart.items,
                productsById = productsById,
                discountAmount = cleanDiscount,
                taxAmount = taxAmount,
                paymentMethod = cart.paymentMethod,
                saleMode = effectiveMode,
                cashReceived = cashReceived,
                customerName = cart.customerName,
                note = cart.note,
            )
            result.onSuccess { tx ->
                _cartState.value = CartUiState()
                _activeReceipt.value = tx
                onSuccess()
            }.onFailure { err ->
                _cartState.update { it.copy(isProcessing = false) }
                _statusMessage.value = err.localizedMessage ?: "Transaksi gagal disimpan."
            }
        }
    }

    fun showReceipt(tx: PosTransaction) {
        _activeReceipt.value = tx
    }

    fun dismissReceipt() {
        _activeReceipt.value = null
    }

    fun saveProduct(product: Product, onSaved: () -> Unit = {}) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.saveProduct(currentUserId, product)
            _isSaving.value = false
            result.onSuccess {
                _statusMessage.value = if (product.id.isBlank()) {
                    "Produk \"${product.name}\" ditambahkan."
                } else {
                    "Produk \"${product.name}\" diperbarui."
                }
                onSaved()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menyimpan produk."
            }
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            val result = repository.deleteProduct(currentUserId, product.id)
            result.onSuccess {
                _statusMessage.value = "Produk \"${product.name}\" dihapus."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menghapus produk."
            }
        }
    }

    fun seedStarterProducts() {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.seedStarterProducts(currentUserId)
            _isSaving.value = false
            result.onSuccess {
                _statusMessage.value = "8 produk contoh (eceran & grosir) berhasil dimuat."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal memuat produk contoh."
            }
        }
    }

    fun settleUnpaidTransaction(
        transaction: PosTransaction,
        method: PaymentMethod,
        cashReceived: Long,
    ) {
        if (method == PaymentMethod.UNPAID) {
            _statusMessage.value = "Pilih Tunai, QRIS, atau Transfer untuk melunasi."
            return
        }
        if (method == PaymentMethod.CASH && cashReceived < transaction.totalAmount) {
            _statusMessage.value = "Uang diterima kurang dari total tagihan."
            return
        }
        val paidAmount = if (method == PaymentMethod.CASH) cashReceived else transaction.totalAmount
        val changeAmount = (paidAmount - transaction.totalAmount).coerceAtLeast(0L)

        viewModelScope.launch {
            val result = repository.settleUnpaidTransaction(
                userId = currentUserId,
                transactionId = transaction.id,
                totalAmount = transaction.totalAmount,
                paymentMethod = method,
                cashReceived = paidAmount,
            )
            result.onSuccess {
                _activeReceipt.update { current ->
                    if (current?.id == transaction.id) {
                        current.copy(
                            status = TransactionStatus.COMPLETED.code,
                            paymentMethod = method.code,
                            cashReceived = paidAmount,
                            changeAmount = changeAmount,
                        )
                    } else {
                        current
                    }
                }
                _statusMessage.value = "Transaksi ${transaction.receiptNumber} ditandai Lunas."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal melunasi transaksi."
            }
        }
    }

    fun voidTransaction(txId: String) {
        viewModelScope.launch {
            val result = repository.voidTransaction(currentUserId, txId)
            result.onSuccess {
                _activeReceipt.update { current ->
                    if (current?.id == txId) current.copy(status = "VOID") else current
                }
                _statusMessage.value = "Transaksi berhasil dibatalkan (VOID)."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal membatalkan transaksi."
            }
        }
    }

    fun deleteTransaction(transaction: PosTransaction) {
        if (transaction.id.isBlank() || _isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.deleteTransaction(currentUserId, transaction.id)
            _isSaving.value = false
            result.onSuccess {
                _activeReceipt.update { current ->
                    if (current?.id == transaction.id) null else current
                }
                _statusMessage.value = "Transaksi ${transaction.receiptNumber} berhasil dihapus."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menghapus transaksi."
            }
        }
    }

    fun clearTransactionHistory() {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.clearTransactionHistory(currentUserId)
            _isSaving.value = false
            result.onSuccess {
                _activeReceipt.value = null
                _statusMessage.value = "Semua riwayat transaksi berhasil dibersihkan."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal membersihkan riwayat transaksi."
            }
        }
    }

    fun saveExpense(expense: Expense, onSaved: () -> Unit = {}) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.saveExpense(currentUserId, expense)
            _isSaving.value = false
            result.onSuccess {
                _statusMessage.value = if (expense.id.isBlank()) {
                    "Pengeluaran \"${expense.title}\" dicatat."
                } else {
                    "Pengeluaran \"${expense.title}\" diperbarui."
                }
                onSaved()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menyimpan pengeluaran."
            }
        }
    }

    fun deleteExpense(expense: Expense) {
        viewModelScope.launch {
            val result = repository.deleteExpense(currentUserId, expense.id)
            result.onSuccess {
                _statusMessage.value = "Pengeluaran \"${expense.title}\" dihapus."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menghapus pengeluaran."
            }
        }
    }

    fun clearAllExpenses() {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.clearExpenses(currentUserId)
            _isSaving.value = false
            result.onSuccess {
                _statusMessage.value = "Semua catatan pengeluaran dibersihkan."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal membersihkan pengeluaran."
            }
        }
    }

    fun saveStoreProfile(profile: StoreProfile) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.saveStoreProfile(currentUserId, profile)
            _isSaving.value = false
            result.onSuccess {
                _statusMessage.value = "Pengaturan toko disimpan."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal menyimpan pengaturan toko."
            }
        }
    }

    fun scanResiImage(context: Context, imageUri: Uri) {
        activeScanJob?.cancel()
        activeScanJob = viewModelScope.launch {
            _resiScanState.value = ResiScanUiState.Scanning
            var preparedBitmap: android.graphics.Bitmap? = null
            try {
                preparedBitmap = FirebaseResiScannerService.decodeAndPrepareBitmap(context, imageUri)
                val parsed = resiScanner.scanResiBitmap(preparedBitmap)
                _resiScanState.value = ResiScanUiState.Success(parsed)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Resi scanning timed out", e)
                _resiScanState.value = ResiScanUiState.Error(
                    "Waktu pemindaian habis (60 detik). Pastikan koneksi internet stabil dan coba lagi."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to scan resi image", e)
                _resiScanState.value = ResiScanUiState.Error(
                    e.localizedMessage ?: "Gagal membaca gambar resi."
                )
            } finally {
                if (preparedBitmap != null && !preparedBitmap.isRecycled) {
                    preparedBitmap.recycle()
                }
            }
        }
    }

    fun clearResiScan() {
        activeScanJob?.cancel()
        activeScanJob = null
        _resiScanState.value = ResiScanUiState.Idle
    }

    fun applyLiveScannedBarcode(rawBarcode: String) {
        val parsed = com.example.data.ai.ShopeeResiParser.parse(
            barcodes = listOf(rawBarcode),
            ocrText = rawBarcode,
        )
        if (parsed.receiptNumber.isNotBlank() || parsed.items.isNotEmpty()) {
            activeScanJob?.cancel()
            activeScanJob = null
            _resiScanState.value = ResiScanUiState.Success(parsed)
        } else {
            _resiScanState.value = ResiScanUiState.Error("Barcode terdeteksi ($rawBarcode), silakan ambil foto penuh agar detail resi terbaca.")
        }
    }

    fun recordScannedResi(
        scanned: ScannedResiResult,
        onRecorded: () -> Unit = {},
    ) {
        if (_isSaving.value) return
        val validItems = scanned.items.filter { it.name.trim().isNotEmpty() && it.quantity > 0L }
        if (validItems.isEmpty()) {
            _statusMessage.value = "Tambahkan minimal 1 item resi sebelum mencatat transaksi."
            return
        }

        val cartItems = validItems.mapIndexed { idx, item ->
            CartItem(
                productId = "scan_${System.currentTimeMillis()}_$idx",
                name = item.name.trim().take(80),
                retailPrice = item.unitPrice.coerceAtLeast(0L),
                quantity = item.quantity.coerceAtLeast(1L),
                unit = "pcs",
                trackStock = false,
                availableStock = 9999L,
            )
        }
        val cleanSubtotal = cartItems.sumOf { it.subtotal }
        val cleanDiscount = scanned.discountAmount.coerceIn(0L, cleanSubtotal)
        val cleanTax = scanned.taxAmount.coerceAtLeast(0L)
        val totalAmount = (cleanSubtotal - cleanDiscount + cleanTax).coerceAtLeast(0L)
        val cashReceived = when (scanned.paymentMethod) {
            PaymentMethod.CASH -> scanned.cashReceived.coerceAtLeast(totalAmount)
            PaymentMethod.UNPAID -> 0L
            else -> totalAmount
        }
        val combinedNote = buildString {
            if (scanned.note.isNotBlank()) append(scanned.note.trim())
            if (scanned.receiptNumber.isNotBlank() && !scanned.note.contains(scanned.receiptNumber, ignoreCase = true)) {
                if (isNotEmpty()) append(" • ")
                append("Resi: ${scanned.receiptNumber.trim()}")
            }
        }.take(150)

        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.recordScannedTransaction(
                userId = currentUserId,
                receiptNumber = scanned.receiptNumber,
                items = cartItems,
                discountAmount = cleanDiscount,
                taxAmount = cleanTax,
                paymentMethod = scanned.paymentMethod,
                saleMode = scanned.saleMode,
                cashReceived = cashReceived,
                customerName = scanned.customerName,
                note = combinedNote,
            )
            _isSaving.value = false
            result.onSuccess { tx ->
                _resiScanState.value = ResiScanUiState.Idle
                _activeReceipt.value = tx
                _statusMessage.value = "Resi ${tx.receiptNumber} berhasil dicatat otomatis."
                onRecorded()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal mencatat transaksi resi."
            }
        }
    }

    fun loadScannedResiIntoCart(scanned: ScannedResiResult): Boolean {
        val validItems = scanned.items.filter { it.name.trim().isNotEmpty() && it.quantity > 0L }
        if (validItems.isEmpty()) {
            _statusMessage.value = "Tidak ada item yang dapat dimasukkan ke keranjang."
            return false
        }
        val now = System.currentTimeMillis()
        val mappedItems = validItems.mapIndexed { idx, item ->
            CartItem(
                productId = "scan_${now}_$idx",
                name = item.name.trim().take(80),
                retailPrice = item.unitPrice.coerceAtLeast(0L),
                quantity = item.quantity.coerceAtLeast(1L),
                unit = "pcs",
                trackStock = false,
                availableStock = 9999L,
            )
        }
        val mergedNote = buildString {
            if (scanned.receiptNumber.isNotBlank()) append("No. Resi: ${scanned.receiptNumber.trim()}")
            if (scanned.note.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(scanned.note.trim())
            }
        }.take(150)

        _cartState.update { current ->
            val allItems = current.items + mappedItems
            CartUiState(
                items = allItems,
                saleMode = scanned.saleMode,
                discountAmount = (current.discountAmount + scanned.discountAmount).coerceAtLeast(0L),
                customerName = scanned.customerName.ifBlank { current.customerName }.take(60),
                note = mergedNote.ifBlank { current.note }.take(150),
                paymentMethod = scanned.paymentMethod,
                cashReceivedInput = if (scanned.cashReceived > 0L) scanned.cashReceived.toString() else "",
            )
        }
        _resiScanState.value = ResiScanUiState.Idle
        _statusMessage.value = "${mappedItems.size} item dari resi dimasukkan ke keranjang."
        return true
    }

    fun buildCurrentBackupBundle(
        isLocalMode: Boolean,
        categoryPresets: List<String>,
    ): PosBackupBundle {
        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val currentTransactions = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        val currentExpenses = (expensesState.value as? UiState.Success)?.data.orEmpty()
        return PosBackupBundle(
            schemaVersion = PosBackupCodec.CURRENT_SCHEMA_VERSION,
            appName = PosBackupCodec.EXPECTED_APP_NAME,
            exportedAtMillis = System.currentTimeMillis(),
            sourceMode = if (isLocalMode) "LOCAL" else "CLOUD",
            storeProfile = storeProfileState.value,
            categoryPresets = categoryPresets,
            products = currentProducts,
            transactions = currentTransactions,
            expenses = currentExpenses,
        )
    }

    fun restoreFromBackup(
        bundle: PosBackupBundle,
        mode: RestoreMode,
        onSuccess: (RestoreResult) -> Unit = {},
    ) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val result = repository.restoreBackup(currentUserId, bundle, mode)
            _isSaving.value = false
            result.onSuccess { summary ->
                _activeReceipt.value = null
                _statusMessage.value = "Pemulihan selesai: ${summary.restoredProducts} produk, " +
                    "${summary.restoredTransactions} transaksi, ${summary.restoredExpenses} pengeluaran."
                onSuccess(summary)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Gagal memulihkan data backup."
            }
        }
    }

    fun showMessage(message: String) {
        _statusMessage.value = message
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private companion object {
        const val TAG = "KasirVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
