package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.Keep
import androidx.core.content.FileProvider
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
import com.google.firebase.Timestamp
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class RestoreMode(val label: String, val description: String) {
    MERGE(
        label = "Gabung Data",
        description = "Tambahkan data dari backup sambil mempertahankan data yang sudah ada."
    ),
    REPLACE(
        label = "Timpa Semua",
        description = "Hapus data saat ini dan ganti seluruhnya dengan isi file backup."
    ),
}

data class PosBackupBundle(
    val schemaVersion: Int = PosBackupCodec.CURRENT_SCHEMA_VERSION,
    val appName: String = PosBackupCodec.EXPECTED_APP_NAME,
    val exportedAtMillis: Long,
    val sourceMode: String,
    val storeProfile: StoreProfile,
    val categoryPresets: List<String>,
    val products: List<Product>,
    val transactions: List<PosTransaction>,
    val expenses: List<Expense>,
)

data class RestoreResult(
    val restoredProducts: Int,
    val restoredTransactions: Int,
    val restoredExpenses: Int,
    val restoredCategoriesCount: Int,
    val mode: RestoreMode,
)

data class LastBackupInfo(
    val timestampMillis: Long,
    val productCount: Int,
    val transactionCount: Int,
    val expenseCount: Int,
)

object BackupMetadataStore {
    private const val PREFS_NAME = "kasirku_backup_prefs"
    private const val KEY_LAST_BACKUP_AT = "last_backup_at"
    private const val KEY_LAST_PRODUCT_COUNT = "last_product_count"
    private const val KEY_LAST_TX_COUNT = "last_tx_count"
    private const val KEY_LAST_EXPENSE_COUNT = "last_expense_count"

