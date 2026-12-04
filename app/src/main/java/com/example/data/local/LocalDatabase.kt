package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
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
import com.example.data.repository.PosDataSource
import com.example.util.PosBackupBundle
import com.example.util.PosBackupCodec
import com.example.util.RestoreMode
import com.example.util.RestoreResult
import com.example.util.generateReceiptNumber
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.UUID

@Entity(tableName = "local_store_profile")
data class LocalStoreEntity(
    @PrimaryKey val userId: String,
    val storeName: String,
    val address: String,
    val phone: String,
    val receiptFooter: String,
    val taxPercent: Double,
    val updatedAtMillis: Long,
)

@Entity(tableName = "local_products")
data class LocalProductEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val category: String,
    val price: Long,
    val costPrice: Long = 0L,
    val wholesalePrice: Long,
    val wholesaleMinQty: Long,
    val wholesaleUnit: String,
    val stock: Long,
    val trackStock: Boolean,
    val unit: String,
    val sku: String,
    val variantsJson: String = "[]",
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(tableName = "local_transactions")
data class LocalTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val receiptNumber: String,
    val customerName: String,
    val saleMode: String,
    val itemsJson: String,
    val itemCount: Long,
    val subtotal: Long,
    val discountAmount: Long,
    val taxAmount: Long,
    val totalAmount: Long,
    val paymentMethod: String,
    val cashReceived: Long,
    val changeAmount: Long,
    val status: String,
    val note: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(tableName = "local_expenses")
data class LocalExpenseEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val category: String,
    val amount: Long,
    val note: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Dao
interface LocalStoreDao {
    @Query("SELECT * FROM local_store_profile WHERE userId = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<LocalStoreEntity?>

    @Query("SELECT * FROM local_store_profile WHERE userId = :userId LIMIT 1")
    suspend fun getProfileOnce(userId: String): LocalStoreEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(entity: LocalStoreEntity)
}

@Dao
interface LocalProductDao {
    @Query("SELECT * FROM local_products WHERE userId = :userId ORDER BY LOWER(name) ASC")
    fun observeProducts(userId: String): Flow<List<LocalProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(entity: LocalProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<LocalProductEntity>)

    @Query("DELETE FROM local_products WHERE id = :id AND userId = :userId")
    suspend fun deleteProduct(id: String, userId: String)

    @Query("DELETE FROM local_products WHERE userId = :userId")
    suspend fun clearProducts(userId: String)

