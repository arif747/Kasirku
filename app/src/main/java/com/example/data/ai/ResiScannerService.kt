package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import com.example.data.model.PaymentMethod
import com.example.data.model.SaleMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.util.UUID

data class ScannedResiItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val unitPrice: Long,
    val quantity: Long,
) {
    val subtotal: Long
        get() = (unitPrice.coerceAtLeast(0L) * quantity.coerceAtLeast(1L)).coerceAtLeast(0L)
}

data class ScannedResiResult(
    val receiptNumber: String = "",
    val customerName: String = "",
    val saleMode: SaleMode = SaleMode.RETAIL,
    val items: List<ScannedResiItem> = emptyList(),
    val discountAmount: Long = 0L,
    val taxAmount: Long = 0L,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val cashReceived: Long = 0L,
    val note: String = "",
) {
    val subtotal: Long
        get() = items.sumOf { it.subtotal }.coerceAtLeast(0L)

    val totalAmount: Long
        get() {
            val cleanDiscount = discountAmount.coerceIn(0L, subtotal)
            return (subtotal - cleanDiscount + taxAmount.coerceAtLeast(0L)).coerceAtLeast(0L)
        }
}

sealed interface ResiScanUiState {
    data object Idle : ResiScanUiState
    data object Scanning : ResiScanUiState
    data class Success(val result: ScannedResiResult) : ResiScanUiState
    data class Error(val message: String) : ResiScanUiState
}

interface ResiScanner {
    suspend fun scanResiBitmap(bitmap: Bitmap): ScannedResiResult
}

class FirebaseResiScannerService : ResiScanner {

