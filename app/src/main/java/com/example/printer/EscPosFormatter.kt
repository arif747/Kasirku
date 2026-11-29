package com.example.printer

import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.resolvePerItemDiscounts
import com.example.util.formatRupiah
import com.example.util.formatTimestamp
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ThermalPaperWidth(
    val code: String,
    val label: String,
    val charColumns: Int,
) {
    MM_58("58MM", "58 mm (32 kolom)", 32),
    MM_80("80MM", "80 mm (48 kolom)", 48);

    companion object {
        fun fromCode(raw: String?): ThermalPaperWidth =
            entries.firstOrNull { it.code == raw } ?: MM_58
    }
}

object EscPosFormatter {

    private val ESC_INIT = byteArrayOf(0x1B, 0x40)
    private val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    private val BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    private val BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    private val SIZE_NORMAL = byteArrayOf(0x1D, 0x21, 0x00)
    private val SIZE_DOUBLE_H = byteArrayOf(0x1D, 0x21, 0x01)
    private val CUT_PARTIAL = byteArrayOf(0x1D, 0x56, 0x42, 0x03)

    private val idLocale = Locale.forLanguageTag("id-ID")
    private val charset: Charset = Charsets.UTF_8

    fun buildTestPrintBytes(
        storeName: String,
        printerName: String,
        paperWidth: ThermalPaperWidth,
        autoCut: Boolean,
    ): ByteArray {
        val cols = paperWidth.charColumns
        val out = ByteArrayOutputStream()
        out.write(ESC_INIT)
        out.write(ALIGN_CENTER)
        out.write(SIZE_DOUBLE_H)
        out.write(BOLD_ON)
        out.writeLine(sanitizeAscii(storeName.ifBlank { "KASIRKU POS" }).uppercase(idLocale))
        out.write(SIZE_NORMAL)
        out.write(BOLD_OFF)
        out.writeLine("TES CETAK PRINTER TERMAL")
        out.writeLine("-".repeat(cols))

        out.write(ALIGN_LEFT)
        out.writeLine(leftRightLine("Printer", sanitizeAscii(printerName.ifBlank { "Bluetooth" }), cols))
        out.writeLine(leftRightLine("Lebar", paperWidth.label, cols))
        val timeText = SimpleDateFormat("dd/MM/yyyy HH:mm", idLocale).format(Date())
        out.writeLine(leftRightLine("Waktu", timeText, cols))
        out.writeLine("-".repeat(cols))

        out.write(ALIGN_CENTER)
        out.writeLine("Koneksi printer termal berhasil!")
        out.writeLine("Siap mencetak struk KasirKu.")
        out.writeLine("")
        out.writeLine("")
        out.writeLine("")
        if (autoCut) {
            out.write(CUT_PARTIAL)
        }
        return out.toByteArray()
    }

