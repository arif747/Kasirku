package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.CartItem
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionItem
import com.example.data.model.TransactionStatus
import com.example.util.PosBackupBundle
import com.example.util.PosBackupCodec
import com.example.util.RestoreMode
import com.example.util.RestoreResult
import com.example.util.generateReceiptNumber
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

class PosRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : PosDataSource {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthorizedUser(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
        check(uid == expectedUserId) { "Sesi akun berubah. Silakan muat ulang." }
        return uid
    }

    override fun observeStoreProfile(userId: String): Flow<StoreProfile?> =
        db.collection("users")
            .document(userId)
            .collection("store")
            .document("profile")
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) {
                    null
                } else {
                    snapshot.toObject(
                        StoreProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
            }

    override suspend fun saveStoreProfile(userId: String, profile: StoreProfile): Result<Unit> {
        val docPath = "users/$userId/store/profile"
        return try {
            val uid = requireAuthorizedUser(userId)
            val cleanName = profile.storeName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Nama toko wajib diisi." }
            val cleanAddress = profile.address.trim().take(150)
            val cleanPhone = profile.phone.trim().take(30)
            val cleanFooter = profile.receiptFooter.trim().take(120)
            val cleanTax = profile.taxPercent.coerceIn(0.0, 30.0)

            val docRef = db.collection("users").document(uid)
                .collection("store").document("profile")
            val exists = docRef.get().await().exists()

            if (!exists) {
                val payload = mapOf(
                    "userId" to uid,
                    "storeName" to cleanName,
                    "address" to cleanAddress,
                    "phone" to cleanPhone,
                    "receiptFooter" to cleanFooter,
                    "taxPercent" to cleanTax,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            } else {
                val payload = mapOf(
                    "storeName" to cleanName,
                    "address" to cleanAddress,
                    "phone" to cleanPhone,
                    "receiptFooter" to cleanFooter,
                    "taxPercent" to cleanTax,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override fun observeProducts(userId: String): Flow<List<Product>> =
        db.collection("users")
            .document(userId)
            .collection("products")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Product::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.name.lowercase() }
            }

    override suspend fun saveProduct(userId: String, product: Product): Result<Unit> {
        val isCreate = product.id.isBlank()
        val op = if (isCreate) OperationType.CREATE else OperationType.UPDATE
        var docPath = "users/$userId/products/${product.id}"
        return try {
            val uid = requireAuthorizedUser(userId)
            val cleanName = product.name.trim().take(80)
            val cleanCategory = product.category.trim().ifBlank { "Umum" }.take(40)
            val cleanUnit = product.unit.trim().ifBlank { "pcs" }.take(20)
            val cleanWholesaleUnit = product.wholesaleUnit.trim().take(20)
            val cleanSku = product.sku.trim().take(40)
            val cleanPrice = product.price.coerceIn(0L, 1_000_000_000L)
            val cleanCostPrice = product.costPrice.coerceIn(0L, 1_000_000_000L)
            val cleanWholesalePrice = product.wholesalePrice.coerceIn(0L, 1_000_000_000L)
            val cleanWholesaleMinQty = product.wholesaleMinQty.coerceIn(0L, 100_000L)
            val cleanStock = product.stock.coerceIn(0L, 1_000_000L)
            require(cleanName.isNotEmpty()) { "Nama produk wajib diisi." }

            val cleanVariantsPayload = sanitizeVariantsPayload(product.variants)
            val colRef = db.collection("users").document(uid).collection("products")
            if (isCreate) {
                val docRef = colRef.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "category" to cleanCategory,
                    "price" to cleanPrice,
                    "costPrice" to cleanCostPrice,
                    "wholesalePrice" to cleanWholesalePrice,
                    "wholesaleMinQty" to cleanWholesaleMinQty,
                    "wholesaleUnit" to cleanWholesaleUnit,
                    "stock" to cleanStock,
                    "trackStock" to product.trackStock,
                    "unit" to cleanUnit,
                    "sku" to cleanSku,
                    "variants" to cleanVariantsPayload,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            } else {
                val docRef = colRef.document(product.id)
                docPath = docRef.path
                val payload = mapOf(
                    "name" to cleanName,
                    "category" to cleanCategory,
                    "price" to cleanPrice,
                    "costPrice" to cleanCostPrice,
                    "wholesalePrice" to cleanWholesalePrice,
                    "wholesaleMinQty" to cleanWholesaleMinQty,
                    "wholesaleUnit" to cleanWholesaleUnit,
                    "stock" to cleanStock,
                    "trackStock" to product.trackStock,
                    "unit" to cleanUnit,
                    "sku" to cleanSku,
                    "variants" to cleanVariantsPayload,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteProduct(userId: String, productId: String): Result<Unit> {
        val docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(productId.isNotBlank()) { "ID produk tidak valid." }
            db.collection("users").document(uid)
                .collection("products").document(productId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun seedStarterProducts(userId: String): Result<Unit> {
        val colPath = "users/$userId/products"
        return try {
            val uid = requireAuthorizedUser(userId)
            val colRef = db.collection("users").document(uid).collection("products")
            val starterItems = listOf(
                Triple("Es Kopi Susu Aren", "Minuman", 18000L) to listOf(15000L, 10L, "cup", 40L, "pack", 10000L),
                Triple("Americano Dingin", "Minuman", 15000L) to listOf(12500L, 10L, "cup", 35L, "pack", 8000L),
                Triple("Matcha Latte", "Minuman", 22000L) to listOf(18500L, 6L, "cup", 25L, "pack", 13000L),
                Triple("Teh Tarik Klasik", "Minuman", 12000L) to listOf(9500L, 12L, "cup", 50L, "lusin", 6500L),
                Triple("Nasi Goreng Spesial", "Makanan", 28000L) to listOf(24000L, 5L, "porsi", 20L, "paket", 17000L),
                Triple("Mie Goreng Jawa", "Makanan", 24000L) to listOf(20500L, 5L, "porsi", 20L, "paket", 14500L),
                Triple("Roti Bakar Coklat Keju", "Snack", 16000L) to listOf(13500L, 5L, "porsi", 30L, "box", 9500L),
                Triple("Air Mineral 600ml", "Minuman", 4000L) to listOf(2800L, 24L, "botol", 120L, "dus", 2200L),
            )
            val batch = db.batch()
            starterItems.forEachIndexed { index, (meta, extra) ->
                val docRef = colRef.document()
                val payload = mapOf(
                    "userId" to uid,
                    "name" to meta.first,
                    "category" to meta.second,
                    "price" to meta.third,
                    "costPrice" to (extra[5] as Long),
                    "wholesalePrice" to (extra[0] as Long),
                    "wholesaleMinQty" to (extra[1] as Long),
                    "wholesaleUnit" to (extra[4] as String),
                    "stock" to (extra[3] as Long),
                    "trackStock" to true,
                    "unit" to (extra[2] as String),
                    "sku" to "PRD-00${index + 1}",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                batch.set(docRef, payload)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, colPath)
            Result.failure(e)
        }
    }

    override fun observeTransactions(userId: String): Flow<List<PosTransaction>> =
        db.collection("users")
            .document(userId)
            .collection("transactions")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    PosTransaction::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    override suspend fun completeCheckout(
        userId: String,
        cartItems: List<CartItem>,
        productsById: Map<String, Product>,
        discountAmount: Long,
        taxAmount: Long,
        paymentMethod: PaymentMethod,
        saleMode: SaleMode,
        cashReceived: Long,
        customerName: String,
        note: String,
    ): Result<PosTransaction> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(cartItems.isNotEmpty() && cartItems.size <= 100) {
                "Keranjang minimal 1 item dan maksimal 100 item."
            }

            val lineItems = cartItems.map { item ->
                val lineSubtotal = (item.unitPrice * item.quantity).coerceAtLeast(0L)
                val resolvedCost = item.costPrice.takeIf { it > 0L }
                    ?: productsById[item.productId]?.costPrice
                    ?: 0L
                TransactionItem(
                    productId = item.productId,
                    name = item.displayName.take(80),
                    unitPrice = item.unitPrice.coerceAtLeast(0L),
                    costPrice = resolvedCost.coerceAtLeast(0L),
                    quantity = item.quantity.coerceAtLeast(1L),
                    subtotal = lineSubtotal,
                    discountAmount = item.effectiveDiscount.coerceIn(0L, lineSubtotal),
                )
            }
            val itemCount = lineItems.sumOf { it.quantity }.coerceIn(1L, 10_000L)
            val subtotal = lineItems.sumOf { it.subtotal }.coerceIn(0L, 1_000_000_000L)
            val itemDiscountSum = lineItems.sumOf { it.discountAmount }
            val cleanDiscount = maxOf(discountAmount, itemDiscountSum).coerceIn(0L, subtotal)
            val afterDiscount = (subtotal - cleanDiscount).coerceAtLeast(0L)
            val cleanTax = taxAmount.coerceIn(0L, 1_000_000_000L)
            val totalAmount = (afterDiscount + cleanTax).coerceIn(0L, 1_000_000_000L)

            val isUnpaid = paymentMethod == PaymentMethod.UNPAID
            val paidAmount = when (paymentMethod) {
                PaymentMethod.CASH -> cashReceived.coerceAtLeast(totalAmount)
                PaymentMethod.UNPAID -> 0L
                else -> totalAmount
            }
            val changeAmount = if (isUnpaid) 0L else (paidAmount - totalAmount).coerceAtLeast(0L)
            val txStatus = if (isUnpaid) TransactionStatus.UNPAID.code else TransactionStatus.COMPLETED.code

            val cleanCustomer = customerName.trim().take(60)
            val cleanNote = note.trim().take(150)
            val receiptNumber = generateReceiptNumber()

            val txDocRef = db.collection("users").document(uid)
                .collection("transactions").document()
            docPath = txDocRef.path

            val itemsPayload = lineItems.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "name" to item.name,
                    "unitPrice" to item.unitPrice,
                    "costPrice" to item.costPrice,
                    "quantity" to item.quantity,
                    "subtotal" to item.subtotal,
                    "discountAmount" to item.discountAmount,
                )
            }

            val txPayload = mapOf(
                "userId" to uid,
                "receiptNumber" to receiptNumber,
                "customerName" to cleanCustomer,
                "saleMode" to saleMode.code,
                "items" to itemsPayload,
                "itemCount" to itemCount,
                "subtotal" to subtotal,
                "discountAmount" to cleanDiscount,
                "taxAmount" to cleanTax,
                "totalAmount" to totalAmount,
                "paymentMethod" to paymentMethod.code,
                "cashReceived" to paidAmount,
                "changeAmount" to changeAmount,
                "status" to txStatus,
                "note" to cleanNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(txDocRef, txPayload)

            val qtyByProductId = cartItems.groupBy { it.productId }
                .mapValues { (_, list) -> list.sumOf { it.quantity } }

            qtyByProductId.forEach { (productId, totalSoldQty) ->
                val product = productsById[productId]
                if (product != null && product.trackStock && product.id.isNotBlank()) {
                    val newStock = (product.stock - totalSoldQty).coerceIn(0L, 1_000_000L)
                    val productRef = db.collection("users").document(uid)
                        .collection("products").document(product.id)
                    batch.update(
                        productRef,
                        mapOf(
                            "stock" to newStock,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }

            batch.commit().await()

            val createdTx = PosTransaction(
                id = txDocRef.id,
                userId = uid,
                receiptNumber = receiptNumber,
                customerName = cleanCustomer,
                saleMode = saleMode.code,
                items = lineItems,
                itemCount = itemCount,
                subtotal = subtotal,
                discountAmount = cleanDiscount,
                taxAmount = cleanTax,
                totalAmount = totalAmount,
                paymentMethod = paymentMethod.code,
                cashReceived = paidAmount,
                changeAmount = changeAmount,
                status = txStatus,
                note = cleanNote,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now(),
            )
            Result.success(createdTx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun recordScannedTransaction(
        userId: String,
        receiptNumber: String,
        items: List<CartItem>,
        discountAmount: Long,
        taxAmount: Long,
        paymentMethod: PaymentMethod,
        saleMode: SaleMode,
        cashReceived: Long,
        customerName: String,
        note: String,
    ): Result<PosTransaction> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(items.isNotEmpty() && items.size <= 100) {
                "Minimal 1 item dan maksimal 100 item untuk dicatat."
            }

            val lineItems = items.map { item ->
                val qty = item.quantity.coerceIn(1L, 10_000L)
                val price = item.unitPrice.coerceIn(0L, 1_000_000_000L)
                TransactionItem(
                    productId = item.productId.ifBlank { "scan_${System.currentTimeMillis()}" },
                    name = item.name.trim().ifBlank { "Item Resi" }.take(80),
                    unitPrice = price,
                    costPrice = item.costPrice.coerceAtLeast(0L),
                    quantity = qty,
                    subtotal = (price * qty).coerceIn(0L, 1_000_000_000L),
                )
            }
            val itemCount = lineItems.sumOf { it.quantity }.coerceIn(1L, 10_000L)
            val subtotal = lineItems.sumOf { it.subtotal }.coerceIn(0L, 1_000_000_000L)
            val cleanDiscount = discountAmount.coerceIn(0L, subtotal)
            val afterDiscount = (subtotal - cleanDiscount).coerceAtLeast(0L)
            val cleanTax = taxAmount.coerceIn(0L, 1_000_000_000L)
            val totalAmount = (afterDiscount + cleanTax).coerceIn(0L, 1_000_000_000L)

            val isUnpaid = paymentMethod == PaymentMethod.UNPAID
            val paidAmount = when (paymentMethod) {
                PaymentMethod.CASH -> cashReceived.coerceAtLeast(totalAmount).coerceAtMost(1_000_000_000L)
                PaymentMethod.UNPAID -> 0L
                else -> totalAmount
            }
            val changeAmount = if (isUnpaid) 0L else (paidAmount - totalAmount).coerceIn(0L, 1_000_000_000L)
            val txStatus = if (isUnpaid) TransactionStatus.UNPAID.code else TransactionStatus.COMPLETED.code

            val cleanCustomer = customerName.trim().take(60)
            val cleanNote = note.trim().take(150)
            val cleanReceiptNumber = receiptNumber.trim().take(40).ifBlank { generateReceiptNumber() }

            val txDocRef = db.collection("users").document(uid)
                .collection("transactions").document()
            docPath = txDocRef.path

            val itemsPayload = lineItems.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "name" to item.name,
                    "unitPrice" to item.unitPrice,
                    "costPrice" to item.costPrice,
                    "quantity" to item.quantity,
                    "subtotal" to item.subtotal,
                )
            }

            val txPayload = mapOf(
                "userId" to uid,
                "receiptNumber" to cleanReceiptNumber,
                "customerName" to cleanCustomer,
                "saleMode" to saleMode.code,
                "items" to itemsPayload,
                "itemCount" to itemCount,
                "subtotal" to subtotal,
                "discountAmount" to cleanDiscount,
                "taxAmount" to cleanTax,
                "totalAmount" to totalAmount,
                "paymentMethod" to paymentMethod.code,
                "cashReceived" to paidAmount,
                "changeAmount" to changeAmount,
                "status" to txStatus,
                "note" to cleanNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            txDocRef.set(txPayload).await()

            Result.success(
                PosTransaction(
                    id = txDocRef.id,
                    userId = uid,
                    receiptNumber = cleanReceiptNumber,
                    customerName = cleanCustomer,
                    saleMode = saleMode.code,
                    items = lineItems,
                    itemCount = itemCount,
                    subtotal = subtotal,
                    discountAmount = cleanDiscount,
                    taxAmount = cleanTax,
                    totalAmount = totalAmount,
                    paymentMethod = paymentMethod.code,
                    cashReceived = paidAmount,
                    changeAmount = changeAmount,
                    status = txStatus,
                    note = cleanNote,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun settleUnpaidTransaction(
        userId: String,
        transactionId: String,
        totalAmount: Long,
        paymentMethod: PaymentMethod,
        cashReceived: Long,
    ): Result<Unit> {
        val docPath = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(transactionId.isNotBlank()) { "ID transaksi tidak valid." }
            require(paymentMethod != PaymentMethod.UNPAID) {
                "Pilih metode pembayaran lunas (Tunai, QRIS, atau Transfer)."
            }
            val paidAmount = if (paymentMethod == PaymentMethod.CASH) {
                cashReceived.coerceAtLeast(totalAmount)
            } else {
                totalAmount
            }
            val changeAmount = (paidAmount - totalAmount).coerceAtLeast(0L)

            db.collection("users").document(uid)
                .collection("transactions").document(transactionId)
                .update(
                    mapOf(
                        "status" to TransactionStatus.COMPLETED.code,
                        "paymentMethod" to paymentMethod.code,
                        "cashReceived" to paidAmount,
                        "changeAmount" to changeAmount,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun voidTransaction(userId: String, transactionId: String): Result<Unit> {
        val docPath = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(transactionId.isNotBlank()) { "ID transaksi tidak valid." }
            db.collection("users").document(uid)
                .collection("transactions").document(transactionId)
                .update(
                    mapOf(
                        "status" to TransactionStatus.VOID.code,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteTransaction(userId: String, transactionId: String): Result<Unit> {
        val docPath = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(transactionId.isNotBlank()) { "ID transaksi tidak valid." }
            db.collection("users").document(uid)
                .collection("transactions").document(transactionId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearTransactionHistory(userId: String): Result<Unit> {
        val colPath = "users/$userId/transactions"
        return try {
            val uid = requireAuthorizedUser(userId)
            val snap = db.collection("users").document(uid).collection("transactions").get().await()
            snap.documents.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    override fun observeExpenses(userId: String): Flow<List<Expense>> =
        db.collection("users")
            .document(userId)
            .collection("expenses")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Expense::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    override suspend fun saveExpense(userId: String, expense: Expense): Result<Unit> {
        val isCreate = expense.id.isBlank()
        val op = if (isCreate) OperationType.CREATE else OperationType.UPDATE
        var docPath = "users/$userId/expenses/${expense.id}"
        return try {
            val uid = requireAuthorizedUser(userId)
            val cleanTitle = expense.title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Judul pengeluaran wajib diisi." }
            require(expense.amount >= 1L) { "Nominal pengeluaran harus lebih dari Rp 0." }
            val cleanCategory = ExpenseCategory.fromCode(expense.category).code
            val cleanAmount = expense.amount.coerceIn(1L, 1_000_000_000L)
            val cleanNote = expense.note.trim().take(150)

            val colRef = db.collection("users").document(uid).collection("expenses")
            if (isCreate) {
                val docRef = colRef.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "category" to cleanCategory,
                    "amount" to cleanAmount,
                    "note" to cleanNote,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            } else {
                val docRef = colRef.document(expense.id)
                docPath = docRef.path
                val payload = mapOf(
                    "title" to cleanTitle,
                    "category" to cleanCategory,
                    "amount" to cleanAmount,
                    "note" to cleanNote,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(expenseId.isNotBlank()) { "ID pengeluaran tidak valid." }
            db.collection("users").document(uid)
                .collection("expenses").document(expenseId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearExpenses(userId: String): Result<Unit> {
        val colPath = "users/$userId/expenses"
        return try {
            val uid = requireAuthorizedUser(userId)
            val snap = db.collection("users").document(uid).collection("expenses").get().await()
            snap.documents.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    override suspend fun restoreBackup(
        userId: String,
        bundle: PosBackupBundle,
        mode: RestoreMode,
    ): Result<RestoreResult> {
        val rootPath = "users/$userId"
        return try {
            val uid = requireAuthorizedUser(userId)
            val userDoc = db.collection("users").document(uid)
            val storeRef = userDoc.collection("store").document("profile")
            val productsCol = userDoc.collection("products")
            val txCol = userDoc.collection("transactions")
            val expensesCol = userDoc.collection("expenses")

            val existingStoreSnap = storeRef.get().await()
            val existingProductsSnap = productsCol.get().await()
            val existingTxSnap = txCol.get().await()
            val existingExpensesSnap = expensesCol.get().await()

            val safeNowMillis = System.currentTimeMillis() - 15_000L
            fun safeTs(raw: Timestamp?, fallbackMillis: Long = safeNowMillis): Timestamp {
                val clamped = PosBackupCodec.clampMillisForCloud(raw?.toDate()?.time ?: fallbackMillis, safeNowMillis)
                return Timestamp(Date(clamped))
            }

            if (mode == RestoreMode.REPLACE) {
                val deleteRefs = existingProductsSnap.documents.map { it.reference } +
                    existingTxSnap.documents.map { it.reference } +
                    existingExpensesSnap.documents.map { it.reference }
                deleteRefs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { ref -> batch.delete(ref) }
                    batch.commit().await()
                }
            }

            val existingProductIds = if (mode == RestoreMode.REPLACE) {
                emptySet()
            } else {
                existingProductsSnap.documents.map { it.id }.toSet()
            }
            val existingTxStatusById = if (mode == RestoreMode.REPLACE) {
                emptyMap()
            } else {
                existingTxSnap.documents.associate { it.id to (it.getString("status") ?: "COMPLETED") }
            }
            val existingExpenseIds = if (mode == RestoreMode.REPLACE) {
                emptySet()
            } else {
                existingExpensesSnap.documents.map { it.id }.toSet()
            }

            // 1. Store Profile
            val cleanStoreName = bundle.storeProfile.storeName.trim().ifBlank { "Toko KasirKu" }.take(60)
            val cleanAddress = bundle.storeProfile.address.trim().take(150)
            val cleanPhone = bundle.storeProfile.phone.trim().take(30)
            val cleanFooter = bundle.storeProfile.receiptFooter.trim().take(120)
            val cleanTax = bundle.storeProfile.taxPercent.coerceIn(0.0, 30.0)
            if (!existingStoreSnap.exists()) {
                val ts = safeTs(null)
                storeRef.set(
                    mapOf(
                        "userId" to uid,
                        "storeName" to cleanStoreName,
                        "address" to cleanAddress,
                        "phone" to cleanPhone,
                        "receiptFooter" to cleanFooter,
                        "taxPercent" to cleanTax,
                        "createdAt" to ts,
                        "updatedAt" to ts,
                    )
                ).await()
            } else if (mode == RestoreMode.REPLACE) {
                storeRef.update(
                    mapOf(
                        "storeName" to cleanStoreName,
                        "address" to cleanAddress,
                        "phone" to cleanPhone,
                        "receiptFooter" to cleanFooter,
                        "taxPercent" to cleanTax,
                        "updatedAt" to safeTs(null),
                    )
                ).await()
            }

            val writeOps = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            val voidFollowUps = mutableListOf<Pair<DocumentReference, Timestamp>>()

            // 2. Products
            bundle.products.forEachIndexed { idx, p ->
                val cleanName = p.name.trim().take(80)
                if (cleanName.isEmpty()) return@forEachIndexed
                val docId = PosBackupCodec.normalizeDocumentId(p.id, "prd", idx)
                val docRef = productsCol.document(docId)
                val cleanCategory = p.category.trim().ifBlank { "Umum" }.take(40)
                val cleanUnit = p.unit.trim().ifBlank { "pcs" }.take(20)
                val cleanWholesaleUnit = p.wholesaleUnit.trim().take(20)
                val cleanSku = p.sku.trim().take(40)
                val cleanPrice = p.price.coerceIn(0L, 1_000_000_000L)
                val cleanCostPrice = p.costPrice.coerceIn(0L, 1_000_000_000L)
                val cleanWholesalePrice = p.wholesalePrice.coerceIn(0L, 1_000_000_000L)
                val cleanWholesaleMinQty = p.wholesaleMinQty.coerceIn(0L, 100_000L)
                val cleanStock = p.stock.coerceIn(0L, 1_000_000L)
                val createdTs = safeTs(p.createdAt)
                val updatedTs = safeTs(p.updatedAt, createdTs.toDate().time)
                val cleanVariantsPayload = sanitizeVariantsPayload(p.variants)

                if (docId in existingProductIds) {
                    val payload = mapOf(
                        "name" to cleanName,
                        "category" to cleanCategory,
                        "price" to cleanPrice,
                        "costPrice" to cleanCostPrice,
                        "wholesalePrice" to cleanWholesalePrice,
                        "wholesaleMinQty" to cleanWholesaleMinQty,
                        "wholesaleUnit" to cleanWholesaleUnit,
                        "stock" to cleanStock,
                        "trackStock" to p.trackStock,
                        "unit" to cleanUnit,
                        "sku" to cleanSku,
                        "variants" to cleanVariantsPayload,
                        "updatedAt" to updatedTs,
                    )
                    writeOps += { batch -> batch.update(docRef, payload) }
                } else {
                    val payload = mapOf(
                        "userId" to uid,
                        "name" to cleanName,
                        "category" to cleanCategory,
                        "price" to cleanPrice,
                        "costPrice" to cleanCostPrice,
                        "wholesalePrice" to cleanWholesalePrice,
                        "wholesaleMinQty" to cleanWholesaleMinQty,
                        "wholesaleUnit" to cleanWholesaleUnit,
                        "stock" to cleanStock,
                        "trackStock" to p.trackStock,
                        "unit" to cleanUnit,
                        "sku" to cleanSku,
                        "variants" to cleanVariantsPayload,
                        "createdAt" to createdTs,
                        "updatedAt" to updatedTs,
                    )
                    writeOps += { batch -> batch.set(docRef, payload) }
                }
            }

            // 3. Expenses
            var restoredExpensesCount = 0
            bundle.expenses.forEachIndexed { idx, exp ->
                val cleanTitle = exp.title.trim().take(80)
                if (cleanTitle.isEmpty()) return@forEachIndexed
                val cleanAmount = exp.amount.coerceIn(0L, 1_000_000_000L)
                if (cleanAmount < 1L) return@forEachIndexed
                restoredExpensesCount++

                val docId = PosBackupCodec.normalizeDocumentId(exp.id, "exp", idx)
                val docRef = expensesCol.document(docId)
                val cleanCategory = ExpenseCategory.fromCode(exp.category).code
                val cleanNote = exp.note.trim().take(150)
                val createdTs = safeTs(exp.createdAt)
                val updatedTs = safeTs(exp.updatedAt, createdTs.toDate().time)

                if (docId in existingExpenseIds) {
                    val payload = mapOf(
                        "title" to cleanTitle,
                        "category" to cleanCategory,
                        "amount" to cleanAmount,
                        "note" to cleanNote,
                        "updatedAt" to updatedTs,
                    )
                    writeOps += { batch -> batch.update(docRef, payload) }
                } else {
                    val payload = mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "category" to cleanCategory,
                        "amount" to cleanAmount,
                        "note" to cleanNote,
                        "createdAt" to createdTs,
                        "updatedAt" to updatedTs,
                    )
                    writeOps += { batch -> batch.set(docRef, payload) }
                }
            }

            // 4. Transactions (strictly adhering to firestore.rules create & status transition constraints)
            var restoredTxCount = 0
            bundle.transactions.forEachIndexed { idx, tx ->
                if (tx.items.isEmpty()) return@forEachIndexed
                restoredTxCount++

                val docId = PosBackupCodec.normalizeDocumentId(tx.id, "tx", idx)
                val docRef = txCol.document(docId)
                val targetStatus = TransactionStatus.fromCode(tx.status)
                val targetMethod = PaymentMethod.fromCode(tx.paymentMethod)
                val createdTs = safeTs(tx.createdAt)
                val updatedTs = safeTs(tx.updatedAt, createdTs.toDate().time)

                val existingStatus = existingTxStatusById[docId]
                if (existingStatus != null) {
                    if (existingStatus == "UNPAID" && targetStatus == TransactionStatus.COMPLETED) {
                        val paidMethod = if (targetMethod == PaymentMethod.UNPAID) {
                            PaymentMethod.CASH.code
                        } else {
                            targetMethod.code
                        }
                        val paidCash = tx.cashReceived.coerceIn(tx.totalAmount, 1_000_000_000L)
                        val paidChange = (paidCash - tx.totalAmount).coerceIn(0L, 1_000_000_000L)
                        writeOps += { batch ->
                            batch.update(
                                docRef,
                                mapOf(
                                    "status" to TransactionStatus.COMPLETED.code,
                                    "paymentMethod" to paidMethod,
                                    "cashReceived" to paidCash,
                                    "changeAmount" to paidChange,
                                    "updatedAt" to safeTs(null),
                                )
                            )
                        }
                    } else if (existingStatus != "VOID" && targetStatus == TransactionStatus.VOID) {
                        writeOps += { batch ->
                            batch.update(
                                docRef,
                                mapOf(
                                    "status" to TransactionStatus.VOID.code,
                                    "updatedAt" to safeTs(null),
                                )
                            )
                        }
                    }
                    return@forEachIndexed
                }

                val isVoid = targetStatus == TransactionStatus.VOID
                val initialStatus = if (targetStatus == TransactionStatus.UNPAID) {
                    TransactionStatus.UNPAID.code
                } else {
                    TransactionStatus.COMPLETED.code
                }
                val initialMethod = when {
                    initialStatus == TransactionStatus.UNPAID.code -> PaymentMethod.UNPAID.code
                    targetMethod == PaymentMethod.UNPAID -> PaymentMethod.CASH.code
                    else -> targetMethod.code
                }

                val itemsPayload = tx.items.take(100).map { item ->
                    val qty = item.quantity.coerceIn(1L, 10_000L)
                    val unitPrice = item.unitPrice.coerceIn(0L, 1_000_000_000L)
                    val lineSubtotal = item.subtotal.coerceIn(0L, 1_000_000_000L)
                    mapOf(
                        "productId" to item.productId.trim().ifBlank { "item" }.take(128),
                        "name" to item.name.trim().ifBlank { "Item" }.take(80),
                        "unitPrice" to unitPrice,
                        "costPrice" to item.costPrice.coerceIn(0L, 1_000_000_000L),
                        "quantity" to qty,
                        "subtotal" to lineSubtotal,
                        "discountAmount" to item.discountAmount.coerceIn(0L, lineSubtotal),
                    )
                }

                val txPayload = mapOf(
                    "userId" to uid,
                    "receiptNumber" to tx.receiptNumber.trim().take(40).ifBlank { generateReceiptNumber() },
                    "customerName" to tx.customerName.trim().take(60),
                    "saleMode" to SaleMode.fromCode(tx.saleMode).code,
                    "items" to itemsPayload,
                    "itemCount" to tx.itemCount.coerceIn(1L, 10_000L),
                    "subtotal" to tx.subtotal.coerceIn(0L, 1_000_000_000L),
                    "discountAmount" to tx.discountAmount.coerceIn(0L, 1_000_000_000L),
                    "taxAmount" to tx.taxAmount.coerceIn(0L, 1_000_000_000L),
                    "totalAmount" to tx.totalAmount.coerceIn(0L, 1_000_000_000L),
                    "paymentMethod" to initialMethod,
                    "cashReceived" to tx.cashReceived.coerceIn(0L, 1_000_000_000L),
                    "changeAmount" to tx.changeAmount.coerceIn(0L, 1_000_000_000L),
                    "status" to initialStatus,
                    "note" to tx.note.trim().take(150),
                    "createdAt" to createdTs,
                    "updatedAt" to updatedTs,
                )
                writeOps += { batch -> batch.set(docRef, txPayload) }
                if (isVoid) {
                    voidFollowUps += docRef to updatedTs
                }
            }

            writeOps.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op -> op(batch) }
                batch.commit().await()
            }

            voidFollowUps.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docRef, ts) ->
                    batch.update(
                        docRef,
                        mapOf(
                            "status" to TransactionStatus.VOID.code,
                            "updatedAt" to ts,
                        )
                    )
                }
                batch.commit().await()
            }

            Result.success(
                RestoreResult(
                    restoredProducts = bundle.products.count { it.name.trim().isNotEmpty() },
                    restoredTransactions = restoredTxCount,
                    restoredExpenses = restoredExpensesCount,
                    restoredCategoriesCount = bundle.categoryPresets.size,
                    mode = mode,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, rootPath)
            Result.failure(e)
        }
    }

    private fun sanitizeVariantsPayload(variants: List<ProductVariant>): List<Map<String, Any>> =
        variants.take(30).mapIndexedNotNull { idx, v ->
            val cleanVarName = v.name.trim().take(40)
            if (cleanVarName.isEmpty()) return@mapIndexedNotNull null
            val cleanId = v.id.trim().ifBlank { "var_${idx}_${java.util.UUID.randomUUID().toString().take(6)}" }.take(64)
            mapOf(
                "id" to cleanId,
                "name" to cleanVarName,
                "price" to v.price.coerceIn(0L, 1_000_000_000L),
                "costPrice" to v.costPrice.coerceIn(0L, 1_000_000_000L),
                "sku" to v.sku.trim().take(40),
            )
        }
}
