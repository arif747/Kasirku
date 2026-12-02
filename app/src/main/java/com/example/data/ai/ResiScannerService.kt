package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.model.PaymentMethod
import com.example.data.model.SaleMode
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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

private data class OnDeviceVisionHints(
    val barcodes: List<String> = emptyList(),
    val ocrText: String = "",
)

class FirebaseResiScannerService : ResiScanner {

    private val barcodeScanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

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
        // 1. Run fast on-device ML Kit Barcode + Text OCR first (works 100% offline as well).
        val hints = extractOnDeviceHints(bitmap)
        val localParsed = ShopeeResiParser.parse(
            barcodes = hints.barcodes,
            ocrText = hints.ocrText,
        )

        val hintsSection = buildString {
            if (hints.barcodes.isNotEmpty()) {
                append("\nBarcode terdeteksi di gambar: ")
                append(hints.barcodes.joinToString(", "))
            }
            if (hints.ocrText.isNotBlank()) {
                append("\nTeks OCR terdeteksi:\n")
                append(hints.ocrText.take(2500))
            }
        }

        val promptText = """
            Anda adalah asisten OCR dan pencatatan kasir Indonesia (KasirKu).
            Baca gambar resi pengiriman marketplace (terutama Shopee / SPX Express, Tokopedia, Lazada, TikTok Shop), resi ekspedisi (J&T, JNE, SiCepat, Anteraja, ID Express), nota, atau struk belanja ini dengan sangat teliti, bahkan jika foto miring atau terpotong sebagian.
            Ekstrak detail transaksi dalam Rupiah (bilangan bulat tanpa simbol Rp atau titik pemisah ribuan).

            Aturan WAJIB untuk No. Resi:
            1. Cari dan baca `receiptNumber` dengan cermat: pada label resi Shopee atau ekspedisi, cari teks di sebelah "No. Resi", "Resi", "AWB", "Tracking", atau kode alfanumerik tepat di bawah/atas barcode utama (misal format `SPXID0...`, `ID...`, `JP...`, `JNAP...`, `SOC...`, `CM...`, `TKP...`, `88...`, `00...`).
            2. HANYA masukkan kode resi saja ke `receiptNumber` (tanpa kata "No. Resi:" di depannya). Jangan tertukar dengan "No. Pesanan" — jika ada No. Pesanan, tulis di `note`.
            3. Jika barcode di gambar sudah terdeteksi di bawah, gunakan nilai barcode tersebut sebagai referensi utama untuk `receiptNumber`.

            Aturan Item & Pembayaran:
            4. Jika gambar adalah resi pengiriman yang mencantumkan daftar produk (misal pada label Shopee) atau hanya mencantumkan ongkir/nilai COD, ekstrak ke array `items`. Jika resi Non-COD/Cashless tidak mencantumkan harga produk, isi `unitPrice` = 0 atau nilai COD/ongkir jika ada.
            5. Jika nota memiliki daftar barang dengan subtotal per baris, hitung `unitPrice = totalBaris / quantity`.
            6. Jika tertulis COD (dengan nominal bayar di tempat) / Belum Lunas / Tempo / Piutang, pilih `paymentMethod` = "UNPAID". Jika Non-COD / Cashless / Tunai pilih "CASH", QRIS pilih "QRIS", Transfer/VA/Debit pilih "TRANSFER".
            $hintsSection
        """.trimIndent()