    fun buildReceiptBytes(
        tx: PosTransaction,
        store: StoreProfile,
        paperWidth: ThermalPaperWidth,
        autoCut: Boolean,
    ): ByteArray {
        val cols = paperWidth.charColumns
        val out = ByteArrayOutputStream()

        out.write(ESC_INIT)
        out.write(ALIGN_CENTER)
        out.write(SIZE_DOUBLE_H)
        out.write(BOLD_ON)
        out.writeLine(sanitizeAscii(store.storeName.ifBlank { "KASIRKU" }).uppercase(idLocale))
        out.write(SIZE_NORMAL)
        out.write(BOLD_OFF)

        if (store.address.isNotBlank()) {
            wrapText(sanitizeAscii(store.address), cols).forEach { out.writeLine(it) }
        }
        if (store.phone.isNotBlank()) {
            out.writeLine("Telp: ${sanitizeAscii(store.phone)}")
        }
        out.writeLine("=".repeat(cols))

        out.write(ALIGN_LEFT)
        out.writeLine(leftRightLine("No", sanitizeAscii(tx.receiptNumber), cols))
        out.writeLine(leftRightLine("Tgl", sanitizeAscii(formatTimestamp(tx.createdAt)), cols))
        if (tx.saleMode == SaleMode.WHOLESALE.code) {
            out.writeLine(leftRightLine("Mode", "GROSIR", cols))
        }
        if (tx.customerName.isNotBlank()) {
            out.writeLine(leftRightLine("Plg", sanitizeAscii(tx.customerName), cols))
        }
        when (TransactionStatus.fromCode(tx.status)) {
            TransactionStatus.VOID -> {
                out.write(BOLD_ON)
                out.writeLine("STATUS: DIBATALKAN (VOID)")
                out.write(BOLD_OFF)
            }
            TransactionStatus.UNPAID -> {
                out.write(BOLD_ON)
                out.writeLine("STATUS: BELUM DIBAYAR")
                out.write(BOLD_OFF)
            }
            TransactionStatus.COMPLETED -> Unit
        }
        out.writeLine("-".repeat(cols))

        val perItemDiscounts = tx.resolvePerItemDiscounts()
        tx.items.forEachIndexed { idx, item ->
            val itemDisc = perItemDiscounts.getOrElse(idx) { 0L }
            val itemNet = (item.subtotal - itemDisc).coerceAtLeast(0L)
            wrapText(sanitizeAscii(item.name), cols).forEach { out.writeLine(it) }
            val qtyPrice = " ${item.quantity} x ${formatRupiah(item.unitPrice)}"
            val sub = formatRupiah(item.subtotal)
            out.writeLine(leftRightLine(qtyPrice, sub, cols))
            if (itemDisc > 0L) {
                out.writeLine(leftRightLine(" Diskon -${formatRupiah(itemDisc)}", formatRupiah(itemNet), cols))
            }
        }

        out.writeLine("-".repeat(cols))
        if (tx.taxAmount > 0L) {
            val afterDisc = (tx.subtotal - tx.discountAmount).coerceAtLeast(0L)
            out.writeLine(leftRightLine("Subtotal", formatRupiah(afterDisc), cols))
            out.writeLine(leftRightLine("Pajak/Biaya", formatRupiah(tx.taxAmount), cols))
        }

        out.write(BOLD_ON)
        out.writeLine(leftRightLine("TOTAL", formatRupiah(tx.totalAmount), cols))
        out.write(BOLD_OFF)

        out.writeLine(leftRightLine("Metode", PaymentMethod.fromCode(tx.paymentMethod).label, cols))
        if (tx.paymentMethod == PaymentMethod.CASH.code) {
            out.writeLine(leftRightLine("Tunai", formatRupiah(tx.cashReceived), cols))
            out.writeLine(leftRightLine("Kembali", formatRupiah(tx.changeAmount), cols))
        }

        if (tx.note.isNotBlank()) {
            out.writeLine("-".repeat(cols))
            wrapText("Catatan: ${sanitizeAscii(tx.note)}", cols).forEach { out.writeLine(it) }
        }

        out.writeLine("=".repeat(cols))
        out.write(ALIGN_CENTER)
        val footer = sanitizeAscii(store.receiptFooter.ifBlank { "Terima kasih telah berbelanja!" })
        wrapText(footer, cols).forEach { out.writeLine(it) }
        out.writeLine("")
        out.writeLine("")
        out.writeLine("")

        if (autoCut) {
            out.write(CUT_PARTIAL)
        }
        return out.toByteArray()
    }

    internal fun leftRightLine(left: String, right: String, width: Int): String {
        val cleanLeft = left.trimEnd()
        val cleanRight = right.trim()
        val minGap = 1
        val maxLeftLen = (width - cleanRight.length - minGap).coerceAtLeast(1)
        val trimmedLeft = if (cleanLeft.length > maxLeftLen) {
            cleanLeft.take(maxLeftLen)
        } else {
            cleanLeft
        }
        val spaces = (width - trimmedLeft.length - cleanRight.length).coerceAtLeast(1)
        return trimmedLeft + " ".repeat(spaces) + cleanRight
    }

    internal fun wrapText(text: String, width: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            if (word.length > width) {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current = StringBuilder()
                }
                var idx = 0
                while (idx < word.length) {
                    val end = minOf(idx + width, word.length)
                    lines.add(word.substring(idx, end))
                    idx = end
                }
                continue
            }
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= width) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun sanitizeAscii(raw: String): String =
        raw.replace("•", "-")
            .replace("—", "-")
            .replace("–", "-")
            .replace("…", "...")

    private fun ByteArrayOutputStream.writeLine(line: String) {
        write(line.toByteArray(charset))
        write('\n'.code)
    }
}