    private val resiSchema = Schema.obj(
        properties = mapOf(
            "receiptNumber" to Schema.string(
                description = "Nomor resi pengiriman / AWB / tracking number (contoh Shopee: SPXID..., ID..., JP..., JNAP..., SOC..., CM..., TKP..., kode di dekat tulisan 'No. Resi' atau di bawah barcode utama) atau nomor struk/invoice. Prioritaskan No. Resi dibanding No. Pesanan. Isi string kosong jika benar-benar tidak ada."
            ),
            "customerName" to Schema.string(
                description = "Nama pelanggan, pembeli, atau penerima paket jika tertera."
            ),
            "saleMode" to Schema.enumeration(
                values = listOf("RETAIL", "WHOLESALE"),
                description = "RETAIL untuk eceran atau WHOLESALE jika transaksi grosir/partai besar."
            ),
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Nama barang, produk, atau layanan pengiriman."),
                        "unitPrice" to Schema.integer(description = "Harga satuan dalam Rupiah (bilangan bulat, tanpa titik/Rp)."),
                        "quantity" to Schema.integer(description = "Jumlah unit barang (minimal 1)."),
                    )
                ),
                description = "Daftar barang/jasa yang tercatat di resi atau struk."
            ),
            "discountAmount" to Schema.integer(description = "Total potongan/diskon dalam Rupiah (0 jika tidak ada)."),
            "taxAmount" to Schema.integer(description = "Pajak/PPN/biaya layanan/ongkir tambahan dalam Rupiah (0 jika tidak ada)."),
            "totalAmount" to Schema.integer(description = "Total nominal akhir (atau nilai COD) yang tertera di resi/struk dalam Rupiah."),
            "paymentMethod" to Schema.enumeration(
                values = listOf("CASH", "QRIS", "TRANSFER", "UNPAID"),
                description = "CASH jika tunai/Non-COD lunas, QRIS, TRANSFER, atau UNPAID jika COD / belum dibayar / kasbon."
            ),
            "cashReceived" to Schema.integer(description = "Nominal uang dibayar jika tertulis di struk (0 jika tidak tertera)."),
            "note" to Schema.string(description = "Catatan singkat seperti nama ekspedisi (Shopee Express/SPX, J&T, JNE), No. Pesanan, tujuan, atau keterangan penting."),
        ),
        optionalProperties = listOf(
            "customerName",
            "discountAmount",
            "taxAmount",
            "cashReceived",
            "note",
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = resiSchema
            }
        )
    }

    override suspend fun scanResiBitmap(bitmap: Bitmap): ScannedResiResult {
        val promptText = """
            Anda adalah asisten OCR dan pencatatan kasir Indonesia (KasirKu).
            Baca gambar resi pengiriman marketplace (terutama Shopee / SPX Express, Tokopedia, Lazada, TikTok Shop), resi ekspedisi (J&T, JNE, SiCepat, Anteraja, ID Express), nota, atau struk belanja ini dengan sangat teliti, bahkan jika foto miring atau terpotong sebagian.
            Ekstrak detail transaksi dalam Rupiah (bilangan bulat tanpa simbol Rp atau titik pemisah ribuan).

            Aturan WAJIB untuk No. Resi:
            1. Cari dan baca `receiptNumber` dengan cermat: pada label resi Shopee atau ekspedisi, cari teks di sebelah "No. Resi", "Resi", "AWB", "Tracking", atau kode alfanumerik tepat di bawah/atas barcode utama (misal format `SPXID0...`, `ID...`, `JP...`, `JNAP...`, `SOC...`, `TKP...`, `CM...`, `88...`, `00...`).
            2. HANYA masukkan kode resi saja ke `receiptNumber` (tanpa kata "No. Resi:" di depannya). Jangan tertukar dengan "No. Pesanan" — jika ada No. Pesanan, tulis di `note`.
            3. Perhatikan setiap karakter pada kode resi agar akurat (bedakan `0` vs `O`, `1` vs `I`, `5` vs `S`, `8` vs `B`).

            Aturan Item & Pembayaran:
            4. Jika gambar adalah resi pengiriman yang mencantumkan daftar produk (misal pada label Shopee) atau hanya mencantumkan ongkir/nilai COD, ekstrak ke array `items`. Jika resi Non-COD/Cashless tidak mencantumkan harga produk, isi `unitPrice` = 0 atau nilai COD/ongkir jika ada.
            5. Jika nota memiliki daftar barang dengan subtotal per baris, hitung `unitPrice = totalBaris / quantity`.
            6. Jika tertulis COD (dengan nominal bayar di tempat) / Belum Lunas / Tempo / Piutang, pilih `paymentMethod` = "UNPAID". Jika Non-COD / Cashless / Tunai pilih "CASH", QRIS pilih "QRIS", Transfer/VA/Debit pilih "TRANSFER".
        """.trimIndent()

        val response = withTimeout(60_000L) {
            model.generateContent(
                content {
                    image(bitmap)
                    text(promptText)
                }
            )
        }

        val rawJson = response.text
        if (rawJson.isNullOrBlank()) {
            throw IllegalStateException("AI tidak mengembalikan hasil pembacaan resi.")
        }
        return parseScannedResiJson(rawJson)
    }

    companion object {
        private const val TAG = "ResiScanner"
        private const val MAX_IMAGE_DIM = 2048
        private const val MAX_JPEG_BYTES = 3 * 1024 * 1024 // < 3MB, well below 20MB inline limit

        private val moshi by lazy { Moshi.Builder().build() }
        private val mapAdapter by lazy {
            val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
            moshi.adapter<Map<String, Any?>>(type)
        }

        private val receiptLabelPrefixRegex = Regex(
            pattern = "^(?:no\\.?\\s*resi|resi|awb|no\\.?\\s*awb|tracking(?:\\s*no\\.?)?|no\\.?\\s*struk|invoice)\\s*[:\\-#]?\\s*",
            options = setOf(RegexOption.IGNORE_CASE),
        )
        private val explicitResiLabelRegex = Regex(
            pattern = "(?:no\\.?\\s*resi|resi|awb|tracking)\\s*[:\\-#]?\\s*([A-Z0-9\\-]{6,35})",
            options = setOf(RegexOption.IGNORE_CASE),
        )
        private val knownCourierCodeRegex = Regex(
            pattern = "\\b(SPXID[A-Z0-9]{6,25}|SPX[A-Z0-9]{8,25}|SOC[A-Z0-9]{6,22}|TKP[A-Z0-9]{6,22}|JNAP[0-9A-Z]{6,20}|JP[0-9]{8,18}|JX[0-9]{8,18}|ID[0-9]{8,18}[A-Z0-9]*|CM[0-9]{8,18}|TG[A-Z0-9]{8,20})\\b",
            options = setOf(RegexOption.IGNORE_CASE),
        )

        private fun Any?.asCleanString(maxLen: Int): String =
            (this as? String)?.trim()?.take(maxLen).orEmpty()

        private fun Any?.asLongOr(defaultVal: Long): Long = when (this) {
            is Number -> this.toLong()
            is String -> this.trim().toLongOrNull() ?: defaultVal
            else -> defaultVal
        }

        internal fun normalizeReceiptNumber(raw: String): String {
            val stripped = raw.trim().replace(receiptLabelPrefixRegex, "").trim()
            return stripped.take(40)
        }

        internal fun extractFallbackReceiptNumber(vararg sources: String): String {
            for (src in sources) {
                if (src.isBlank()) continue
                explicitResiLabelRegex.find(src)?.groupValues?.getOrNull(1)?.let { match ->
                    return match.trim().take(40)
                }
                knownCourierCodeRegex.find(src)?.groupValues?.getOrNull(1)?.let { match ->
                    return match.trim().uppercase().take(40)
                }
            }
            return ""
        }

        fun parseScannedResiJson(jsonString: String): ScannedResiResult {
            val root = mapAdapter.fromJson(jsonString)
                ?: throw IllegalStateException("Format JSON hasil scan resi tidak valid.")

            val rawReceipt = root["receiptNumber"].asCleanString(60)
            val customerName = root["customerName"].asCleanString(60)
            val saleMode = SaleMode.fromCode(root["saleMode"].asCleanString(20).ifBlank { "RETAIL" })
            val discountAmount = root["discountAmount"].asLongOr(0L).coerceIn(0L, 1_000_000_000L)
            val taxAmount = root["taxAmount"].asLongOr(0L).coerceIn(0L, 1_000_000_000L)
            val reportedTotal = root["totalAmount"].asLongOr(0L).coerceIn(0L, 1_000_000_000L)
            val paymentMethod = PaymentMethod.fromCode(root["paymentMethod"].asCleanString(20).ifBlank { "CASH" })
            val cashReceived = root["cashReceived"].asLongOr(0L).coerceIn(0L, 1_000_000_000L)
            val note = root["note"].asCleanString(150)

            val rawItems = (root["items"] as? List<*>).orEmpty()
            val parsedItems = mutableListOf<ScannedResiItem>()
            for (entry in rawItems.take(100)) {
                val obj = entry as? Map<*, *> ?: continue
                val name = obj["name"].asCleanString(80)
                val qty = obj["quantity"].asLongOr(1L).coerceIn(1L, 10_000L)
                val unitPrice = obj["unitPrice"].asLongOr(0L).coerceIn(0L, 1_000_000_000L)
                if (name.isNotEmpty()) {
                    parsedItems.add(
                        ScannedResiItem(
                            name = name,
                            unitPrice = unitPrice,
                            quantity = qty,
                        )
                    )
                }
            }

            var receiptNumber = normalizeReceiptNumber(rawReceipt)
            if (receiptNumber.isBlank()) {
                val combinedItemNames = parsedItems.joinToString(" ") { it.name }
                receiptNumber = extractFallbackReceiptNumber(note, combinedItemNames)
            }

            if (parsedItems.isEmpty() && (reportedTotal > 0L || receiptNumber.isNotBlank() || customerName.isNotBlank() || note.isNotBlank())) {
                val fallbackName = when {
                    note.isNotBlank() -> note.take(60)
                    receiptNumber.isNotBlank() -> "Paket Resi $receiptNumber".take(60)
                    customerName.isNotBlank() -> "Pesanan $customerName".take(60)
                    else -> "Item Hasil Scan Resi"
                }
                parsedItems.add(
                    ScannedResiItem(
                        name = fallbackName,
                        unitPrice = reportedTotal,
                        quantity = 1L,
                    )
                )
            } else if (parsedItems.isNotEmpty() && parsedItems.sumOf { it.subtotal } == 0L && reportedTotal > 0L) {
                val first = parsedItems.first()
                parsedItems[0] = first.copy(unitPrice = (reportedTotal / first.quantity.coerceAtLeast(1L)).coerceAtLeast(0L))
            }

            return ScannedResiResult(
                receiptNumber = receiptNumber,
                customerName = customerName,
                saleMode = saleMode,
                items = parsedItems,
                discountAmount = discountAmount,
                taxAmount = taxAmount,
                paymentMethod = paymentMethod,
                cashReceived = cashReceived,
                note = note,
            )
        }

        suspend fun decodePreviewBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
            runCatching {
                decodeBitmapAtMaxDim(context, uri, maxDim = 960)
            }.getOrNull()
        }

        suspend fun decodeAndPrepareBitmap(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
            val scaled = decodeBitmapAtMaxDim(context, uri, maxDim = MAX_IMAGE_DIM)

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
            val bytes = out.toByteArray()
            if (bytes.size > MAX_JPEG_BYTES) {
                val smaller = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                    inSampleSize = 2
                })
                if (smaller != null) {
                    scaled.recycle()
                    return@withContext smaller
                }
            }
            scaled
        }

        private fun decodeBitmapAtMaxDim(context: Context, uri: Uri, maxDim: Int): Bitmap {
            val resolver = context.contentResolver

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: throw IllegalStateException("Gagal membuka gambar resi yang dipilih.")

            // Only double inSampleSize while the next step STILL stays >= maxDim so high-res camera
            // thermal-label photos retain crisp barcode & No. Resi text before smooth scaling.
            var sampleSize = 1
            if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                while ((boundsOpts.outWidth / (sampleSize * 2)) >= maxDim &&
                    (boundsOpts.outHeight / (sampleSize * 2)) >= maxDim
                ) {
                    sampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Format gambar tidak dapat dibaca.")

            val rotated = try {
                val orientation = resolver.openInputStream(uri)?.use { stream ->
                    android.media.ExifInterface(stream).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: android.media.ExifInterface.ORIENTATION_NORMAL
                val angle = when (orientation) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (angle != 0f) {
                    val matrix = Matrix().apply { postRotate(angle) }
                    val r = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                    if (r != rawBitmap) rawBitmap.recycle()
                    r
                } else {
                    rawBitmap
                }
            } catch (e: Exception) {
                Log.w(TAG, "EXIF orientation check skipped", e)
                rawBitmap
            }

            val maxSide = maxOf(rotated.width, rotated.height)
            return if (maxSide > maxDim) {
                val ratio = maxDim.toFloat() / maxSide.toFloat()
                val w = (rotated.width * ratio).toInt().coerceAtLeast(1)
                val h = (rotated.height * ratio).toInt().coerceAtLeast(1)
                val s = Bitmap.createScaledBitmap(rotated, w, h, true)
                if (s != rotated) rotated.recycle()
                s
            } else {
                rotated
            }
        }
    }
}
