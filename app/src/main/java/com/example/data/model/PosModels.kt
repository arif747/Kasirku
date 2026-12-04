package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class StoreProfile(
    val userId: String = "",
    val storeName: String = "Toko KasirKu",
    val address: String = "",
    val phone: String = "",
    val receiptFooter: String = "Terima kasih telah berbelanja!",
    val taxPercent: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProductVariant(
    val id: String = "",
    val name: String = "",
    val price: Long = 0L,
    val costPrice: Long = 0L,
    val sku: String = "",
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "Umum",
    val price: Long = 0L,
    val costPrice: Long = 0L,
    val wholesalePrice: Long = 0L,
    val wholesaleMinQty: Long = 0L,
    val wholesaleUnit: String = "",
    val stock: Long = 0L,
    val trackStock: Boolean = true,
    val unit: String = "pcs",
    val sku: String = "",
    val variants: List<ProductVariant> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val hasWholesalePricing: Boolean
        get() = wholesalePrice > 0L && wholesalePrice < price

    val hasVariants: Boolean
        get() = variants.isNotEmpty()

    fun effectivePriceFor(variant: ProductVariant?): Long =
        if (variant != null && variant.price > 0L) variant.price else price

    fun effectiveCostPriceFor(variant: ProductVariant?): Long =
        if (variant != null && variant.costPrice > 0L) variant.costPrice else costPrice

    fun priceRange(): Pair<Long, Long> {
        if (variants.isEmpty()) return price to price
        val prices = variants.map { effectivePriceFor(it) }
        return (prices.minOrNull() ?: price) to (prices.maxOrNull() ?: price)
    }
}

@Keep
@IgnoreExtraProperties
data class TransactionItem(
    val productId: String = "",
    val name: String = "",
    val unitPrice: Long = 0L,
    val quantity: Long = 1L,
    val subtotal: Long = 0L,
    val discountAmount: Long = 0L,
    val costPrice: Long = 0L,
)

enum class ExpenseCategory(val code: String, val label: String) {
    STOCK("STOCK", "Belanja Stok"),
    UTILITY("UTILITY", "Listrik & Air"),
    SALARY("SALARY", "Gaji Karyawan"),
    RENT("RENT", "Sewa Tempat"),
    OPERATIONAL("OPERATIONAL", "Operasional & Packing"),
    OTHER("OTHER", "Lainnya");

    companion object {
        fun fromCode(raw: String): ExpenseCategory =
            entries.firstOrNull { it.code == raw } ?: OPERATIONAL
    }
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = ExpenseCategory.OPERATIONAL.code,
    val amount: Long = 0L,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class PaymentMethod(val code: String, val label: String) {
    CASH("CASH", "Tunai"),
    QRIS("QRIS", "QRIS"),
    TRANSFER("TRANSFER", "Transfer"),
    UNPAID("UNPAID", "Belum Bayar");

    companion object {
        fun fromCode(raw: String): PaymentMethod =
            entries.firstOrNull { it.code == raw } ?: CASH
    }
}

enum class SaleMode(val code: String, val label: String) {
    RETAIL("RETAIL", "Eceran"),
    WHOLESALE("WHOLESALE", "Grosir");

    companion object {
        fun fromCode(raw: String): SaleMode =
            entries.firstOrNull { it.code == raw } ?: RETAIL
    }
}

enum class TransactionStatus(val code: String, val label: String) {
    COMPLETED("COMPLETED", "Selesai"),
    UNPAID("UNPAID", "Belum Dibayar"),
    VOID("VOID", "Dibatalkan");

    companion object {
        fun fromCode(raw: String): TransactionStatus =
            entries.firstOrNull { it.code == raw } ?: COMPLETED
    }
}

@Keep
@IgnoreExtraProperties
data class PosTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val receiptNumber: String = "",
    val customerName: String = "",
    val saleMode: String = SaleMode.RETAIL.code,
    val items: List<TransactionItem> = emptyList(),
    val itemCount: Long = 0L,
    val subtotal: Long = 0L,
    val discountAmount: Long = 0L,
    val taxAmount: Long = 0L,
    val totalAmount: Long = 0L,
    val paymentMethod: String = PaymentMethod.CASH.code,
    val cashReceived: Long = 0L,
    val changeAmount: Long = 0L,
    val status: String = TransactionStatus.COMPLETED.code,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

fun PosTransaction.resolvePerItemDiscounts(): List<Long> {
    if (items.isEmpty()) return emptyList()
    val explicit = items.map { item ->
        item.discountAmount.coerceIn(0L, item.subtotal.coerceAtLeast(0L))
    }
    val explicitSum = explicit.sum()
    val effectiveTotalDiscount = discountAmount.coerceAtLeast(explicitSum)
    val remaining = (effectiveTotalDiscount - explicitSum).coerceAtLeast(0L)
    if (remaining == 0L) return explicit

    val capacities = items.mapIndexed { idx, item ->
        (item.subtotal - explicit[idx]).coerceAtLeast(0L)
    }
    val totalCapacity = capacities.sum()
    if (totalCapacity <= 0L) return explicit

    val result = explicit.toMutableList()
    var distributed = 0L
    for (i in result.indices) {
        val share = ((remaining * capacities[i]) / totalCapacity).coerceAtMost(capacities[i])
        result[i] += share
        distributed += share
    }
    var leftover = remaining - distributed
    if (leftover > 0L) {
        val order = result.indices.sortedByDescending { (items[it].subtotal - result[it]).coerceAtLeast(0L) }
        for (i in order) {
            if (leftover <= 0L) break
            val room = (items[i].subtotal - result[i]).coerceAtLeast(0L)
            if (room > 0L) {
                val add = minOf(leftover, room)
                result[i] += add
                leftover -= add
            }
        }
    }
    return result
}

data class CartItem(
    val productId: String,
    val name: String,
    val retailPrice: Long,
    val wholesalePrice: Long = 0L,
    val wholesaleMinQty: Long = 0L,
    val wholesaleUnit: String = "",
    val forceWholesale: Boolean = false,
    val quantity: Long,
    val unit: String,
    val trackStock: Boolean,
    val availableStock: Long,
    val unitDiscountAmount: Long = 0L,
    val costPrice: Long = 0L,
    val variantId: String = "",
    val variantName: String = "",
) {
    val cartKey: String
        get() = if (variantId.isNotBlank()) "${productId}__${variantId}" else productId

    val displayName: String
        get() = if (variantName.isNotBlank()) "$name ($variantName)" else name

    val wholesaleActive: Boolean
        get() = wholesalePrice > 0L && (forceWholesale || (wholesaleMinQty > 0L && quantity >= wholesaleMinQty))

    val unitPrice: Long
        get() = if (wholesaleActive) wholesalePrice else retailPrice

    val subtotal: Long
        get() = unitPrice * quantity

    val effectiveUnitDiscount: Long
        get() = unitDiscountAmount.coerceIn(0L, unitPrice.coerceAtLeast(0L))

    val effectiveDiscount: Long
        get() = (effectiveUnitDiscount * quantity.coerceAtLeast(0L)).coerceIn(0L, subtotal.coerceAtLeast(0L))

    val netSubtotal: Long
        get() = (subtotal - effectiveDiscount).coerceAtLeast(0L)

    val savingsAmount: Long
        get() = if (wholesaleActive && retailPrice > wholesalePrice) {
            (retailPrice - wholesalePrice) * quantity
        } else {
            0L
        }
}
