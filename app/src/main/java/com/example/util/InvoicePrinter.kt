package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.example.data.model.PaymentMethod
import com.example.data.model.PosTransaction
import com.example.data.model.SaleMode
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionStatus
import com.example.data.model.resolvePerItemDiscounts
import java.io.FileOutputStream
import java.io.IOException

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun printTransactionInvoice(
    context: Context,
    transaction: PosTransaction,
    store: StoreProfile,
): Boolean {
    val hostActivity = context.findActivity() ?: return false
    val printManager = hostActivity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
    val jobName = "Invoice_${transaction.receiptNumber}"
    val adapter = InvoicePrintAdapter(hostActivity, transaction, store)
    val attributes = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .build()
    printManager.print(jobName, adapter, attributes)
    return true
}

fun printFinancialReport(
    context: Context,
    summary: FinancialReportSummary,
    store: StoreProfile,
): Boolean {
    val hostActivity = context.findActivity() ?: return false
    val printManager = hostActivity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
    val jobName = "Laporan_${summary.period.label}_KasirKu"
    val adapter = FinancialReportPrintAdapter(hostActivity, summary, store)
    val attributes = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .build()
    printManager.print(jobName, adapter, attributes)
    return true
}

private class InvoicePrintAdapter(
    private val context: Context,
    private val tx: PosTransaction,
    private val store: StoreProfile,
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null
    private var totalPages = 1
    private val itemsPerFirstPage = 16
    private val itemsPerFollowingPage = 26

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }

        val itemCount = tx.items.size
        totalPages = if (itemCount <= itemsPerFirstPage) {
            1
        } else {
            1 + ((itemCount - itemsPerFirstPage + itemsPerFollowingPage - 1) / itemsPerFollowingPage)
        }

        val info = PrintDocumentInfo.Builder("Invoice_${tx.receiptNumber}.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(totalPages)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val doc = pdfDocument ?: run {
            callback.onWriteFailed("Dokumen cetak tidak tersedia")
            return
        }

        try {
            var itemIndex = 0
            for (pageIndex in 0 until totalPages) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    doc.close()
                    pdfDocument = null
                    return
                }
                val page = doc.startPage(pageIndex)
                val limit = if (pageIndex == 0) itemsPerFirstPage else itemsPerFollowingPage
                val endIndex = minOf(itemIndex + limit, tx.items.size)
                val pageItems = tx.items.subList(itemIndex, endIndex)
                val isFirstPage = pageIndex == 0
                val isLastPage = pageIndex == totalPages - 1

                drawInvoicePage(
                    page = page,
                    pageNumber = pageIndex + 1,
                    totalPages = totalPages,
                    startIndex = itemIndex,
                    pageItems = pageItems,
                    isFirstPage = isFirstPage,
                    isLastPage = isLastPage,
                )

                doc.finishPage(page)
                itemIndex = endIndex
            }

            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message ?: "Gagal menulis PDF invoice")
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun drawInvoicePage(
        page: PdfDocument.Page,
        pageNumber: Int,
        totalPages: Int,
        startIndex: Int,
        pageItems: List<com.example.data.model.TransactionItem>,
        isFirstPage: Boolean,
        isLastPage: Boolean,
    ) {
        val canvas: Canvas = page.canvas
        val pageWidth = page.info.pageWidth.toFloat()
        val pageHeight = page.info.pageHeight.toFloat()
        val margin = 36f
        val contentRight = pageWidth - margin

        val emerald = Color.rgb(10, 106, 78)
        val ink = Color.rgb(24, 28, 26)
        val muted = Color.rgb(90, 99, 94)
        val lineGray = Color.rgb(214, 212, 205)
        val softFill = Color.rgb(244, 247, 245)
        val crimson = Color.rgb(186, 26, 26)

        val accentPaint = Paint().apply { color = emerald }
        val softBgPaint = Paint().apply { color = softFill }
        val borderPaint = Paint().apply {
            color = lineGray
            strokeWidth = 1f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val invoiceBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emerald
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 9f
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
            textAlign = Paint.Align.RIGHT
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        // Top accent bar
        canvas.drawRect(0f, 0f, pageWidth, 8f, accentPaint)

        var y = 38f
        if (isFirstPage) {
            canvas.drawText(store.storeName.ifBlank { "KasirKu" }.uppercase(), margin, y, titlePaint)
            canvas.drawText("INVOICE", contentRight, y, invoiceBadgePaint)
            y += 15f
            if (store.address.isNotBlank()) {
                canvas.drawText(store.address, margin, y, mutedPaint)
                y += 12f
            }
            if (store.phone.isNotBlank()) {
                canvas.drawText("Telp: ${store.phone}", margin, y, mutedPaint)
                y += 12f
            }

            val txStatus = TransactionStatus.fromCode(tx.status)
            if (txStatus == TransactionStatus.VOID || txStatus == TransactionStatus.UNPAID) {
                val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (txStatus == TransactionStatus.VOID) crimson else Color.rgb(180, 83, 9)
                    textSize = 11f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.RIGHT
                }
                val label = if (txStatus == TransactionStatus.VOID) {
                    "STATUS: DIBATALKAN (VOID)"
                } else {
                    "STATUS: BELUM DIBAYAR"
                }
                canvas.drawText(label, contentRight, 54f, statusPaint)
            }

            y += 8f
            val boxTop = y
            val boxHeight = 56f
            canvas.drawRect(margin, boxTop, contentRight, boxTop + boxHeight, softBgPaint)

            val metaY1 = boxTop + 17f
            val metaY2 = boxTop + 32f
            val metaY3 = boxTop + 47f

            canvas.drawText("No. Invoice : ${tx.receiptNumber}", margin + 10f, metaY1, boldPaint)
            canvas.drawText("Tanggal     : ${formatTimestamp(tx.createdAt)}", margin + 10f, metaY2, bodyPaint)
            canvas.drawText(
                "Mode        : ${SaleMode.fromCode(tx.saleMode).label}",
                margin + 10f,
                metaY3,
                bodyPaint,
            )

            val col2X = pageWidth * 0.55f
            val customer = tx.customerName.ifBlank { "Pelanggan Umum" }
            canvas.drawText("Kepada      : $customer", col2X, metaY1, bodyPaint)
            canvas.drawText(
                "Pembayaran  : ${PaymentMethod.fromCode(tx.paymentMethod).label}",
                col2X,
                metaY2,
                bodyPaint,
            )
            canvas.drawText("Jumlah Item : ${tx.itemCount} item", col2X, metaY3, bodyPaint)

            y = boxTop + boxHeight + 18f
        } else {
            canvas.drawText("INVOICE ${tx.receiptNumber} (Lanjutan)", margin, y, boldPaint)
            y += 18f
        }

        // Table Header
        val colNoX = margin + 6f
        val colNameX = margin + 32f
        val colQtyRightX = pageWidth * 0.62f
        val colPriceRightX = pageWidth * 0.80f
        val colSubtotalRightX = contentRight - 6f

        canvas.drawRect(margin, y, contentRight, y + 22f, accentPaint)
        val headerTextPaint = Paint(boldPaint).apply { color = Color.WHITE }
        val headerRightPaint = Paint(headerTextPaint).apply { textAlign = Paint.Align.RIGHT }
        val headerTextY = y + 15f
        canvas.drawText("No", colNoX, headerTextY, headerTextPaint)
        canvas.drawText("Nama Produk / Item", colNameX, headerTextY, headerTextPaint)
        canvas.drawText("Qty", colQtyRightX, headerTextY, headerRightPaint)
        canvas.drawText("Harga", colPriceRightX, headerTextY, headerRightPaint)
        canvas.drawText("Subtotal", colSubtotalRightX, headerTextY, headerRightPaint)
        y += 24f

        val perItemDiscounts = tx.resolvePerItemDiscounts()
        pageItems.forEachIndexed { idx, item ->
            val globalIndex = startIndex + idx
            val rowNum = globalIndex + 1
            val itemDisc = perItemDiscounts.getOrElse(globalIndex) { 0L }
            val itemNet = (item.subtotal - itemDisc).coerceAtLeast(0L)
            val rowH = if (itemDisc > 0L) 30f else 20f
            if (idx % 2 == 1) {
                canvas.drawRect(margin, y, contentRight, y + rowH, softBgPaint)
            }
            val rowY = y + 14f
            canvas.drawText(rowNum.toString(), colNoX, rowY, bodyPaint)
            canvas.drawText(truncateText(item.name, 40), colNameX, rowY, bodyPaint)
            canvas.drawText(item.quantity.toString(), colQtyRightX, rowY, rightPaint)
            canvas.drawText(formatRupiah(item.unitPrice), colPriceRightX, rowY, rightPaint)
            canvas.drawText(formatRupiah(itemNet), colSubtotalRightX, rowY, rightPaint)
            if (itemDisc > 0L) {
                val discNotePaint = Paint(mutedPaint).apply { color = Color.rgb(180, 83, 9) }
                canvas.drawText("Diskon: -${formatRupiah(itemDisc)}", colNameX, y + 25f, discNotePaint)
            }
            y += rowH
            canvas.drawLine(margin, y, contentRight, y, borderPaint)
        }

        if (isLastPage) {
            y += 16f
            val summaryLabelX = pageWidth * 0.58f
            if (tx.taxAmount > 0L) {
                val afterDisc = (tx.subtotal - tx.discountAmount).coerceAtLeast(0L)
                canvas.drawText("Subtotal", summaryLabelX, y, bodyPaint)
                canvas.drawText(formatRupiah(afterDisc), colSubtotalRightX, y, rightPaint)
                y += 15f
                canvas.drawText("Pajak / PPN", summaryLabelX, y, bodyPaint)
                canvas.drawText(formatRupiah(tx.taxAmount), colSubtotalRightX, y, rightPaint)
                y += 15f
            }

            canvas.drawLine(summaryLabelX, y - 4f, contentRight, y - 4f, borderPaint)
            y += 10f
            val totalLabelPaint = Paint(boldPaint).apply {
                textSize = 12f
                color = emerald
            }
            val totalValPaint = Paint(rightBoldPaint).apply {
                textSize = 12f
                color = emerald
            }
            canvas.drawText("TOTAL TAGIHAN", summaryLabelX, y, totalLabelPaint)
            canvas.drawText(formatRupiah(tx.totalAmount), colSubtotalRightX, y, totalValPaint)
            y += 18f

            if (tx.paymentMethod == PaymentMethod.CASH.code) {
                canvas.drawText("Tunai Dibayar", summaryLabelX, y, mutedPaint)
                canvas.drawText(formatRupiah(tx.cashReceived), colSubtotalRightX, y, rightPaint)
                y += 14f
                canvas.drawText("Kembalian", summaryLabelX, y, mutedPaint)
                canvas.drawText(formatRupiah(tx.changeAmount), colSubtotalRightX, y, rightPaint)
                y += 16f
            }

            if (tx.note.isNotBlank()) {
                canvas.drawText("Catatan: ${truncateText(tx.note, 75)}", margin, y, mutedPaint)
                y += 16f
            }

            y += 12f
            canvas.drawLine(margin, y, contentRight, y, borderPaint)
            y += 16f
            val footerPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText(
                store.receiptFooter.ifBlank { "Terima kasih telah berbelanja!" },
                pageWidth / 2f,
                y,
                footerPaint,
            )
        }

        // Page footer
        val pageFootPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Halaman $pageNumber dari $totalPages • KasirKu POS", contentRight, pageHeight - 20f, pageFootPaint)
    }

    private fun truncateText(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
}

