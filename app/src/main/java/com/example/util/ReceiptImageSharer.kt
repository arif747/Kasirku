package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.resolvePerItemDiscounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object ReceiptImageSharer {

    private const val IMAGE_WIDTH = 720
    private const val HORIZONTAL_PADDING = 40f
    private const val TOP_PADDING = 44f
    private const val SERRATED_HEIGHT = 20f
    private const val BOTTOM_BACKDROP_PAD = 18f
    private const val CACHE_SUBDIR = "shared_receipts"

    suspend fun createReceiptImageUri(
        context: Context,
        transaction: PosTransaction,
        store: StoreProfile,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = renderReceiptBitmap(transaction, store, context)
            try {
                val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
                dir.listFiles()?.forEach { old ->
                    if (System.currentTimeMillis() - old.lastModified() > 30 * 60 * 1000L) {
                        old.delete()
                    }
                }
                val safeReceiptNo = transaction.receiptNumber
                    .replace(Regex("[^A-Za-z0-9_-]"), "_")
                    .ifBlank { "struk" }
                val outFile = File(dir, "struk_${safeReceiptNo}_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        "Gagal menyimpan gambar struk."
                    }
                    stream.flush()
                }
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    fun launchImageShareChooser(
        context: Context,
        imageUri: Uri,
        receiptNumber: String,
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            clipData = ClipData.newUri(context.contentResolver, "Struk $receiptNumber", imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Bagikan Struk").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    fun renderReceiptBitmap(
        tx: PosTransaction,
        store: StoreProfile,
        context: Context? = null,
    ): Bitmap {
        val idLocale = Locale.forLanguageTag("id-ID")
        val contentLeft = HORIZONTAL_PADDING
        val contentRight = IMAGE_WIDTH - HORIZONTAL_PADDING
        val contentWidth = contentRight - contentLeft
        val centerX = IMAGE_WIDTH / 2f

        // Match ReceiptDialog thermal paper palette and JetBrains Mono font 1:1
        val paperBg = Color.rgb(255, 253, 248) // #FFFDF8
        val outerBackdrop = Color.rgb(234, 237, 234)
        val ink = Color.rgb(31, 36, 33) // #1F2421
        val mutedInk = Color.argb(200, 31, 36, 33) // ~0.78f alpha
        val dividerColor = Color.argb(51, 31, 36, 33) // 0.2f alpha
        val amber = Color.rgb(180, 83, 9) // #B45309
        val crimson = Color.rgb(186, 26, 26)

        val baseMono = if (context != null) {
            runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }.getOrNull()
                ?: Typeface.MONOSPACE
        } else {
            Typeface.MONOSPACE
        }
        val monoRegular = Typeface.create(baseMono, Typeface.NORMAL)
        val monoBold = Typeface.create(baseMono, Typeface.BOLD)

        val storeTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 25f
            typeface = monoBold
            textAlign = Paint.Align.CENTER
        }
        val centeredHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 22f
            typeface = monoRegular
            textAlign = Paint.Align.CENTER
        }
        val centeredFooterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 22f
            typeface = monoRegular
            textAlign = Paint.Align.CENTER
        }
        val bodyLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 22f
            typeface = monoRegular
        }
        val boldLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 22f
            typeface = monoBold
        }
        val bodyRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 22f
            typeface = monoRegular
            textAlign = Paint.Align.RIGHT
        }
        val boldRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 22f
            typeface = monoBold
            textAlign = Paint.Align.RIGHT
        }
        val mutedLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 22f
            typeface = monoRegular
        }
        val statusLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 22f
            typeface = monoBold
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }

        val storeDisplayName = store.storeName.ifBlank { "KasirKu" }.uppercase(idLocale)
        val storeNameLines = wrapMultilineText(storeDisplayName, storeTitlePaint, contentWidth)
        val addressLines = if (store.address.isNotBlank()) {
            wrapMultilineText(store.address, centeredHeaderPaint, contentWidth)
        } else emptyList()
        val phoneLines = if (store.phone.isNotBlank()) {
            wrapMultilineText("Telp: ${store.phone}", centeredHeaderPaint, contentWidth)
        } else emptyList()

        val txStatus = TransactionStatus.fromCode(tx.status)
        val isWholesale = tx.saleMode == SaleMode.WHOLESALE.code
        val perItemDiscounts = tx.resolvePerItemDiscounts()
        val itemWrappedLines = tx.items.mapIndexed { idx, item ->
            Triple(
                wrapMultilineText(item.name, boldLeftPaint, contentWidth),
                item,
                perItemDiscounts.getOrElse(idx) { 0L },
            )
        }
        val noteLines = if (tx.note.isNotBlank()) {
            wrapMultilineText("Catatan: ${tx.note}", mutedLeftPaint, contentWidth)
        } else emptyList()

        val footerRaw = store.receiptFooter.ifBlank { "Terima kasih telah berbelanja!" }
        val footerLines = wrapMultilineText(footerRaw, centeredFooterPaint, contentWidth)

        // First pass: measure exact receipt height matching ReceiptDialog spacing
        var yMeasure = TOP_PADDING
        yMeasure += storeNameLines.size * 34f
        yMeasure += addressLines.size * 30f
        yMeasure += phoneLines.size * 30f
        yMeasure += 34f // divider 1 + vertical spacing

        yMeasure += 32f // No:
        yMeasure += 32f // Tgl:
        if (isWholesale) yMeasure += 32f
        if (txStatus == TransactionStatus.UNPAID || txStatus == TransactionStatus.VOID) yMeasure += 32f
        if (tx.customerName.isNotBlank()) yMeasure += 32f
        yMeasure += 32f // divider 2 + spacing

        itemWrappedLines.forEach { (nameLines, _, itemDisc) ->
            yMeasure += nameLines.size * 30f
            yMeasure += 32f // qty x Rp ... + subtotal
            if (itemDisc > 0L) yMeasure += 32f // Diskon -Rp ... + itemNet
            yMeasure += 10f
        }
        yMeasure += 30f // divider 3 + spacing

        if (tx.taxAmount > 0L) {
            yMeasure += 32f // Subtotal
            yMeasure += 32f // Pajak/PPN
            yMeasure += 8f
        }
        yMeasure += 34f // TOTAL
        yMeasure += 32f // Metode
        if (tx.paymentMethod == PaymentMethod.CASH.code) {
            yMeasure += 32f // Tunai
            yMeasure += 32f // Kembali
        }
        if (noteLines.isNotEmpty()) {
            yMeasure += 12f + noteLines.size * 30f
        }

        yMeasure += 24f
        yMeasure += footerLines.size * 30f
        yMeasure += 28f // bottom paper pad before serrated cut

        val paperBottomY = yMeasure
        val totalHeight = (paperBottomY + SERRATED_HEIGHT + BOTTOM_BACKDROP_PAD).toInt().coerceAtLeast(360)
        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Subtle neutral backdrop behind the serrated cut edge so the teeth show cleanly in dark/light chat apps
        canvas.drawColor(outerBackdrop)
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paperBg }
        canvas.drawRect(0f, 0f, IMAGE_WIDTH.toFloat(), paperBottomY, paperPaint)

        // Draw 22 serrated teeth matching ReceiptDialog
        val teeth = 22
        val step = IMAGE_WIDTH.toFloat() / teeth
        val teethPath = Path().apply {
            moveTo(0f, paperBottomY)
            for (i in 0 until teeth) {
                lineTo(i * step + step / 2f, paperBottomY + SERRATED_HEIGHT)
                lineTo((i + 1) * step, paperBottomY)
            }
            close()
        }
        canvas.drawPath(teethPath, paperPaint)

        var y = TOP_PADDING + 22f

        // Store Header
        storeNameLines.forEach { line ->
            canvas.drawText(line, centerX, y, storeTitlePaint)
            y += 34f
        }
        addressLines.forEach { line ->
            canvas.drawText(line, centerX, y, centeredHeaderPaint)
            y += 30f
        }
        phoneLines.forEach { line ->
            canvas.drawText(line, centerX, y, centeredHeaderPaint)
            y += 30f
        }

        fun drawDivider(): Float {
            val lineY = y - 10f
            canvas.drawLine(contentLeft, lineY, contentRight, lineY, dividerPaint)
            return lineY + 30f
        }

        y += 8f
        y = drawDivider()

        // Metadata matching ReceiptDialog exact wording
        canvas.drawText("No: ${tx.receiptNumber}", contentLeft, y, bodyLeftPaint)
        y += 32f
        canvas.drawText("Tgl: ${formatTimestamp(tx.createdAt)}", contentLeft, y, bodyLeftPaint)
        y += 32f

        if (isWholesale) {
            canvas.drawText("Mode: GROSIR", contentLeft, y, boldLeftPaint)
            y += 32f
        }
        if (txStatus == TransactionStatus.UNPAID) {
            statusLeftPaint.color = amber
            canvas.drawText("Status: BELUM DIBAYAR", contentLeft, y, statusLeftPaint)
            y += 32f
        } else if (txStatus == TransactionStatus.VOID) {
            statusLeftPaint.color = crimson
            canvas.drawText("Status: DIBATALKAN (VOID)", contentLeft, y, statusLeftPaint)
            y += 32f
        }
        if (tx.customerName.isNotBlank()) {
            canvas.drawText("Plg: ${tx.customerName}", contentLeft, y, bodyLeftPaint)
            y += 32f
        }

        y = drawDivider()

        // Items matching ReceiptDialog exact wording & formatting
        itemWrappedLines.forEach { (nameLines, item, itemDisc) ->
            nameLines.forEach { nameLine ->
                canvas.drawText(nameLine, contentLeft, y, boldLeftPaint)
                y += 30f
            }
            canvas.drawText(
                "  ${item.quantity} x ${formatRupiah(item.unitPrice)}",
                contentLeft,
                y,
                mutedLeftPaint,
            )
            canvas.drawText(
                formatRupiah(item.subtotal),
                contentRight,
                y,
                bodyRightPaint,
            )
            y += 32f
            if (itemDisc > 0L) {
                val netItemTotal = (item.subtotal - itemDisc).coerceAtLeast(0L)
                val discPaint = Paint(bodyLeftPaint).apply { color = amber }
                canvas.drawText(
                    "  Diskon -${formatRupiah(itemDisc)}",
                    contentLeft,
                    y,
                    discPaint,
                )
                canvas.drawText(
                    formatRupiah(netItemTotal),
                    contentRight,
                    y,
                    boldRightPaint,
                )
                y += 32f
            }
            y += 10f
        }

        y = drawDivider()

        // Totals matching ReceiptDialog exact wording
        if (tx.taxAmount > 0L) {
            val afterDisc = (tx.subtotal - tx.discountAmount).coerceAtLeast(0L)
            canvas.drawText("Subtotal", contentLeft, y, bodyLeftPaint)
            canvas.drawText(formatRupiah(afterDisc), contentRight, y, bodyRightPaint)
            y += 32f
            canvas.drawText("Pajak/PPN", contentLeft, y, bodyLeftPaint)
            canvas.drawText(formatRupiah(tx.taxAmount), contentRight, y, bodyRightPaint)
            y += 40f
        }

        canvas.drawText("TOTAL", contentLeft, y, boldLeftPaint)
        canvas.drawText(formatRupiah(tx.totalAmount), contentRight, y, boldRightPaint)
        y += 34f

        canvas.drawText("Metode", contentLeft, y, bodyLeftPaint)
        canvas.drawText(PaymentMethod.fromCode(tx.paymentMethod).label, contentRight, y, bodyRightPaint)
        y += 32f

        if (tx.paymentMethod == PaymentMethod.CASH.code) {
            canvas.drawText("Tunai", contentLeft, y, bodyLeftPaint)
            canvas.drawText(formatRupiah(tx.cashReceived), contentRight, y, bodyRightPaint)
            y += 32f
            canvas.drawText("Kembali", contentLeft, y, bodyLeftPaint)
            canvas.drawText(formatRupiah(tx.changeAmount), contentRight, y, bodyRightPaint)
            y += 32f
        }

        if (noteLines.isNotEmpty()) {
            y += 8f
            noteLines.forEach { line ->
                canvas.drawText(line, contentLeft, y, mutedLeftPaint)
                y += 30f
            }
        }

        y += 18f

        // Centered footer
        footerLines.forEach { line ->
            canvas.drawText(line, centerX, y, centeredFooterPaint)
            y += 30f
        }

        return bitmap
    }

    internal fun wrapMultilineText(
        text: String,
        paint: Paint,
        maxWidth: Float,
    ): List<String> {
        if (text.isBlank()) return emptyList()
        val result = mutableListOf<String>()
        text.lines().forEach { paragraph ->
            val clean = paragraph.trim()
            if (clean.isNotEmpty()) {
                result.addAll(wrapPaintLines(clean, paint, maxWidth))
            }
        }
        return result
    }

    internal fun wrapPaintLines(
        text: String,
        paint: Paint,
        maxWidth: Float,
    ): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current = StringBuilder()
                }
                if (paint.measureText(word) <= maxWidth) {
                    current.append(word)
                } else {
                    var part = StringBuilder()
                    for (ch in word) {
                        val next = part.toString() + ch
                        if (paint.measureText(next) <= maxWidth) {
                            part.append(ch)
                        } else {
                            if (part.isNotEmpty()) lines.add(part.toString())
                            part = StringBuilder(ch.toString())
                        }
                    }
                    current = part
                }
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
