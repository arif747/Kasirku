package com.example.data.ai

import com.example.data.model.PaymentMethod
import com.example.data.model.SaleMode

/**
 * Deterministic on-device parser & post-processor for Indonesian marketplace shipping labels
 * (especially Shopee / SPX Express, J&T, JNE, SiCepat, Anteraja, ID Express, Ninja, Tokopedia,
 * Lazada) and retail receipts.
 *
 * Works with ML Kit Barcode + OCR outputs both to enrich Cloud AI prompts/results and as an
 * automatic offline / error fallback when Firebase AI is unreachable.
 */
object ShopeeResiParser {

    private val knownCourierTrackingRegex = Regex(
        pattern = "\\b(SPXID[A-Z0-9]{6,25}|SPX[A-Z0-9]{8,25}|SOC[A-Z0-9]{6,22}|TKP[A-Z0-9]{6,22}|JNAP[0-9A-Z]{6,20}|TLJR[0-9A-Z]{6,20}|NVID[0-9A-Z]{6,20}|SHPE[0-9A-Z]{6,20}|LXAD[0-9A-Z]{6,20}|IDE[0-9]{8,18}|IDS[0-9]{8,18}|JP[0-9]{8,18}|JX[0-9]{8,18}|JD[0-9]{8,18}|JT[0-9]{8,18}|ID[0-9]{8,18}[A-Z0-9]*|CM[0-9]{8,18}|TG[A-Z0-9]{8,20})\\b",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val labeledResiSameLineRegex = Regex(
        pattern = "(?:no\\.?\\s*resi|resi|awb|no\\.?\\s*awb|tracking(?:\\s*no\\.?)?)\\s*[:\\-#]?\\s*([A-Z0-9][A-Z0-9\\-\\s]{6,36})",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val resiHeaderOnlyRegex = Regex(
        pattern = "^(?:no\\.?\\s*resi|resi|awb|no\\.?\\s*awb|tracking(?:\\s*no\\.?)?)\\s*[:\\-#]?$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val orderNumberRegex = Regex(
        pattern = "(?:no\\.?\\s*pesanan|order\\s*(?:id|no\\.?)|id\\s*pesanan)\\s*[:\\-#]?\\s*([A-Z0-9\\-]{6,30})",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val orderHeaderOnlyRegex = Regex(
        pattern = "^(?:no\\.?\\s*pesanan|order\\s*(?:id|no\\.?)?|id\\s*pesanan)\\s*[:\\-#]?$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val recipientLabelRegex = Regex(
        pattern = "^(?:penerima|kepada|pembeli|buyer|tujuan|nama\\s*penerima)\\s*[:\\-]\\s*(.*)$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val rupiahValueRegex = Regex(
        pattern = "(?:rp\\.?|idr)\\s*([0-9][0-9.,]*)",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val codLineRegex = Regex(
        pattern = "(?:cod|bayar\\s*di\\s*tempat|tagihan\\s*cod|cod\\s*cek\\s*dulu)(.*)$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val nonCodRegex = Regex(
        pattern = "\\b(?:non[\\s\\-]?cod|cashless)\\b",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val qtySuffixRegex = Regex(
        pattern = "(?:qty\\s*[:\\-]?\\s*|x\\s*)(\\d{1,4})\\b|\\b(\\d{1,4})\\s*(?:pcs|unit|buah|pak|lsn|dus)\\b",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val numericAwbBarcodeRegex = Regex("^[0-9]{10,20}$")
    private val alphanumericBarcodeRegex = Regex("^[A-Z0-9\\-]{8,35}$", RegexOption.IGNORE_CASE)

    private val ignoredProductPrefixes = listOf(
        "no. resi", "no resi", "resi", "awb", "no. pesanan", "no pesanan", "order",
        "pengirim", "penerima", "kepada", "alamat", "telp", "hp", "berat", "batas kirim",
        "cod", "non-cod", "non cod", "cashless", "shopee", "spx", "j&t", "jne", "sicepat",
        "anteraja", "id express", "ninja", "lazada", "tokopedia", "tiktok", "reguler",
        "hemat", "kargo", "instant", "same day", "ongkir", "subtotal", "total", "diskon",
        "catatan", "pesan", "varian", "variasi", "sku", "nama produk", "# ", "no ",
    )

    fun extractBestBarcode(barcodes: List<String>): String {
        val cleaned = barcodes
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // 1. Highest priority: explicit known Shopee / Indonesian courier tracking code anywhere inside barcode/QR text
        for (raw in cleaned) {
            knownCourierTrackingRegex.find(raw)?.groupValues?.getOrNull(1)?.let { match ->
                return match.uppercase().take(40)
            }
        }
        // 2. Clean alphanumeric shipping AWB barcode (not a URL, not a phone number)
        for (raw in cleaned) {
            val compact = raw.replace(" ", "").uppercase()
            if (alphanumericBarcodeRegex.matches(compact) &&
                compact.any { it.isLetter() } &&
                compact.any { it.isDigit() }
            ) {
                return compact.take(40)
            }
        }
        // 3. Numeric AWB barcode (e.g. SiCepat 00..., Anteraja 1000..., JNE 01...)
        for (raw in cleaned) {
            val compact = raw.replace(" ", "")
            if (numericAwbBarcodeRegex.matches(compact) && !compact.startsWith("08") && !compact.startsWith("628")) {
                return compact.take(40)
            }
        }
        return ""
    }

    fun parseRupiahDigits(rawAmount: String): Long {
        val cleaned = rawAmount.trim()
        if (cleaned.isEmpty()) return 0L
        // Strip trailing ",00" or ".00" fractional cents if present
        val withoutDecimals = cleaned.replace(Regex("[.,]00$"), "")
        val digitsOnly = withoutDecimals.filter { it.isDigit() }
        return digitsOnly.toLongOrNull()?.coerceIn(0L, 1_000_000_000L) ?: 0L
    }

    fun parse(
        barcodes: List<String> = emptyList(),
        ocrText: String = "",
    ): ScannedResiResult {
        val lines = ocrText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val fullUpper = ocrText.uppercase()
        val isShopee = fullUpper.contains("SHOPEE") ||
            fullUpper.contains("SPX") ||
            barcodes.any { it.uppercase().contains("SPX") }
        val courier = detectCourier(fullUpper, barcodes)

        // 1. Extract No. Pesanan first so we never mistake it for No. Resi
        val orderNumber = extractOrderNumber(lines)

        // 2. Extract No. Resi (barcode first, then explicit OCR label, then known courier code)
        var receiptNumber = extractBestBarcode(barcodes)
        if (receiptNumber.isBlank()) {
            receiptNumber = extractResiFromLines(lines, orderNumber)
        }
        if (receiptNumber.isBlank()) {
            receiptNumber = knownCourierTrackingRegex.find(ocrText)?.groupValues?.getOrNull(1)
                ?.uppercase()
                ?.take(40)
                .orEmpty()
        }

        // 3. Extract recipient name
        val customerName = extractRecipientName(lines)

        // 4. Extract COD / total / payment method
        val codAmount = extractCodAmount(lines)
        val totalFromSummary = extractSummaryTotal(lines)
        val isNonCodExplicit = nonCodRegex.containsMatchIn(ocrText)
        val effectiveTotal = when {
            codAmount > 0L -> codAmount
            totalFromSummary > 0L -> totalFromSummary
            else -> 0L
        }

        val paymentMethod = when {
            codAmount > 0L -> PaymentMethod.UNPAID
            fullUpper.contains("QRIS") -> PaymentMethod.QRIS
            fullUpper.contains("TRANSFER") || fullUpper.contains("VIRTUAL ACCOUNT") ||
                fullUpper.contains("BCA") || fullUpper.contains("BRI") ||
                fullUpper.contains("MANDIRI") || fullUpper.contains("BNI") -> PaymentMethod.TRANSFER
            isNonCodExplicit -> PaymentMethod.CASH
            else -> PaymentMethod.CASH
        }

        // 5. Extract items from product lines
        val items = extractItems(lines, effectiveTotal, receiptNumber, courier, isShopee, codAmount > 0L)

        // 6. Build informative note
        val noteParts = buildList {
            if (isShopee && !courier.contains("Shopee", ignoreCase = true) && !courier.contains("SPX", ignoreCase = true)) {
                add("Shopee")
            }
            if (courier.isNotBlank()) add(courier)
            if (orderNumber.isNotBlank()) add("No. Pesanan: $orderNumber")
            if (codAmount > 0L) add("COD") else if (isNonCodExplicit) add("Cashless / Non-COD")
        }
        val note = noteParts.joinToString(" • ").take(150)

        return ScannedResiResult(
            receiptNumber = receiptNumber,
            customerName = customerName,
            saleMode = SaleMode.RETAIL,
            items = items,
            discountAmount = 0L,
            taxAmount = 0L,
            paymentMethod = paymentMethod,
            cashReceived = if (paymentMethod == PaymentMethod.CASH && effectiveTotal > 0L) effectiveTotal else 0L,
            note = note,
        )
    }

    fun mergeCloudAndLocal(
        cloud: ScannedResiResult,
        local: ScannedResiResult,
        barcodes: List<String> = emptyList(),
    ): ScannedResiResult {
        val barcodeResi = extractBestBarcode(barcodes)
        val cloudResiClean = FirebaseResiScannerService.normalizeReceiptNumber(cloud.receiptNumber)

        val resolvedResi = when {
            barcodeResi.isNotBlank() && (
                cloudResiClean.isBlank() ||
                    cloudResiClean.length < 6 ||
                    isLikelyOrderIdNotResi(cloudResiClean, local.note)
                ) -> barcodeResi
            cloudResiClean.isNotBlank() && !isLikelyOrderIdNotResi(cloudResiClean, local.note) -> cloudResiClean
            local.receiptNumber.isNotBlank() -> local.receiptNumber
            else -> cloudResiClean
        }

        val resolvedItems = when {
            cloud.items.isNotEmpty() -> cloud.items
            local.items.isNotEmpty() -> local.items
            else -> emptyList()
        }

        val resolvedCustomer = cloud.customerName.ifBlank { local.customerName }
        val resolvedNote = when {
            cloud.note.isNotBlank() -> cloud.note
            else -> local.note
        }
        val resolvedPayment = if (cloud.paymentMethod == PaymentMethod.CASH && local.paymentMethod == PaymentMethod.UNPAID) {
            PaymentMethod.UNPAID
        } else {
            cloud.paymentMethod
        }

        return cloud.copy(
            receiptNumber = resolvedResi,
            customerName = resolvedCustomer,
            items = resolvedItems,
            paymentMethod = resolvedPayment,
            note = resolvedNote,
        )
    }

    private fun isLikelyOrderIdNotResi(candidate: String, note: String): Boolean {
        val orderMatch = orderNumberRegex.find(note)?.groupValues?.getOrNull(1)?.trim()
        return !orderMatch.isNullOrBlank() && candidate.equals(orderMatch, ignoreCase = true)
    }

    private fun detectCourier(fullUpper: String, barcodes: List<String>): String {
        val joined = fullUpper + " " + barcodes.joinToString(" ").uppercase()
        return when {
            joined.contains("SPX EXPRESS") || joined.contains("SHOPEE XPRESS") || joined.contains("SPXID") -> "SPX Express"
            joined.contains("J&T CARGO") -> "J&T Cargo"
            joined.contains("J&T") || Regex("\\bJP\\d{8,}").containsMatchIn(joined) -> "J&T Express"
            joined.contains("SICEPAT") -> "SiCepat"
            joined.contains("ANTERAJA") -> "Anteraja"
            joined.contains("ID EXPRESS") || Regex("\\bIDE\\d{8,}").containsMatchIn(joined) -> "ID Express"
            joined.contains("NINJA") || Regex("\\bNVID").containsMatchIn(joined) -> "Ninja Xpress"
            joined.contains("JNE") || Regex("\\b(CM\\d{8,}|JNAP)").containsMatchIn(joined) -> "JNE"
            joined.contains("GOSEND") -> "GoSend"
            joined.contains("GRAB") -> "GrabExpress"
            joined.contains("POS INDONESIA") -> "Pos Indonesia"
            joined.contains("SHOPEE") -> "Shopee"
            joined.contains("TOKOPEDIA") -> "Tokopedia"
            joined.contains("LAZADA") -> "Lazada"
            joined.contains("TIKTOK") -> "TikTok Shop"
            else -> ""
        }
    }

    private fun extractOrderNumber(lines: List<String>): String {
        for (i in lines.indices) {
            val line = lines[i]
            orderNumberRegex.find(line)?.groupValues?.getOrNull(1)?.let { found ->
                val compact = found.replace(" ", "").trim().take(30)
                if (compact.length >= 6) return compact.uppercase()
            }
            if (orderHeaderOnlyRegex.matches(line) && i + 1 < lines.size) {
                val next = lines[i + 1].replace(" ", "").trim()
                if (next.matches(Regex("^[A-Z0-9\\-]{6,30}$", RegexOption.IGNORE_CASE))) {
                    return next.uppercase()
                }
            }
        }
        return ""
    }

    private fun extractResiFromLines(lines: List<String>, orderNumber: String): String {
        for (i in lines.indices) {
            val line = lines[i]
            labeledResiSameLineRegex.find(line)?.groupValues?.getOrNull(1)?.let { found ->
                val candidate = found.replace(" ", "").trim().uppercase().take(40)
                if (candidate.length >= 6 &&
                    !candidate.equals(orderNumber, ignoreCase = true) &&
                    candidate.any { it.isDigit() }
                ) {
                    return candidate
                }
            }
            if (resiHeaderOnlyRegex.matches(line) && i + 1 < lines.size) {
                val next = lines[i + 1].replace(" ", "").trim().uppercase()
                if (next.length in 6..40 &&
                    next.matches(Regex("^[A-Z0-9\\-]+$")) &&
                    next.any { it.isDigit() } &&
                    !next.equals(orderNumber, ignoreCase = true)
                ) {
                    return next
                }
            }
        }
        return ""
    }

    private fun extractRecipientName(lines: List<String>): String {
        for (i in lines.indices) {
            val line = lines[i]
            val match = recipientLabelRegex.find(line) ?: continue
            val inlineValue = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val candidate = if (inlineValue.isNotBlank()) {
                inlineValue
            } else if (i + 1 < lines.size) {
                lines[i + 1].trim()
            } else {
                ""
            }
            val cleaned = candidate
                .substringBefore("(")
                .substringBefore("628")
                .substringBefore("+62")
                .substringBefore("08")
                .substringBefore(",")
                .trim()
                .trimEnd('-', ':', '|', '/')
                .take(60)
            if (cleaned.length >= 2 && cleaned.any { it.isLetter() }) {
                return cleaned
            }
        }
        return ""
    }

    private fun extractCodAmount(lines: List<String>): Long {
        for (i in lines.indices) {
            val line = lines[i]
            if (nonCodRegex.containsMatchIn(line)) continue
            val codMatch = codLineRegex.find(line) ?: continue
            val tail = codMatch.groupValues.getOrNull(1).orEmpty()
            rupiahValueRegex.find(tail)?.groupValues?.getOrNull(1)?.let { amt ->
                val parsed = parseRupiahDigits(amt)
                if (parsed > 0L) return parsed
            }
            // Check next line if COD label was alone on the line
            if (tail.isBlank() && i + 1 < lines.size) {
                rupiahValueRegex.find(lines[i + 1])?.groupValues?.getOrNull(1)?.let { amt ->
                    val parsed = parseRupiahDigits(amt)
                    if (parsed > 0L) return parsed
                }
            }
        }
        return 0L
    }

    private fun extractSummaryTotal(lines: List<String>): Long {
        var bestTotal = 0L
        for (line in lines) {
            val lower = line.lowercase()
            if (lower.contains("total pembayaran") ||
                lower.contains("total pesanan") ||
                lower.contains("grand total") ||
                lower.startsWith("total")
            ) {
                rupiahValueRegex.findAll(line).lastOrNull()?.groupValues?.getOrNull(1)?.let { amt ->
                    val parsed = parseRupiahDigits(amt)
                    if (parsed > bestTotal) bestTotal = parsed
                }
            }
        }
        return bestTotal
    }

    private fun extractItems(
        lines: List<String>,
        effectiveTotal: Long,
        receiptNumber: String,
        courier: String,
        isShopee: Boolean,
        isCod: Boolean,
    ): List<ScannedResiItem> {
        val items = mutableListOf<ScannedResiItem>()
        var inProductSection = false

        for (i in lines.indices) {
            val line = lines[i]
            val lower = line.lowercase()

            if (lower.contains("nama produk") ||
                lower.startsWith("produk:") ||
                lower.contains("daftar produk") ||
                lower.contains("rincian pesanan")
            ) {
                inProductSection = true
                // Handle single-line "Produk: Kaos Polos x2"
                val afterColon = line.substringAfter("Produk:", "").trim()
                if (afterColon.length >= 2) {
                    parseProductLine(afterColon)?.let { items.add(it) }
                }
                continue
            }

            // Numbered Shopee product table row e.g. "1. Kaos Polos Hitam | XL | Qty: 2" or "1 | Hijab | 2 pcs"
            val numberedRow = Regex("^#?(\\d{1,2})[.)|\\s]+(.+)$").find(line)
            if (numberedRow != null && (inProductSection || line.contains("|") || qtySuffixRegex.containsMatchIn(line))) {
                val body = numberedRow.groupValues[2].trim()
                if (body.length >= 3 && !isIgnoredMetadataLine(body)) {
                    parseProductLine(body)?.let { items.add(it) }
                    continue
                }
            }

            // Receipt / Shopee order screenshot line containing Rp price + optional quantity
            val priceMatch = rupiahValueRegex.findAll(line).lastOrNull()
            if (priceMatch != null && !isIgnoredMetadataLine(line)) {
                val priceVal = parseRupiahDigits(priceMatch.groupValues[1])
                val namePart = line.substring(0, priceMatch.range.first).trim()
                    .trimEnd('-', ':', '|', '.')
                if (namePart.length >= 3 && namePart.any { it.isLetter() } && !isIgnoredMetadataLine(namePart)) {
                    val qty = extractQuantity(namePart).coerceAtLeast(
                        if (i + 1 < lines.size) extractStandaloneQty(lines[i + 1]) else 1L
                    )
                    val cleanName = stripQtyTokens(namePart).take(80)
                    if (cleanName.isNotBlank()) {
                        items.add(
                            ScannedResiItem(
                                name = cleanName,
                                unitPrice = if (qty > 1L && priceVal >= qty) priceVal else priceVal,
                                quantity = qty,
                            )
                        )
                    }
                }
            } else if (inProductSection && !isIgnoredMetadataLine(line) && line.length >= 3 && line.any { it.isLetter() }) {
                if (lower.startsWith("pesan:") || lower.startsWith("total") || lower.startsWith("batas kirim")) {
                    inProductSection = false
                    continue
                }
                // Check if next line is standalone qty like "x2" or "Qty: 2"
                val nextQty = if (i + 1 < lines.size) extractStandaloneQty(lines[i + 1]) else 0L
                val item = parseProductLine(line, defaultQty = if (nextQty > 0L) nextQty else 1L)
                if (item != null) items.add(item)
            }
        }

        if (items.isNotEmpty()) {
            if (effectiveTotal > 0L && items.sumOf { it.subtotal } == 0L) {
                val first = items.first()
                items[0] = first.copy(unitPrice = (effectiveTotal / first.quantity.coerceAtLeast(1L)).coerceAtLeast(0L))
            }
            return items.take(50)
        }

        // Synthesize 1 summary item if shipping label has tracking/courier/COD info
        if (receiptNumber.isNotBlank() || effectiveTotal > 0L || courier.isNotBlank()) {
            val labelPrefix = when {
                isShopee && courier.isNotBlank() && !courier.equals("Shopee", ignoreCase = true) -> "Paket Shopee ($courier)"
                isShopee -> "Paket Shopee"
                courier.isNotBlank() -> "Paket $courier"
                else -> "Paket Resi"
            }
            val itemName = buildString {
                append(labelPrefix)
                if (isCod) append(" COD")
                if (receiptNumber.isNotBlank()) append(" $receiptNumber")
            }.take(80)

            return listOf(
                ScannedResiItem(
                    name = itemName,
                    unitPrice = effectiveTotal,
                    quantity = 1L,
                )
            )
        }

        return emptyList()
    }

    private fun parseProductLine(raw: String, defaultQty: Long = 1L): ScannedResiItem? {
        if (isIgnoredMetadataLine(raw)) return null
        val priceVal = rupiahValueRegex.findAll(raw).lastOrNull()?.groupValues?.getOrNull(1)
            ?.let { parseRupiahDigits(it) } ?: 0L
        val withoutPrice = rupiahValueRegex.replace(raw, "").trim()
        val qty = extractQuantity(withoutPrice).takeIf { it > 0L } ?: defaultQty
        val cleanName = stripQtyTokens(withoutPrice)
            .replace(Regex("\\s*\\|\\s*"), " • ")
            .trim()
            .trim('•', '-', ':', ' ')
            .take(80)
        if (cleanName.length < 2 || !cleanName.any { it.isLetter() }) return null
        return ScannedResiItem(
            name = cleanName,
            unitPrice = priceVal,
            quantity = qty.coerceIn(1L, 10_000L),
        )
    }

    private fun extractQuantity(text: String): Long {
        val m = qtySuffixRegex.find(text) ?: return 0L
        val q = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toLongOrNull() ?: return 0L
        return q.coerceIn(1L, 10_000L)
    }

    private fun extractStandaloneQty(line: String): Long {
        val m = Regex("^(?:qty\\s*[:\\-]?\\s*|x\\s*)(\\d{1,4})\\s*$", RegexOption.IGNORE_CASE).find(line.trim())
            ?: return 0L
        return m.groupValues[1].toLongOrNull()?.coerceIn(1L, 10_000L) ?: 0L
    }

    private fun stripQtyTokens(text: String): String {
        return text
            .replace(Regex("\\bqty\\s*[:\\-]?\\s*\\d{1,4}\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(?:^|\\s)x\\s*\\d{1,4}\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\(\\s*\\d{1,4}\\s*(?:pcs|unit|buah|pak)?\\s*\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun isIgnoredMetadataLine(line: String): Boolean {
        val lower = line.trim().lowercase()
        if (lower.startsWith("+62") || lower.startsWith("628") || lower.startsWith("08")) return true
        return ignoredProductPrefixes.any { prefix ->
            lower == prefix.trim() || lower.startsWith(prefix)
        }
    }
}