        // 2. Try Firebase AI Logic cloud extraction; if it fails (App Check 403 / offline / timeout),
        // fall back seamlessly to the on-device Shopee & expedition Barcode+OCR parser whenever usable.
        return try {
            val response = withTimeout(35_000L) {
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
            val cloudParsed = parseScannedResiJson(rawJson)
            ShopeeResiParser.mergeCloudAndLocal(
                cloud = cloudParsed,
                local = localParsed,
                barcodes = hints.barcodes,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (cloudError: Exception) {
            Log.w(TAG, "Cloud AI scan failed, attempting on-device Shopee/OCR fallback", cloudError)
            if (hasUsableResiData(localParsed)) {
                localParsed
            } else {
                val reason = cloudError.localizedMessage?.take(120).orEmpty()
                throw IllegalStateException(
                    if (reason.isNotBlank()) {
                        "Resi belum terbaca. Pastikan foto resi/barcode terang & fokus, lalu coba lagi. ($reason)"
                    } else {
                        "Resi belum terbaca. Pastikan foto resi/barcode terang, fokus, dan tidak buram."
                    },
                    cloudError,
                )
            }
        }
    }

    private suspend fun extractOnDeviceHints(bitmap: Bitmap): OnDeviceVisionHints = coroutineScope {
        val barcodeDeferred = async(Dispatchers.Default) {
            runCatching { detectBarcodesWithRotationFallback(bitmap) }
                .onFailure { Log.w(TAG, "ML Kit barcode scan skipped", it) }
                .getOrDefault(emptyList())
        }
        val textDeferred = async(Dispatchers.Default) {
            runCatching { detectTextWithRotationFallback(bitmap) }
                .onFailure { Log.w(TAG, "ML Kit text OCR skipped", it) }
                .getOrDefault("")
        }
        OnDeviceVisionHints(
            barcodes = barcodeDeferred.await(),
            ocrText = textDeferred.await(),
        )
    }

    private suspend fun detectBarcodesWithRotationFallback(bitmap: Bitmap): List<String> {
        val rotations = intArrayOf(0, 90, 270)
        val collected = linkedSetOf<String>()
        for (deg in rotations) {
            val image = InputImage.fromBitmap(bitmap, deg)
            val found = barcodeScanner.process(image).awaitMlKit()
            for (barcode in found) {
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    collected.add(raw)
                }
            }
            if (collected.isNotEmpty()) break
        }
        return collected.toList()
    }

    private suspend fun detectTextWithRotationFallback(bitmap: Bitmap): String {
        val uprightText = textRecognizer.process(InputImage.fromBitmap(bitmap, 0))
            .awaitMlKit()
            .text
            .trim()
        if (uprightText.length >= 24) return uprightText

        // Try 90 / 270 degrees if thermal sticker photo was sideways without EXIF tag
        var bestText = uprightText
        for (deg in intArrayOf(90, 270)) {
            val rotatedText = textRecognizer.process(InputImage.fromBitmap(bitmap, deg))
                .awaitMlKit()
                .text
                .trim()
            if (rotatedText.length > bestText.length) {
                bestText = rotatedText
            }
            if (bestText.length >= 40) break
        }
        return bestText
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

        private fun hasUsableResiData(result: ScannedResiResult): Boolean {
            return result.receiptNumber.isNotBlank() ||
                result.items.isNotEmpty() ||
                result.customerName.isNotBlank() ||
                result.totalAmount > 0L
        }

        private fun Any?.asCleanString(maxLen: Int): String =
            (this as? String)?.trim()?.take(maxLen).orEmpty()

        private fun Any?.asLongOr(defaultVal: Long): Long = when (this) {
            is Number -> this.toLong()
            is String -> ShopeeResiParser.parseRupiahDigits(this).takeIf { it > 0L || this.trim() == "0" } ?: defaultVal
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
                decodeUriBitmap(context, uri, maxDim = 960)
            }.getOrNull()
        }

        suspend fun decodeAndPrepareBitmap(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
            val scaled = decodeUriBitmap(context, uri, maxDim = MAX_IMAGE_DIM)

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

        private fun decodeUriBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().lowercase()
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Gagal membuka file resi yang dipilih.")

            if (rawBytes.isEmpty()) {
                throw IllegalStateException("File resi kosong atau tidak dapat dibaca.")
            }

            val looksLikePdf = mime.contains("pdf") ||
                uri.toString().lowercase().endsWith(".pdf") ||
                (rawBytes.size >= 5 && String(rawBytes, 0, 5, Charsets.US_ASCII) == "%PDF-")

            if (looksLikePdf) {
                return renderFirstPdfPage(context, rawBytes, maxDim)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(java.nio.ByteBuffer.wrap(rawBytes))
                    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = false
                        val srcW = info.size.width
                        val srcH = info.size.height
                        val maxSide = maxOf(srcW, srcH)
                        if (maxSide > maxDim && maxSide > 0) {
                            val ratio = maxDim.toFloat() / maxSide.toFloat()
                            decoder.setTargetSize(
                                (srcW * ratio).toInt().coerceAtLeast(1),
                                (srcH * ratio).toInt().coerceAtLeast(1),
                            )
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "ImageDecoder fallback to BitmapFactory", e)
                }
            }

            return decodeBitmapFromBytesLegacy(rawBytes, maxDim)
        }

        private fun renderFirstPdfPage(context: Context, pdfBytes: ByteArray, maxDim: Int): Bitmap {
            val tempPdf = File.createTempFile("resi_pdf_", ".pdf", context.cacheDir)
            try {
                tempPdf.writeBytes(pdfBytes)
                val pfd = android.os.ParcelFileDescriptor.open(
                    tempPdf,
                    android.os.ParcelFileDescriptor.MODE_READ_ONLY,
                )
                pfd.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (renderer.pageCount <= 0) {
                            throw IllegalStateException("File PDF resi tidak memiliki halaman.")
                        }
                        renderer.openPage(0).use { page ->
                            val maxSide = maxOf(page.width, page.height).coerceAtLeast(1)
                            val scale = (maxDim.toFloat() / maxSide.toFloat()).coerceIn(1.5f, 4.0f)
                            val targetW = (page.width * scale).toInt().coerceIn(1, maxDim)
                            val targetH = (page.height * scale).toInt().coerceIn(1, maxDim)
                            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            return bitmap
                        }
                    }
                }
            } finally {
                tempPdf.delete()
            }
        }

        private fun decodeBitmapFromBytesLegacy(bytes: ByteArray, maxDim: Int): Bitmap {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)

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
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: throw IllegalStateException("Format gambar resi tidak dapat dibaca.")

            val rotated = try {
                val orientation = ByteArrayInputStream(bytes).use { stream ->
                    android.media.ExifInterface(stream).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                }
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

private suspend fun <T> Task<T>.awaitMlKit(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }.addOnFailureListener { error ->
        if (cont.isActive) cont.resumeWithException(error)
    }.addOnCanceledListener {
        cont.cancel()
    }
}