    fun load(context: Context): LastBackupInfo? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ts = prefs.getLong(KEY_LAST_BACKUP_AT, 0L)
        if (ts <= 0L) return null
        return LastBackupInfo(
            timestampMillis = ts,
            productCount = prefs.getInt(KEY_LAST_PRODUCT_COUNT, 0),
            transactionCount = prefs.getInt(KEY_LAST_TX_COUNT, 0),
            expenseCount = prefs.getInt(KEY_LAST_EXPENSE_COUNT, 0),
        )
    }

    fun recordBackup(context: Context, bundle: PosBackupBundle): LastBackupInfo {
        val info = LastBackupInfo(
            timestampMillis = bundle.exportedAtMillis,
            productCount = bundle.products.size,
            transactionCount = bundle.transactions.size,
            expenseCount = bundle.expenses.size,
        )
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_BACKUP_AT, info.timestampMillis)
            .putInt(KEY_LAST_PRODUCT_COUNT, info.productCount)
            .putInt(KEY_LAST_TX_COUNT, info.transactionCount)
            .putInt(KEY_LAST_EXPENSE_COUNT, info.expenseCount)
            .apply()
        return info
    }
}

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupPayloadDto(
    val schemaVersion: Int? = null,
    val appName: String? = null,
    val exportedAtMillis: Long? = null,
    val sourceMode: String? = null,
    val storeProfile: BackupStoreDto? = null,
    val categoryPresets: List<String>? = null,
    val products: List<BackupProductDto>? = null,
    val transactions: List<BackupTransactionDto>? = null,
    val expenses: List<BackupExpenseDto>? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupStoreDto(
    val storeName: String? = null,
    val address: String? = null,
    val phone: String? = null,
    val receiptFooter: String? = null,
    val taxPercent: Double? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupProductVariantDto(
    val id: String? = null,
    val name: String? = null,
    val price: Long? = null,
    val costPrice: Long? = null,
    val sku: String? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupProductDto(
    val id: String? = null,
    val name: String? = null,
    val category: String? = null,
    val price: Long? = null,
    val costPrice: Long? = null,
    val wholesalePrice: Long? = null,
    val wholesaleMinQty: Long? = null,
    val wholesaleUnit: String? = null,
    val stock: Long? = null,
    val trackStock: Boolean? = null,
    val unit: String? = null,
    val sku: String? = null,
    val variants: List<BackupProductVariantDto>? = null,
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupTransactionItemDto(
    val productId: String? = null,
    val name: String? = null,
    val unitPrice: Long? = null,
    val quantity: Long? = null,
    val subtotal: Long? = null,
    val discountAmount: Long? = null,
    val costPrice: Long? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupTransactionDto(
    val id: String? = null,
    val receiptNumber: String? = null,
    val customerName: String? = null,
    val saleMode: String? = null,
    val itemCount: Long? = null,
    val subtotal: Long? = null,
    val discountAmount: Long? = null,
    val taxAmount: Long? = null,
    val totalAmount: Long? = null,
    val paymentMethod: String? = null,
    val cashReceived: Long? = null,
    val changeAmount: Long? = null,
    val status: String? = null,
    val note: String? = null,
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null,
    val items: List<BackupTransactionItemDto>? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class BackupExpenseDto(
    val id: String? = null,
    val title: String? = null,
    val category: String? = null,
    val amount: Long? = null,
    val note: String? = null,
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null,
)

object PosBackupCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    const val EXPECTED_APP_NAME = "KasirKu"
    private const val MAX_ITEM_COUNT = 100
    private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val fileNameDateFormat = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)

    private val moshi: Moshi = Moshi.Builder().build()

    private val payloadAdapter = moshi.adapter(BackupPayloadDto::class.java).indent("  ")

    fun defaultBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val stamp = fileNameDateFormat.format(Date(nowMillis))
        return "kasirku_backup_$stamp.json"
    }

    fun normalizeDocumentId(rawId: String, prefix: String, index: Int): String {
        val trimmed = rawId.trim()
        if (VALID_ID_REGEX.matches(trimmed)) {
            return trimmed
        }
        val cleanPrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "doc" }
        val suffix = UUID.randomUUID().toString().replace("-", "").take(10)
        return "${cleanPrefix}_${index}_$suffix".take(128)
    }

    fun clampMillisForCloud(rawMillis: Long?, safeNowMillis: Long): Long {
        val minMillis = 946_684_800_000L // 2000-01-01
        val candidate = rawMillis ?: safeNowMillis
        return candidate.coerceIn(minMillis, safeNowMillis.coerceAtLeast(minMillis))
    }

    fun encodeToJson(bundle: PosBackupBundle): String {
        val dto = BackupPayloadDto(
            schemaVersion = bundle.schemaVersion,
            appName = bundle.appName,
            exportedAtMillis = bundle.exportedAtMillis,
            sourceMode = bundle.sourceMode,
            storeProfile = BackupStoreDto(
                storeName = bundle.storeProfile.storeName,
                address = bundle.storeProfile.address,
                phone = bundle.storeProfile.phone,
                receiptFooter = bundle.storeProfile.receiptFooter,
                taxPercent = bundle.storeProfile.taxPercent,
            ),
            categoryPresets = CategoryPresetStore.sanitize(bundle.categoryPresets),
            products = bundle.products.map { p ->
                BackupProductDto(
                    id = p.id,
                    name = p.name,
                    category = p.category,
                    price = p.price,
                    costPrice = p.costPrice,
                    wholesalePrice = p.wholesalePrice,
                    wholesaleMinQty = p.wholesaleMinQty,
                    wholesaleUnit = p.wholesaleUnit,
                    stock = p.stock,
                    trackStock = p.trackStock,
                    unit = p.unit,
                    sku = p.sku,
                    variants = p.variants.take(30).map { v ->
                        BackupProductVariantDto(
                            id = v.id,
                            name = v.name,
                            price = v.price,
                            costPrice = v.costPrice,
                            sku = v.sku,
                        )
                    }.takeIf { it.isNotEmpty() },
                    createdAtMillis = p.createdAt?.toDate()?.time ?: bundle.exportedAtMillis,
                    updatedAtMillis = p.updatedAt?.toDate()?.time ?: bundle.exportedAtMillis,
                )
            },
            transactions = bundle.transactions.map { tx ->
                BackupTransactionDto(
                    id = tx.id,
                    receiptNumber = tx.receiptNumber,
                    customerName = tx.customerName,
                    saleMode = tx.saleMode,
                    itemCount = tx.itemCount,
                    subtotal = tx.subtotal,
                    discountAmount = tx.discountAmount,
                    taxAmount = tx.taxAmount,
                    totalAmount = tx.totalAmount,
                    paymentMethod = tx.paymentMethod,
                    cashReceived = tx.cashReceived,
                    changeAmount = tx.changeAmount,
                    status = tx.status,
                    note = tx.note,
                    createdAtMillis = tx.createdAt?.toDate()?.time ?: bundle.exportedAtMillis,
                    updatedAtMillis = tx.updatedAt?.toDate()?.time ?: bundle.exportedAtMillis,
                    items = tx.items.map { item ->
                        BackupTransactionItemDto(
                            productId = item.productId,
                            name = item.name,
                            unitPrice = item.unitPrice,
                            quantity = item.quantity,
                            subtotal = item.subtotal,
                            discountAmount = item.discountAmount,
                            costPrice = item.costPrice,
                        )
                    },
                )
            },
            expenses = bundle.expenses.map { exp ->
                BackupExpenseDto(
                    id = exp.id,
                    title = exp.title,
                    category = exp.category,
                    amount = exp.amount,
                    note = exp.note,
                    createdAtMillis = exp.createdAt?.toDate()?.time ?: bundle.exportedAtMillis,
                    updatedAtMillis = exp.updatedAt?.toDate()?.time ?: bundle.exportedAtMillis,
                )
            },
        )
        return payloadAdapter.toJson(dto)
    }

    fun decodeFromJson(rawJson: String): Result<PosBackupBundle> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "File backup kosong." }

        val dto = try {
            payloadAdapter.fromJson(trimmed)
        } catch (_: Exception) {
            throw IllegalArgumentException("Format file bukan JSON backup KasirKu yang valid.")
        } ?: throw IllegalArgumentException("Format file bukan JSON backup KasirKu yang valid.")

        val appName = dto.appName.orEmpty().trim()
        if (appName.isNotEmpty() && !appName.equals(EXPECTED_APP_NAME, ignoreCase = true)) {
            throw IllegalArgumentException("File backup ini berasal dari aplikasi \"$appName\", bukan KasirKu.")
        }

        val version = dto.schemaVersion ?: -1
        require(version in 1..CURRENT_SCHEMA_VERSION) {
            if (version > CURRENT_SCHEMA_VERSION) {
                "Versi backup ($version) lebih baru dari versi aplikasi ini. Perbarui aplikasi terlebih dahulu."
            } else {
                "Struktur file backup tidak dikenali (schemaVersion tidak valid)."
            }
        }

        val hasKnownSection = dto.storeProfile != null ||
            dto.products != null ||
            dto.transactions != null ||
            dto.expenses != null
        require(hasKnownSection) {
            "File backup tidak memuat data toko, produk, transaksi, atau pengeluaran."
        }

        val now = System.currentTimeMillis()
        val exportedAtMillis = (dto.exportedAtMillis ?: now).coerceAtLeast(1L)
        val sourceMode = dto.sourceMode?.trim()?.ifBlank { "LOCAL" } ?: "LOCAL"

        val storeDto = dto.storeProfile
        val storeProfile = if (storeDto != null) {
            StoreProfile(
                storeName = storeDto.storeName.orEmpty()
                    .trim()
                    .ifBlank { "Toko KasirKu" }
                    .take(60),
                address = storeDto.address.orEmpty().trim().take(150),
                phone = storeDto.phone.orEmpty().trim().take(30),
                receiptFooter = storeDto.receiptFooter
                    .orEmpty()
                    .trim()
                    .ifBlank { "Terima kasih telah berbelanja!" }
                    .take(120),
                taxPercent = (storeDto.taxPercent ?: 0.0)
                    .let { if (it.isNaN() || it.isInfinite()) 0.0 else it.coerceIn(0.0, 30.0) },
            )
        } else {
            StoreProfile()
        }

        val cleanPresets = CategoryPresetStore.sanitize(
            dto.categoryPresets.orEmpty().filter { it.isNotBlank() }
        )

        val products = dto.products.orEmpty().mapIndexedNotNull { i, p ->
            val cleanName = p.name.orEmpty().trim().take(80)
            if (cleanName.isEmpty()) return@mapIndexedNotNull null
            val createdAt = p.createdAtMillis ?: exportedAtMillis
            val updatedAt = p.updatedAtMillis ?: createdAt
            Product(
                id = normalizeDocumentId(p.id.orEmpty(), "prd", i),
                name = cleanName,
                category = p.category.orEmpty().trim().ifBlank { "Umum" }.take(40),
                price = (p.price ?: 0L).coerceIn(0L, 1_000_000_000L),
                costPrice = (p.costPrice ?: 0L).coerceIn(0L, 1_000_000_000L),
                wholesalePrice = (p.wholesalePrice ?: 0L).coerceIn(0L, 1_000_000_000L),
                wholesaleMinQty = (p.wholesaleMinQty ?: 0L).coerceIn(0L, 100_000L),
                wholesaleUnit = p.wholesaleUnit.orEmpty().trim().take(20),
                stock = (p.stock ?: 0L).coerceIn(0L, 1_000_000L),
                trackStock = p.trackStock ?: true,
                unit = p.unit.orEmpty().trim().ifBlank { "pcs" }.take(20),
                sku = p.sku.orEmpty().trim().take(40),
                variants = p.variants.orEmpty().take(30).mapIndexedNotNull { vIdx, v ->
                    val vName = v.name.orEmpty().trim().take(40)
                    if (vName.isEmpty()) return@mapIndexedNotNull null
                    ProductVariant(
                        id = v.id.orEmpty().trim().ifBlank { "var_${i}_$vIdx" }.take(64),
                        name = vName,
                        price = (v.price ?: 0L).coerceIn(0L, 1_000_000_000L),
                        costPrice = (v.costPrice ?: 0L).coerceIn(0L, 1_000_000_000L),
                        sku = v.sku.orEmpty().trim().take(40),
                    )
                },
                createdAt = Timestamp(Date(createdAt)),
                updatedAt = Timestamp(Date(updatedAt)),
            )
        }

        val transactions = dto.transactions.orEmpty().mapIndexedNotNull { i, tx ->
            val rawItems = tx.items.orEmpty().take(MAX_ITEM_COUNT)
            if (rawItems.isEmpty()) return@mapIndexedNotNull null
            val parsedItems = rawItems.mapIndexed { j, item ->
                val itemName = item.name.orEmpty().trim().ifBlank { "Item" }.take(80)
                val qty = (item.quantity ?: 1L).coerceIn(1L, 10_000L)
                val unitPrice = (item.unitPrice ?: 0L).coerceIn(0L, 1_000_000_000L)
                val rawSubtotal = (item.subtotal ?: (unitPrice * qty)).coerceIn(0L, 1_000_000_000L)
                val rawDisc = (item.discountAmount ?: 0L).coerceIn(0L, rawSubtotal)
                val costPrice = (item.costPrice ?: 0L).coerceIn(0L, 1_000_000_000L)
                TransactionItem(
                    productId = item.productId.orEmpty().trim().ifBlank { "item_$j" }.take(128),
                    name = itemName,
                    unitPrice = unitPrice,
                    quantity = qty,
                    subtotal = rawSubtotal,
                    discountAmount = rawDisc,
                    costPrice = costPrice,
                )
            }

            val receiptNumber = tx.receiptNumber.orEmpty()
                .trim()
                .take(40)
                .ifBlank { "INV-BAK-${i + 1}" }
            val rawStatus = TransactionStatus.fromCode(tx.status.orEmpty().ifBlank { TransactionStatus.COMPLETED.code })
            val rawMethod = PaymentMethod.fromCode(tx.paymentMethod.orEmpty().ifBlank { PaymentMethod.CASH.code })
            val resolvedStatus = when {
                rawStatus == TransactionStatus.VOID -> TransactionStatus.VOID
                rawStatus == TransactionStatus.UNPAID || rawMethod == PaymentMethod.UNPAID -> TransactionStatus.UNPAID
                else -> TransactionStatus.COMPLETED
            }
            val resolvedMethod = when (resolvedStatus) {
                TransactionStatus.UNPAID -> PaymentMethod.UNPAID
                TransactionStatus.COMPLETED -> if (rawMethod == PaymentMethod.UNPAID) PaymentMethod.CASH else rawMethod
                TransactionStatus.VOID -> rawMethod
            }

            val computedSubtotal = parsedItems.sumOf { it.subtotal }.coerceIn(0L, 1_000_000_000L)
            val subtotal = (tx.subtotal ?: computedSubtotal).coerceIn(0L, 1_000_000_000L)
            val discountAmount = (tx.discountAmount ?: 0L).coerceIn(0L, 1_000_000_000L)
            val taxAmount = (tx.taxAmount ?: 0L).coerceIn(0L, 1_000_000_000L)
            val totalAmount = (tx.totalAmount ?: (subtotal - discountAmount + taxAmount).coerceAtLeast(0L))
                .coerceIn(0L, 1_000_000_000L)
            val itemCount = (tx.itemCount ?: parsedItems.sumOf { it.quantity })
                .coerceIn(1L, 10_000L)
            val cashReceived = (tx.cashReceived ?: if (resolvedStatus == TransactionStatus.UNPAID) 0L else totalAmount)
                .coerceIn(0L, 1_000_000_000L)
            val changeAmount = (tx.changeAmount ?: (cashReceived - totalAmount).coerceAtLeast(0L))
                .coerceIn(0L, 1_000_000_000L)

            val createdAt = tx.createdAtMillis ?: exportedAtMillis
            val updatedAt = tx.updatedAtMillis ?: createdAt

            PosTransaction(
                id = normalizeDocumentId(tx.id.orEmpty(), "tx", i),
                receiptNumber = receiptNumber,
                customerName = tx.customerName.orEmpty().trim().take(60),
                saleMode = SaleMode.fromCode(tx.saleMode.orEmpty().ifBlank { SaleMode.RETAIL.code }).code,
                items = parsedItems,
                itemCount = itemCount,
                subtotal = subtotal,
                discountAmount = discountAmount,
                taxAmount = taxAmount,
                totalAmount = totalAmount,
                paymentMethod = resolvedMethod.code,
                cashReceived = cashReceived,
                changeAmount = changeAmount,
                status = resolvedStatus.code,
                note = tx.note.orEmpty().trim().take(150),
                createdAt = Timestamp(Date(createdAt)),
                updatedAt = Timestamp(Date(updatedAt)),
            )
        }

        val expenses = dto.expenses.orEmpty().mapIndexedNotNull { i, exp ->
            val cleanTitle = exp.title.orEmpty().trim().take(80)
            if (cleanTitle.isEmpty()) return@mapIndexedNotNull null
            val amount = (exp.amount ?: 0L).coerceIn(0L, 1_000_000_000L)
            if (amount < 1L) return@mapIndexedNotNull null
            val createdAt = exp.createdAtMillis ?: exportedAtMillis
            val updatedAt = exp.updatedAtMillis ?: createdAt
            Expense(
                id = normalizeDocumentId(exp.id.orEmpty(), "exp", i),
                title = cleanTitle,
                category = ExpenseCategory.fromCode(
                    exp.category.orEmpty().ifBlank { ExpenseCategory.OPERATIONAL.code }
                ).code,
                amount = amount,
                note = exp.note.orEmpty().trim().take(150),
                createdAt = Timestamp(Date(createdAt)),
                updatedAt = Timestamp(Date(updatedAt)),
            )
        }

        PosBackupBundle(
            schemaVersion = version,
            appName = EXPECTED_APP_NAME,
            exportedAtMillis = exportedAtMillis,
            sourceMode = sourceMode,
            storeProfile = storeProfile,
            categoryPresets = cleanPresets,
            products = products,
            transactions = transactions,
            expenses = expenses,
        )
    }
}