    @Query("UPDATE local_products SET stock = :newStock, updatedAtMillis = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun updateStock(id: String, userId: String, newStock: Long, updatedAt: Long)
}

@Dao
interface LocalTransactionDao {
    @Query("SELECT * FROM local_transactions WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeTransactions(userId: String): Flow<List<LocalTransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(entity: LocalTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<LocalTransactionEntity>)

    @Query("UPDATE local_transactions SET status = :status, updatedAtMillis = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun updateStatus(id: String, userId: String, status: String, updatedAt: Long)

    @Query(
        "UPDATE local_transactions SET status = :status, paymentMethod = :paymentMethod, " +
            "cashReceived = :cashReceived, changeAmount = :changeAmount, updatedAtMillis = :updatedAt " +
            "WHERE id = :id AND userId = :userId"
    )
    suspend fun settleTransaction(
        id: String,
        userId: String,
        status: String,
        paymentMethod: String,
        cashReceived: Long,
        changeAmount: Long,
        updatedAt: Long,
    )

    @Query("DELETE FROM local_transactions WHERE id = :id AND userId = :userId")
    suspend fun deleteTransaction(id: String, userId: String)

    @Query("DELETE FROM local_transactions WHERE userId = :userId")
    suspend fun clearTransactions(userId: String)
}

@Dao
interface LocalExpenseDao {
    @Query("SELECT * FROM local_expenses WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeExpenses(userId: String): Flow<List<LocalExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(entity: LocalExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<LocalExpenseEntity>)

    @Query("DELETE FROM local_expenses WHERE id = :id AND userId = :userId")
    suspend fun deleteExpense(id: String, userId: String)

    @Query("DELETE FROM local_expenses WHERE userId = :userId")
    suspend fun clearExpenses(userId: String)
}

@Database(
    entities = [
        LocalStoreEntity::class,
        LocalProductEntity::class,
        LocalTransactionEntity::class,
        LocalExpenseEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class KasirLocalDatabase : RoomDatabase() {
    abstract fun storeDao(): LocalStoreDao
    abstract fun productDao(): LocalProductDao
    abstract fun transactionDao(): LocalTransactionDao
    abstract fun expenseDao(): LocalExpenseDao

    companion object {
        @Volatile
        private var instance: KasirLocalDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_products ADD COLUMN costPrice INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_expenses (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "userId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "category TEXT NOT NULL, " +
                        "amount INTEGER NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        "createdAtMillis INTEGER NOT NULL, " +
                        "updatedAtMillis INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_products ADD COLUMN variantsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): KasirLocalDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KasirLocalDatabase::class.java,
                    "kasirku_local.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}

class LocalPosRepository(
    private val db: KasirLocalDatabase,
) : PosDataSource {

    constructor(context: Context) : this(KasirLocalDatabase.getInstance(context))

    override fun observeStoreProfile(userId: String): Flow<StoreProfile?> =
        db.storeDao().observeProfile(userId).map { entity ->
            entity?.let {
                StoreProfile(
                    userId = it.userId,
                    storeName = it.storeName,
                    address = it.address,
                    phone = it.phone,
                    receiptFooter = it.receiptFooter,
                    taxPercent = it.taxPercent,
                    updatedAt = Timestamp(Date(it.updatedAtMillis)),
                )
            }
        }

    override suspend fun saveStoreProfile(userId: String, profile: StoreProfile): Result<Unit> =
        try {
            val cleanName = profile.storeName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Nama toko wajib diisi." }
            db.storeDao().upsertProfile(
                LocalStoreEntity(
                    userId = userId,
                    storeName = cleanName,
                    address = profile.address.trim().take(150),
                    phone = profile.phone.trim().take(30),
                    receiptFooter = profile.receiptFooter.trim().take(120),
                    taxPercent = profile.taxPercent.coerceIn(0.0, 30.0),
                    updatedAtMillis = System.currentTimeMillis(),
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override fun observeProducts(userId: String): Flow<List<Product>> =
        db.productDao().observeProducts(userId).map { list ->
            list.map { e ->
                Product(
                    id = e.id,
                    userId = e.userId,
                    name = e.name,
                    category = e.category,
                    price = e.price,
                    costPrice = e.costPrice,
                    wholesalePrice = e.wholesalePrice,
                    wholesaleMinQty = e.wholesaleMinQty,
                    wholesaleUnit = e.wholesaleUnit,
                    stock = e.stock,
                    trackStock = e.trackStock,
                    unit = e.unit,
                    sku = e.sku,
                    variants = decodeVariantsJson(e.variantsJson),
                    createdAt = Timestamp(Date(e.createdAtMillis)),
                    updatedAt = Timestamp(Date(e.updatedAtMillis)),
                )
            }
        }

    override suspend fun saveProduct(userId: String, product: Product): Result<Unit> =
        try {
            val cleanName = product.name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Nama produk wajib diisi." }
            val now = System.currentTimeMillis()
            val id = product.id.ifBlank { UUID.randomUUID().toString() }
            val cleanVariants = sanitizeVariants(product.variants)
            db.productDao().upsertProduct(
                LocalProductEntity(
                    id = id,
                    userId = userId,
                    name = cleanName,
                    category = product.category.trim().ifBlank { "Umum" }.take(40),
                    price = product.price.coerceIn(0L, 1_000_000_000L),
                    costPrice = product.costPrice.coerceIn(0L, 1_000_000_000L),
                    wholesalePrice = product.wholesalePrice.coerceIn(0L, 1_000_000_000L),
                    wholesaleMinQty = product.wholesaleMinQty.coerceIn(0L, 100_000L),
                    wholesaleUnit = product.wholesaleUnit.trim().take(20),
                    stock = product.stock.coerceIn(0L, 1_000_000L),
                    trackStock = product.trackStock,
                    unit = product.unit.trim().ifBlank { "pcs" }.take(20),
                    sku = product.sku.trim().take(40),
                    variantsJson = encodeVariantsJson(cleanVariants),
                    createdAtMillis = product.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = now,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun deleteProduct(userId: String, productId: String): Result<Unit> =
        try {
            require(productId.isNotBlank()) { "ID produk tidak valid." }
            db.productDao().deleteProduct(productId, userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun seedStarterProducts(userId: String): Result<Unit> =
        try {
            val now = System.currentTimeMillis()
            val starter = listOf(
                Triple("Es Kopi Susu Aren", "Minuman", 18000L) to listOf(15000L, 10L, "cup", 40L, "pack", 10000L),
                Triple("Americano Dingin", "Minuman", 15000L) to listOf(12500L, 10L, "cup", 35L, "pack", 8000L),
                Triple("Matcha Latte", "Minuman", 22000L) to listOf(18500L, 6L, "cup", 25L, "pack", 13000L),
                Triple("Teh Tarik Klasik", "Minuman", 12000L) to listOf(9500L, 12L, "cup", 50L, "lusin", 6500L),
                Triple("Nasi Goreng Spesial", "Makanan", 28000L) to listOf(24000L, 5L, "porsi", 20L, "paket", 17000L),
                Triple("Mie Goreng Jawa", "Makanan", 24000L) to listOf(20500L, 5L, "porsi", 20L, "paket", 14500L),
                Triple("Roti Bakar Coklat Keju", "Snack", 16000L) to listOf(13500L, 5L, "porsi", 30L, "box", 9500L),
                Triple("Air Mineral 600ml", "Minuman", 4000L) to listOf(2800L, 24L, "botol", 120L, "dus", 2200L),
            ).mapIndexed { index, (meta, extra) ->
                LocalProductEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    name = meta.first,
                    category = meta.second,
                    price = meta.third,
                    costPrice = extra[5] as Long,
                    wholesalePrice = extra[0] as Long,
                    wholesaleMinQty = extra[1] as Long,
                    wholesaleUnit = extra[4] as String,
                    stock = extra[3] as Long,
                    trackStock = true,
                    unit = extra[2] as String,
                    sku = "PRD-00${index + 1}",
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            }
            db.productDao().upsertAll(starter)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override fun observeTransactions(userId: String): Flow<List<PosTransaction>> =
        db.transactionDao().observeTransactions(userId).map { list ->
            list.map { e ->
                PosTransaction(
                    id = e.id,
                    userId = e.userId,
                    receiptNumber = e.receiptNumber,
                    customerName = e.customerName,
                    saleMode = e.saleMode,
                    items = decodeItemsJson(e.itemsJson),
                    itemCount = e.itemCount,
                    subtotal = e.subtotal,
                    discountAmount = e.discountAmount,
                    taxAmount = e.taxAmount,
                    totalAmount = e.totalAmount,
                    paymentMethod = e.paymentMethod,
                    cashReceived = e.cashReceived,
                    changeAmount = e.changeAmount,
                    status = e.status,
                    note = e.note,
                    createdAt = Timestamp(Date(e.createdAtMillis)),
                    updatedAt = Timestamp(Date(e.updatedAtMillis)),
                )
            }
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
    ): Result<PosTransaction> =
        try {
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
            val now = System.currentTimeMillis()
            val txId = UUID.randomUUID().toString()
            val receiptNumber = generateReceiptNumber()
            val cleanCustomer = customerName.trim().take(60)
            val cleanNote = note.trim().take(150)

            val entity = LocalTransactionEntity(
                id = txId,
                userId = userId,
                receiptNumber = receiptNumber,
                customerName = cleanCustomer,
                saleMode = saleMode.code,
                itemsJson = encodeItemsJson(lineItems),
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
                createdAtMillis = now,
                updatedAtMillis = now,
            )

            val qtyByProductId = cartItems.groupBy { it.productId }
                .mapValues { (_, list) -> list.sumOf { it.quantity } }

            db.withTransaction {
                db.transactionDao().insertTransaction(entity)
                qtyByProductId.forEach { (productId, totalSoldQty) ->
                    val product = productsById[productId]
                    if (product != null && product.trackStock && product.id.isNotBlank()) {
                        val newStock = (product.stock - totalSoldQty).coerceIn(0L, 1_000_000L)
                        db.productDao().updateStock(product.id, userId, newStock, now)
                    }
                }
            }

            Result.success(
                PosTransaction(
                    id = txId,
                    userId = userId,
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
                    createdAt = Timestamp(Date(now)),
                    updatedAt = Timestamp(Date(now)),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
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
    ): Result<PosTransaction> =
        try {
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
            val now = System.currentTimeMillis()
            val txId = UUID.randomUUID().toString()
            val cleanReceiptNumber = receiptNumber.trim().take(40).ifBlank { generateReceiptNumber() }
            val cleanCustomer = customerName.trim().take(60)
            val cleanNote = note.trim().take(150)

            val entity = LocalTransactionEntity(
                id = txId,
                userId = userId,
                receiptNumber = cleanReceiptNumber,
                customerName = cleanCustomer,
                saleMode = saleMode.code,
                itemsJson = encodeItemsJson(lineItems),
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
                createdAtMillis = now,
                updatedAtMillis = now,
            )

            db.transactionDao().insertTransaction(entity)

            Result.success(
                PosTransaction(
                    id = txId,
                    userId = userId,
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
                    createdAt = Timestamp(Date(now)),
                    updatedAt = Timestamp(Date(now)),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun settleUnpaidTransaction(
        userId: String,
        transactionId: String,
        totalAmount: Long,
        paymentMethod: PaymentMethod,
        cashReceived: Long,
    ): Result<Unit> =
        try {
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
            db.transactionDao().settleTransaction(
                id = transactionId,
                userId = userId,
                status = TransactionStatus.COMPLETED.code,
                paymentMethod = paymentMethod.code,
                cashReceived = paidAmount,
                changeAmount = changeAmount,
                updatedAt = System.currentTimeMillis(),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun voidTransaction(userId: String, transactionId: String): Result<Unit> =
        try {
            require(transactionId.isNotBlank()) { "ID transaksi tidak valid." }
            db.transactionDao().updateStatus(
                id = transactionId,
                userId = userId,
                status = TransactionStatus.VOID.code,
                updatedAt = System.currentTimeMillis(),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun deleteTransaction(userId: String, transactionId: String): Result<Unit> =
        try {
            require(transactionId.isNotBlank()) { "ID transaksi tidak valid." }
            db.transactionDao().deleteTransaction(transactionId, userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun clearTransactionHistory(userId: String): Result<Unit> =
        try {
            db.transactionDao().clearTransactions(userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override fun observeExpenses(userId: String): Flow<List<Expense>> =
        db.expenseDao().observeExpenses(userId).map { list ->
            list.map { e ->
                Expense(
                    id = e.id,
                    userId = e.userId,
                    title = e.title,
                    category = e.category,
                    amount = e.amount,
                    note = e.note,
                    createdAt = Timestamp(Date(e.createdAtMillis)),
                    updatedAt = Timestamp(Date(e.updatedAtMillis)),
                )
            }
        }

    override suspend fun saveExpense(userId: String, expense: Expense): Result<Unit> =
        try {
            val cleanTitle = expense.title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Judul pengeluaran wajib diisi." }
            require(expense.amount >= 1L) { "Nominal pengeluaran harus lebih dari Rp 0." }
            val now = System.currentTimeMillis()
            val id = expense.id.ifBlank { UUID.randomUUID().toString() }
            val cleanCategory = ExpenseCategory.fromCode(expense.category).code
            db.expenseDao().upsertExpense(
                LocalExpenseEntity(
                    id = id,
                    userId = userId,
                    title = cleanTitle,
                    category = cleanCategory,
                    amount = expense.amount.coerceIn(1L, 1_000_000_000L),
                    note = expense.note.trim().take(150),
                    createdAtMillis = expense.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = now,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> =
        try {
            require(expenseId.isNotBlank()) { "ID pengeluaran tidak valid." }
            db.expenseDao().deleteExpense(expenseId, userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun clearExpenses(userId: String): Result<Unit> =
        try {
            db.expenseDao().clearExpenses(userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    override suspend fun restoreBackup(
        userId: String,
        bundle: PosBackupBundle,
        mode: RestoreMode,
    ): Result<RestoreResult> =
        try {
            val now = System.currentTimeMillis()
            val productEntities = bundle.products.mapIndexed { idx, p ->
                val created = p.createdAt?.toDate()?.time ?: now
                val updated = p.updatedAt?.toDate()?.time ?: created
                LocalProductEntity(
                    id = PosBackupCodec.normalizeDocumentId(p.id, "prd", idx),
                    userId = userId,
                    name = p.name.trim().take(80),
                    category = p.category.trim().ifBlank { "Umum" }.take(40),
                    price = p.price.coerceIn(0L, 1_000_000_000L),
                    costPrice = p.costPrice.coerceIn(0L, 1_000_000_000L),
                    wholesalePrice = p.wholesalePrice.coerceIn(0L, 1_000_000_000L),
                    wholesaleMinQty = p.wholesaleMinQty.coerceIn(0L, 100_000L),
                    wholesaleUnit = p.wholesaleUnit.trim().take(20),
                    stock = p.stock.coerceIn(0L, 1_000_000L),
                    trackStock = p.trackStock,
                    unit = p.unit.trim().ifBlank { "pcs" }.take(20),
                    sku = p.sku.trim().take(40),
                    variantsJson = encodeVariantsJson(sanitizeVariants(p.variants)),
                    createdAtMillis = created,
                    updatedAtMillis = updated,
                )
            }
            val txEntities = bundle.transactions.mapIndexed { idx, tx ->
                val created = tx.createdAt?.toDate()?.time ?: now
                val updated = tx.updatedAt?.toDate()?.time ?: created
                LocalTransactionEntity(
                    id = PosBackupCodec.normalizeDocumentId(tx.id, "tx", idx),
                    userId = userId,
                    receiptNumber = tx.receiptNumber.trim().take(40).ifBlank { generateReceiptNumber() },
                    customerName = tx.customerName.trim().take(60),
                    saleMode = SaleMode.fromCode(tx.saleMode).code,
                    itemsJson = encodeItemsJson(tx.items),
                    itemCount = tx.itemCount.coerceIn(1L, 10_000L),
                    subtotal = tx.subtotal.coerceIn(0L, 1_000_000_000L),
                    discountAmount = tx.discountAmount.coerceIn(0L, 1_000_000_000L),
                    taxAmount = tx.taxAmount.coerceIn(0L, 1_000_000_000L),
                    totalAmount = tx.totalAmount.coerceIn(0L, 1_000_000_000L),
                    paymentMethod = PaymentMethod.fromCode(tx.paymentMethod).code,
                    cashReceived = tx.cashReceived.coerceIn(0L, 1_000_000_000L),
                    changeAmount = tx.changeAmount.coerceIn(0L, 1_000_000_000L),
                    status = TransactionStatus.fromCode(tx.status).code,
                    note = tx.note.trim().take(150),
                    createdAtMillis = created,
                    updatedAtMillis = updated,
                )
            }
            val expenseEntities = bundle.expenses.mapIndexed { idx, exp ->
                val created = exp.createdAt?.toDate()?.time ?: now
                val updated = exp.updatedAt?.toDate()?.time ?: created
                LocalExpenseEntity(
                    id = PosBackupCodec.normalizeDocumentId(exp.id, "exp", idx),
                    userId = userId,
                    title = exp.title.trim().take(80),
                    category = ExpenseCategory.fromCode(exp.category).code,
                    amount = exp.amount.coerceIn(1L, 1_000_000_000L),
                    note = exp.note.trim().take(150),
                    createdAtMillis = created,
                    updatedAtMillis = updated,
                )
            }

            db.withTransaction {
                if (mode == RestoreMode.REPLACE) {
                    db.productDao().clearProducts(userId)
                    db.transactionDao().clearTransactions(userId)
                    db.expenseDao().clearExpenses(userId)
                }

                val existingProfile = db.storeDao().getProfileOnce(userId)
                if (mode == RestoreMode.REPLACE || existingProfile == null) {
                    db.storeDao().upsertProfile(
                        LocalStoreEntity(
                            userId = userId,
                            storeName = bundle.storeProfile.storeName.trim().ifBlank { "Toko KasirKu" }.take(60),
                            address = bundle.storeProfile.address.trim().take(150),
                            phone = bundle.storeProfile.phone.trim().take(30),
                            receiptFooter = bundle.storeProfile.receiptFooter.trim().take(120),
                            taxPercent = bundle.storeProfile.taxPercent.coerceIn(0.0, 30.0),
                            updatedAtMillis = now,
                        )
                    )
                }

                if (productEntities.isNotEmpty()) {
                    db.productDao().upsertAll(productEntities)
                }
                if (txEntities.isNotEmpty()) {
                    db.transactionDao().insertAll(txEntities)
                }
                if (expenseEntities.isNotEmpty()) {
                    db.expenseDao().upsertAll(expenseEntities)
                }
            }

            Result.success(
                RestoreResult(
                    restoredProducts = productEntities.size,
                    restoredTransactions = txEntities.size,
                    restoredExpenses = expenseEntities.size,
                    restoredCategoriesCount = bundle.categoryPresets.size,
                    mode = mode,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private fun encodeItemsJson(items: List<TransactionItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("productId", item.productId)
                    put("name", item.name)
                    put("unitPrice", item.unitPrice)
                    put("costPrice", item.costPrice)
                    put("quantity", item.quantity)
                    put("subtotal", item.subtotal)
                    put("discountAmount", item.discountAmount)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeItemsJson(json: String): List<TransactionItem> {
        val arr = JSONArray(json)
        return List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            TransactionItem(
                productId = obj.optString("productId", ""),
                name = obj.optString("name", ""),
                unitPrice = obj.optLong("unitPrice", 0L),
                costPrice = obj.optLong("costPrice", 0L),
                quantity = obj.optLong("quantity", 1L),
                subtotal = obj.optLong("subtotal", 0L),
                discountAmount = obj.optLong("discountAmount", 0L),
            )
        }
    }

    private fun sanitizeVariants(variants: List<ProductVariant>): List<ProductVariant> =
        variants.take(30).mapIndexedNotNull { idx, v ->
            val cleanName = v.name.trim().take(40)
            if (cleanName.isEmpty()) return@mapIndexedNotNull null
            ProductVariant(
                id = v.id.trim().ifBlank { "var_${idx}_${UUID.randomUUID().toString().take(6)}" }.take(64),
                name = cleanName,
                price = v.price.coerceIn(0L, 1_000_000_000L),
                costPrice = v.costPrice.coerceIn(0L, 1_000_000_000L),
                sku = v.sku.trim().take(40),
            )
        }

    private fun encodeVariantsJson(variants: List<ProductVariant>): String {
        val arr = JSONArray()
        variants.forEach { v ->
            arr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("name", v.name)
                    put("price", v.price)
                    put("costPrice", v.costPrice)
                    put("sku", v.sku)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeVariantsJson(json: String): List<ProductVariant> = runCatching {
        if (json.isBlank() || json == "[]") return emptyList()
        val arr = JSONArray(json)
        List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            ProductVariant(
                id = obj.optString("id", "var_$i"),
                name = obj.optString("name", ""),
                price = obj.optLong("price", 0L).coerceIn(0L, 1_000_000_000L),
                costPrice = obj.optLong("costPrice", 0L).coerceIn(0L, 1_000_000_000L),
                sku = obj.optString("sku", ""),
            )
        }.filter { it.name.isNotBlank() }
    }.getOrDefault(emptyList())
}