private class FinancialReportPrintAdapter(
    private val context: Context,
    private val summary: FinancialReportSummary,
    private val store: StoreProfile,
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("Laporan_${summary.period.label}.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val doc = pdfDocument ?: run {
            callback.onWriteFailed("Dokumen laporan tidak tersedia")
            return
        }

        try {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                doc.close()
                pdfDocument = null
                return
            }

            val page = doc.startPage(0)
            drawReportPage(page)
            doc.finishPage(page)

            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message ?: "Gagal menulis PDF laporan")
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun drawReportPage(page: PdfDocument.Page) {
        val canvas = page.canvas
        val pageWidth = page.info.pageWidth.toFloat()
        val pageHeight = page.info.pageHeight.toFloat()
        val margin = 36f
        val contentRight = pageWidth - margin

        val emerald = Color.rgb(10, 106, 78)
        val ink = Color.rgb(24, 28, 26)
        val muted = Color.rgb(90, 99, 94)
        val softFill = Color.rgb(244, 247, 245)
        val lineGray = Color.rgb(214, 212, 205)

        val accentPaint = Paint().apply { color = emerald }
        val softBgPaint = Paint().apply { color = softFill }
        val borderPaint = Paint().apply { color = lineGray; strokeWidth = 1f }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emerald
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emerald
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 10f
            textAlign = Paint.Align.RIGHT
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 9f
        }

        canvas.drawRect(0f, 0f, pageWidth, 8f, accentPaint)

        var y = 38f
        canvas.drawText(store.storeName.ifBlank { "KasirKu" }.uppercase(), margin, y, titlePaint)
        y += 16f
        canvas.drawText("LAPORAN KEUANGAN ${summary.period.label.uppercase()}", margin, y, subtitlePaint)
        y += 14f
        canvas.drawText("Periode: ${summary.periodTitle}", margin, y, mutedPaint)
        y += 18f

        // Ringkasan Utama (Omzet, Laba Kotor, Laba Bersih)
        canvas.drawRect(margin, y, contentRight, y + 66f, softBgPaint)
        val colWidth = (contentRight - margin) / 3f
        val bigNumPaint = Paint(titlePaint).apply { color = emerald; textSize = 15f }
        canvas.drawText("Omzet Bersih", margin + 12f, y + 20f, mutedPaint)
        canvas.drawText(formatRupiah(summary.netRevenue), margin + 12f, y + 40f, bigNumPaint)
        canvas.drawText("Laba Kotor", margin + colWidth + 8f, y + 20f, mutedPaint)
        canvas.drawText(formatRupiah(summary.grossProfit), margin + colWidth + 8f, y + 40f, bigNumPaint)
        val netProfitPaint = Paint(bigNumPaint).apply {
            color = if (summary.netProfit >= 0L) emerald else Color.rgb(186, 26, 26)
        }
        canvas.drawText("Laba Bersih", margin + colWidth * 2f + 8f, y + 20f, mutedPaint)
        canvas.drawText(formatRupiah(summary.netProfit), margin + colWidth * 2f + 8f, y + 40f, netProfitPaint)
        canvas.drawText(
            "${summary.completedCount} transaksi sukses • ${summary.totalItemsSold} item terjual • ${summary.expenseCount} pengeluaran",
            margin + 12f,
            y + 56f,
            mutedPaint,
        )
        y += 80f

        fun drawRow(label: String, value: String, bold: Boolean = false) {
            if (y > pageHeight - 36f) return
            canvas.drawText(label, margin, y, if (bold) boldPaint else bodyPaint)
            canvas.drawText(
                value,
                contentRight,
                y,
                if (bold) Paint(rightPaint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) } else rightPaint
            )
            y += 15f
        }

        canvas.drawText("RINGKASAN PENJUALAN & LABA RUGI", margin, y, sectionPaint)
        y += 15f
        drawRow("Penjualan Kotor (Subtotal)", formatRupiah(summary.grossSales))
        drawRow("Total Diskon", "-${formatRupiah(summary.totalDiscount)}")
        drawRow("Total Pajak / PPN", formatRupiah(summary.totalTax))
        drawRow("Omzet Bersih", formatRupiah(summary.netRevenue), bold = true)
        drawRow("Modal Produk Terjual (HPP)", formatRupiah(summary.totalCostOfGoods))
        drawRow("Laba Kotor", formatRupiah(summary.grossProfit), bold = true)
        drawRow("Total Pengeluaran (${summary.expenseCount}x)", "-${formatRupiah(summary.totalExpenses)}")
        drawRow("Laba Bersih", formatRupiah(summary.netProfit), bold = true)
        drawRow("Rata-rata per Transaksi", formatRupiah(summary.averageOrderValue))
        drawRow("Belum Dibayar (Piutang)", "${summary.unpaidCount}x (${formatRupiah(summary.unpaidAmount)})")
        drawRow("Transaksi Dibatalkan (VOID)", "${summary.voidCount}x (${formatRupiah(summary.voidAmount)})")

        y += 5f
        canvas.drawLine(margin, y, contentRight, y, borderPaint)
        y += 16f

        canvas.drawText("RINCIAN METODE PEMBAYARAN", margin, y, sectionPaint)
        y += 15f
        drawRow("Tunai (${summary.cashCount}x)", formatRupiah(summary.cashRevenue))
        drawRow("QRIS (${summary.qrisCount}x)", formatRupiah(summary.qrisRevenue))
        drawRow("Transfer (${summary.transferCount}x)", formatRupiah(summary.transferRevenue))

        y += 5f
        canvas.drawLine(margin, y, contentRight, y, borderPaint)
        y += 16f

        canvas.drawText("ECERAN VS GROSIR", margin, y, sectionPaint)
        y += 15f
        drawRow("Penjualan Eceran (${summary.retailCount}x)", formatRupiah(summary.retailRevenue))
        drawRow("Penjualan Grosir (${summary.wholesaleCount}x)", formatRupiah(summary.wholesaleRevenue))

        if (summary.buckets.isNotEmpty() && y < pageHeight - 70f) {
            y += 5f
            canvas.drawLine(margin, y, contentRight, y, borderPaint)
            y += 16f
            canvas.drawText("RINCIAN PER SUB-PERIODE", margin, y, sectionPaint)
            y += 15f
            summary.buckets.forEach { bucket ->
                val cleanLabel = bucket.label.replace("\n", " ")
                drawRow("$cleanLabel (${bucket.transactionCount}x)", formatRupiah(bucket.revenue))
            }
        }

        if (summary.topProducts.isNotEmpty() && y < pageHeight - 60f) {
            y += 5f
            canvas.drawLine(margin, y, contentRight, y, borderPaint)
            y += 16f
            canvas.drawText("PRODUK TERLARIS", margin, y, sectionPaint)
            y += 15f
            summary.topProducts.forEachIndexed { idx, stat ->
                if (y < pageHeight - 36f) {
                    drawRow("${idx + 1}. ${stat.name} (${stat.quantity} terjual)", formatRupiah(stat.revenue))
                }
            }
        }

        val footPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Dicetak dari KasirKu POS", contentRight, pageHeight - 20f, footPaint)
    }
}