object BackupFileHelper {
    private const val CACHE_SUBDIR = "backups"
    private const val MAX_IMPORT_BYTES = 20L * 1024L * 1024L

    suspend fun writeBackupToUri(
        context: Context,
        uri: Uri,
        jsonContent: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Tidak dapat membuka file tujuan untuk menyimpan backup.")
            stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(jsonContent)
                writer.flush()
            }
        }
    }

    suspend fun readBackupFromUri(
        context: Context,
        uri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val afdSize = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            if (afdSize > MAX_IMPORT_BYTES) {
                throw IllegalArgumentException("Ukuran file backup terlalu besar (maksimal 20 MB).")
            }
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Tidak dapat membaca file backup yang dipilih.")
            input.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = reader.readText()
                if (text.length > MAX_IMPORT_BYTES) {
                    throw IllegalArgumentException("Ukuran file backup melebihi batas 20 MB.")
                }
                text
            }
        }
    }

    suspend fun createShareableBackupUri(
        context: Context,
        fileName: String,
        jsonContent: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 30 * 60 * 1000L) {
                    old.delete()
                }
            }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank {
                PosBackupCodec.defaultBackupFileName()
            }
            val outFile = File(dir, safeName)
            outFile.writeText(jsonContent, Charsets.UTF_8)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
        }
    }

    fun launchBackupShareChooser(
        context: Context,
        fileUri: Uri,
        fileName: String,
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, "Backup Data KasirKu ($fileName)")
            clipData = ClipData.newUri(context.contentResolver, fileName, fileUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Bagikan File Backup KasirKu")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
