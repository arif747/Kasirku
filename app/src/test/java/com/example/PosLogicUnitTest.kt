package com.example

import android.graphics.Bitmap
import com.example.data.ai.FirebaseResiScannerService
import com.example.data.ai.ResiScanner
import com.example.data.ai.ScannedResiItem
import com.example.data.ai.ScannedResiResult
import com.example.data.ai.ShopeeResiParser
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
import com.example.data.model.UiState
import com.example.data.model.resolvePerItemDiscounts
import com.example.data.repository.PosDataSource
import com.example.printer.EscPosFormatter
import com.example.printer.ThermalPaperWidth
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemePalette
import com.example.ui.viewmodel.KasirViewModel
import com.example.util.CategoryPresetStore
import com.example.util.FinancialReportCalculator
import com.example.util.PosBackupBundle
import com.example.util.PosBackupCodec
import com.example.util.ReportPeriod
import com.example.util.RestoreMode
import com.example.util.RestoreResult
import com.example.util.buildShareableReceiptText
import com.example.util.formatNumberId
import com.example.util.formatRupiah
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class PosLogicUnitTest {

    @Test
    fun `formatRupiah formats Indonesian currency accurately`() {
        assertEquals("Rp 0", formatRupiah(0L))
        assertEquals("Rp 18.000", formatRupiah(18_000L))
        assertEquals("Rp 1.250.000", formatRupiah(1_250_000L))
        assertEquals("-Rp 5.000", formatRupiah(-5_000L))
        assertEquals("1.088.000", formatNumberId(1_088_000L))
    }

    @Test
    fun `enum fallbacks handle unknown schema values safely`() {
        assertEquals(PaymentMethod.CASH, PaymentMethod.fromCode("UNKNOWN"))
        assertEquals(PaymentMethod.QRIS, PaymentMethod.fromCode("QRIS"))
        assertEquals(PaymentMethod.UNPAID, PaymentMethod.fromCode("UNPAID"))
        assertEquals(TransactionStatus.COMPLETED, TransactionStatus.fromCode("LEGACY"))
        assertEquals(TransactionStatus.UNPAID, TransactionStatus.fromCode("UNPAID"))
        assertEquals(TransactionStatus.VOID, TransactionStatus.fromCode("VOID"))
        assertEquals(SaleMode.RETAIL, SaleMode.fromCode("UNKNOWN"))
        assertEquals(SaleMode.WHOLESALE, SaleMode.fromCode("WHOLESALE"))
        assertEquals(AppThemePalette.EMERALD, AppThemePalette.fromCode(null))
        assertEquals(AppThemePalette.OCEAN, AppThemePalette.fromCode("OCEAN"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromCode(null))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode("DARK"))
    }

    @Test
    fun `CartItem automatically applies wholesale price and savings at min qty or when forced`() {
        val product = Product(
            id = "p1",
            name = "Minyak Goreng 1L",
            price = 20_000L,
            wholesalePrice = 17_500L,
            wholesaleMinQty = 6L,
            wholesaleUnit = "dus",
        )
        assertTrue(product.hasWholesalePricing)

        val retailCartItem = CartItem(
            productId = product.id,
            name = product.name,
            retailPrice = product.price,
            wholesalePrice = product.wholesalePrice,
            wholesaleMinQty = product.wholesaleMinQty,
            wholesaleUnit = product.wholesaleUnit,
            forceWholesale = false,
            quantity = 3L,
            unit = "pcs",
            trackStock = true,
            availableStock = 50L,
        )
        assertFalse(retailCartItem.wholesaleActive)
        assertEquals(20_000L, retailCartItem.unitPrice)
        assertEquals(60_000L, retailCartItem.subtotal)
        assertEquals(0L, retailCartItem.savingsAmount)

        val autoWholesaleItem = retailCartItem.copy(quantity = 6L)
        assertTrue(autoWholesaleItem.wholesaleActive)
        assertEquals(17_500L, autoWholesaleItem.unitPrice)
        assertEquals(105_000L, autoWholesaleItem.subtotal)
        assertEquals(15_000L, autoWholesaleItem.savingsAmount)

        val forcedWholesaleItem = retailCartItem.copy(forceWholesale = true, quantity = 2L)
        assertTrue(forcedWholesaleItem.wholesaleActive)
        assertEquals(17_500L, forcedWholesaleItem.unitPrice)
        assertEquals(35_000L, forcedWholesaleItem.subtotal)
        assertEquals(5_000L, forcedWholesaleItem.savingsAmount)
    }

    @Test
    fun `buildShareableReceiptText includes store name, wholesale mode, items, and total`() {
        val store = StoreProfile(
            storeName = "Warung Kopi Kita",
            address = "Jl. Sudirman 10",
            phone = "0811223344",
            receiptFooter = "Matur nuwun!",
        )
        val tx = PosTransaction(
            receiptNumber = "INV-20261117-101",
            saleMode = SaleMode.WHOLESALE.code,
            items = listOf(
                TransactionItem(
                    productId = "p1",
                    name = "Kopi Susu",
                    unitPrice = 18_000L,
                    quantity = 2L,
                    subtotal = 36_000L,
                )
            ),
            itemCount = 2L,
            subtotal = 36_000L,
            totalAmount = 36_000L,
            paymentMethod = "CASH",
            cashReceived = 50_000L,
            changeAmount = 14_000L,
        )
        val text = buildShareableReceiptText(tx, store)
        assertTrue(text.contains("WARUNG KOPI KITA"))
        assertTrue(text.contains("INV-20261117-101"))
        assertTrue(text.contains("Mode  : GROSIR"))
        assertTrue(text.contains("Kopi Susu"))
        assertTrue(text.contains("Rp 36.000"))
        assertTrue(text.contains("Rp 14.000"))
        assertTrue(text.contains("Matur nuwun!"))
    }

    @Test
    fun `FinancialReportCalculator aggregates daily, weekly, and monthly periods accurately`() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        fun tsAt(year: Int, monthZeroBased: Int, day: Int, hour: Int): Timestamp {
            val cal = Calendar.getInstance(tz).apply {
                set(year, monthZeroBased, day, hour, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return Timestamp(Date(cal.timeInMillis))
        }

        // Anchor date: Wednesday, 18 Nov 2026
        val anchorNow = tsAt(2026, Calendar.NOVEMBER, 18, 14).toDate().time

        val txs = listOf(
            // Today (18 Nov 2026) - Completed Cash Retail
            PosTransaction(
                id = "t1",
                receiptNumber = "INV-1",
                saleMode = SaleMode.RETAIL.code,
                items = listOf(TransactionItem("p1", "Kopi Susu", 18_000L, 2L, 36_000L)),
                itemCount = 2L,
                subtotal = 36_000L,
                discountAmount = 1_000L,
                taxAmount = 0L,
                totalAmount = 35_000L,
                paymentMethod = PaymentMethod.CASH.code,
                status = TransactionStatus.COMPLETED.code,
                createdAt = tsAt(2026, Calendar.NOVEMBER, 18, 9),
            ),
            // Today (18 Nov 2026) - VOID should be excluded from revenue
            PosTransaction(
                id = "t_void",
                receiptNumber = "INV-VOID",
                saleMode = SaleMode.RETAIL.code,
                items = listOf(TransactionItem("p1", "Kopi Susu", 18_000L, 1L, 18_000L)),
                itemCount = 1L,
                subtotal = 18_000L,
                totalAmount = 18_000L,
                paymentMethod = PaymentMethod.CASH.code,
                status = TransactionStatus.VOID.code,
                createdAt = tsAt(2026, Calendar.NOVEMBER, 18, 12),
            ),
            // Today (18 Nov 2026) - UNPAID (Kasbon) should be tracked as unpaid, NOT netRevenue
            PosTransaction(
                id = "t_unpaid",
                receiptNumber = "INV-UNPAID",
                saleMode = SaleMode.RETAIL.code,
                items = listOf(TransactionItem("p1", "Kopi Susu", 18_000L, 2L, 36_000L)),
                itemCount = 2L,
                subtotal = 36_000L,
                totalAmount = 36_000L,
                paymentMethod = PaymentMethod.UNPAID.code,
                status = TransactionStatus.UNPAID.code,
                createdAt = tsAt(2026, Calendar.NOVEMBER, 18, 13),
            ),
            // Earlier same week (Monday 16 Nov 2026) - Completed QRIS Wholesale
            PosTransaction(
                id = "t2",
                receiptNumber = "INV-2",
                saleMode = SaleMode.WHOLESALE.code,
                items = listOf(TransactionItem("p2", "Minyak Goreng", 17_000L, 10L, 170_000L)),
                itemCount = 10L,
                subtotal = 170_000L,
                discountAmount = 0L,
                taxAmount = 5_000L,
                totalAmount = 175_000L,
                paymentMethod = PaymentMethod.QRIS.code,
                status = TransactionStatus.COMPLETED.code,
                createdAt = tsAt(2026, Calendar.NOVEMBER, 16, 16),
            ),
            // Earlier same month (04 Nov 2026) - Completed Transfer
            PosTransaction(
                id = "t3",
                receiptNumber = "INV-3",
                saleMode = SaleMode.RETAIL.code,
                items = listOf(TransactionItem("p1", "Kopi Susu", 18_000L, 5L, 90_000L)),
                itemCount = 5L,
                subtotal = 90_000L,
                totalAmount = 90_000L,
                paymentMethod = PaymentMethod.TRANSFER.code,
                status = TransactionStatus.COMPLETED.code,
                createdAt = tsAt(2026, Calendar.NOVEMBER, 4, 11),
            ),
            // Previous month (20 Oct 2026) - Must NOT appear in November reports
            PosTransaction(
                id = "t_oct",
                receiptNumber = "INV-OCT",
                saleMode = SaleMode.RETAIL.code,
                items = listOf(TransactionItem("p1", "Kopi Susu", 18_000L, 1L, 18_000L)),
                itemCount = 1L,
                subtotal = 18_000L,
                totalAmount = 18_000L,
                paymentMethod = PaymentMethod.CASH.code,
                status = TransactionStatus.COMPLETED.code,
                createdAt = tsAt(2026, Calendar.OCTOBER, 20, 10),
            ),
        )

        // Daily (18 Nov)
        val daily = FinancialReportCalculator.buildReport(txs, ReportPeriod.DAILY, 0, anchorNow, tz)
        assertEquals(35_000L, daily.netRevenue)
        assertEquals(1, daily.completedCount)
        assertEquals(1, daily.unpaidCount)
        assertEquals(36_000L, daily.unpaidAmount)
        assertEquals(1, daily.voidCount)
        assertEquals(18_000L, daily.voidAmount)
        assertEquals(1_000L, daily.totalDiscount)
        assertEquals(4, daily.buckets.size)
        assertEquals(35_000L, daily.buckets[0].revenue) // 09:30 -> Pagi

        // Weekly (16–22 Nov)
        val weekly = FinancialReportCalculator.buildReport(txs, ReportPeriod.WEEKLY, 0, anchorNow, tz)
        assertEquals(210_000L, weekly.netRevenue)
        assertEquals(2, weekly.completedCount)
        assertEquals(35_000L, weekly.retailRevenue)
        assertEquals(175_000L, weekly.wholesaleRevenue)
        assertEquals(35_000L, weekly.cashRevenue)
        assertEquals(175_000L, weekly.qrisRevenue)
        assertEquals(7, weekly.buckets.size)
        assertEquals(175_000L, weekly.buckets[0].revenue) // Monday
        assertEquals(35_000L, weekly.buckets[2].revenue)  // Wednesday

        // Monthly (Nov 2026)
        val monthly = FinancialReportCalculator.buildReport(txs, ReportPeriod.MONTHLY, 0, anchorNow, tz)
        assertEquals(300_000L, monthly.netRevenue)
        assertEquals(3, monthly.completedCount)
        assertEquals(5, monthly.buckets.size) // 30 days -> 5 week buckets
        assertEquals("Minyak Goreng", monthly.topProducts.first().name)
        assertEquals(170_000L, monthly.topProducts.first().revenue)
        assertEquals("Kopi Susu", monthly.topProducts[1].name)
        assertEquals(7L, monthly.topProducts[1].quantity)

        // Previous month (Oct 2026)
        val prevMonth = FinancialReportCalculator.buildReport(txs, ReportPeriod.MONTHLY, -1, anchorNow, tz)
        assertEquals(18_000L, prevMonth.netRevenue)
        assertEquals(1, prevMonth.completedCount)
    }

    @Test
    fun `parseScannedResiJson extracts multi-item receipt accurately`() {
        val rawJson = """
            {
              "receiptNumber": "TRX-889911",
              "customerName": "Budi Santoso",
              "saleMode": "WHOLESALE",
              "items": [
                {"name": "Minyak Goreng 1L", "unitPrice": 17500, "quantity": 6},
                {"name": "Gula Pasir 1kg", "unitPrice": 15000, "quantity": 2}
              ],
              "discountAmount": 5000,
              "taxAmount": 2500,
              "totalAmount": 132500,
              "paymentMethod": "QRIS",
              "cashReceived": 132500,
              "note": "Order toko cabang"
            }
        """.trimIndent()

        val parsed = FirebaseResiScannerService.parseScannedResiJson(rawJson)
        assertEquals("TRX-889911", parsed.receiptNumber)
        assertEquals("Budi Santoso", parsed.customerName)
        assertEquals(SaleMode.WHOLESALE, parsed.saleMode)
        assertEquals(PaymentMethod.QRIS, parsed.paymentMethod)
        assertEquals(2, parsed.items.size)
        assertEquals(135_000L, parsed.subtotal)
        assertEquals(132_500L, parsed.totalAmount)
    }

    @Test
    fun `parseScannedResiJson handles shipping label with single total and COD unpaid status`() {
        val rawJson = """
            {
              "receiptNumber": "JP9876543210",
              "customerName": "Siti Aminah",
              "saleMode": "RETAIL",
              "items": [],
              "discountAmount": 0,
              "taxAmount": 0,
              "totalAmount": 85000,
              "paymentMethod": "UNPAID",
              "cashReceived": 0,
              "note": "J&T Express COD"
            }
        """.trimIndent()

        val parsed = FirebaseResiScannerService.parseScannedResiJson(rawJson)
        assertEquals("JP9876543210", parsed.receiptNumber)
        assertEquals("Siti Aminah", parsed.customerName)
        assertEquals(PaymentMethod.UNPAID, parsed.paymentMethod)
        assertEquals(1, parsed.items.size)
        assertEquals("J&T Express COD", parsed.items.first().name)
        assertEquals(85_000L, parsed.totalAmount)
    }

    @Test
    fun `parseScannedResiJson strips No Resi prefix and extracts Shopee SPXID fallback from note`() {
        val withPrefixJson = """
            {
              "receiptNumber": "No. Resi: SPXID049876543210",
              "customerName": "Andi",
              "saleMode": "RETAIL",
              "items": [{"name": "Kaos Polos", "unitPrice": 0, "quantity": 1}],
              "discountAmount": 0,
              "taxAmount": 0,
              "totalAmount": 0,
              "paymentMethod": "CASH",
              "cashReceived": 0,
              "note": "SPX Express No. Pesanan 261122ABC"
            }
        """.trimIndent()
        val parsedPrefix = FirebaseResiScannerService.parseScannedResiJson(withPrefixJson)
        assertEquals("SPXID049876543210", parsedPrefix.receiptNumber)

        val fallbackJson = """
            {
              "receiptNumber": "",
              "customerName": "Rina",
              "saleMode": "RETAIL",
              "items": [],
              "discountAmount": 0,
              "taxAmount": 0,
              "totalAmount": 0,
              "paymentMethod": "CASH",
              "cashReceived": 0,
              "note": "Shopee Express SPXID051122334455"
            }
        """.trimIndent()
        val parsedFallback = FirebaseResiScannerService.parseScannedResiJson(fallbackJson)
        assertEquals("SPXID051122334455", parsedFallback.receiptNumber)
        assertEquals(1, parsedFallback.items.size)
    }

    @Test
    fun `ThermalPaperWidth defaults to MM_58 and resolves MM_80`() {
        assertEquals(ThermalPaperWidth.MM_58, ThermalPaperWidth.fromCode(null))
        assertEquals(ThermalPaperWidth.MM_58, ThermalPaperWidth.fromCode("UNKNOWN"))
        assertEquals(32, ThermalPaperWidth.MM_58.charColumns)
        assertEquals(ThermalPaperWidth.MM_80, ThermalPaperWidth.fromCode("80MM"))
        assertEquals(48, ThermalPaperWidth.MM_80.charColumns)
    }

    @Test
    fun `EscPosFormatter formats lines, test print, and thermal receipt with optional auto-cut`() {
        val aligned = EscPosFormatter.leftRightLine("TOTAL", "Rp 50.000", 32)
        assertEquals(32, aligned.length)
        assertTrue(aligned.startsWith("TOTAL"))
        assertTrue(aligned.endsWith("Rp 50.000"))

        val wrapped = EscPosFormatter.wrapText("Minyak Goreng Kemasan Pouch 1 Liter", 16)
        assertTrue(wrapped.all { it.length <= 16 })
        assertTrue(wrapped.size >= 3)

        val testBytes = EscPosFormatter.buildTestPrintBytes(
            storeName = "Toko Berkah",
            printerName = "RPP02N",
            paperWidth = ThermalPaperWidth.MM_58,
            autoCut = false,
        )
        assertEquals(0x1B.toByte(), testBytes[0])
        assertEquals(0x40.toByte(), testBytes[1])
        val testText = String(testBytes, Charsets.UTF_8)
        assertTrue(testText.contains("TOKO BERKAH"))
        assertTrue(testText.contains("TES CETAK PRINTER TERMAL"))
        assertTrue(testText.contains("RPP02N"))

        val store = StoreProfile(
            storeName = "Toko Berkah",
            address = "Jl. Merdeka No. 5",
            phone = "08123456789",
            receiptFooter = "Terima kasih!",
        )
        val tx = PosTransaction(
            receiptNumber = "INV-20261122-001",
            saleMode = SaleMode.WHOLESALE.code,
            customerName = "Budi",
            items = listOf(
                TransactionItem("p1", "Beras Premium 5kg", 65_000L, 2L, 130_000L)
            ),
            itemCount = 2L,
            subtotal = 130_000L,
            discountAmount = 5_000L,
            taxAmount = 0L,
            totalAmount = 125_000L,
            paymentMethod = PaymentMethod.CASH.code,
            cashReceived = 150_000L,
            changeAmount = 25_000L,
            status = TransactionStatus.COMPLETED.code,
        )

        val noCutBytes = EscPosFormatter.buildReceiptBytes(tx, store, ThermalPaperWidth.MM_80, autoCut = false)
        val cutBytes = EscPosFormatter.buildReceiptBytes(tx, store, ThermalPaperWidth.MM_80, autoCut = true)
        assertEquals(noCutBytes.size + 4, cutBytes.size)
        assertEquals(0x1D.toByte(), cutBytes[cutBytes.size - 4])
        assertEquals(0x56.toByte(), cutBytes[cutBytes.size - 3])
        assertEquals(0x42.toByte(), cutBytes[cutBytes.size - 2])
        assertEquals(0x03.toByte(), cutBytes[cutBytes.size - 1])

        val receiptText = String(cutBytes, Charsets.UTF_8)
        assertTrue(receiptText.contains("TOKO BERKAH"))
        assertTrue(receiptText.contains("INV-20261122-001"))
        assertTrue(receiptText.contains("GROSIR"))
        assertTrue(receiptText.contains("Beras Premium 5kg"))
        assertTrue(receiptText.contains("Rp 125.000"))
        assertTrue(receiptText.contains("Rp 25.000"))
        assertTrue(receiptText.contains("Terima kasih!"))
    }

    @Test
    fun `CategoryPresetStore supports add, rename, remove, and JSON roundtrip`() {
        val base = CategoryPresetStore.DEFAULT_CATEGORIES
        val added = CategoryPresetStore.addCategory(base, "Kopi & Teh")
        assertTrue(added.contains("Kopi & Teh"))

        // Case-insensitive deduplication
        val dupAdded = CategoryPresetStore.addCategory(added, "minuman")
        assertEquals(added.size, dupAdded.size)

        val renamed = CategoryPresetStore.renameCategory(added, "Snack", "Camilan")
        assertFalse(renamed.contains("Snack"))
        assertTrue(renamed.contains("Camilan"))

        val removed = CategoryPresetStore.removeCategory(renamed, "Lainnya")
        assertFalse(removed.contains("Lainnya"))

        val json = CategoryPresetStore.serialize(removed)
        val restored = CategoryPresetStore.deserialize(json)
        assertEquals(removed, restored)

        // Removing the last remaining item keeps at least 1 preset
        val single = listOf("Umum")
        assertEquals(single, CategoryPresetStore.removeCategory(single, "Umum"))
    }

    @Test
    fun `resolvePerItemDiscounts preserves explicit item discounts and distributes extra order discount`() {
        val explicitTx = PosTransaction(
            receiptNumber = "INV-DISC-1",
            items = listOf(
                TransactionItem("p1", "Kopi Susu", 20_000L, 2L, 40_000L, discountAmount = 5_000L),
                TransactionItem("p2", "Roti Bakar", 15_000L, 2L, 30_000L, discountAmount = 0L),
            ),
            subtotal = 70_000L,
            discountAmount = 5_000L,
            totalAmount = 65_000L,
        )
        assertEquals(listOf(5_000L, 0L), explicitTx.resolvePerItemDiscounts())

        val orderLevelTx = PosTransaction(
            receiptNumber = "INV-DISC-2",
            items = listOf(
                TransactionItem("p1", "Beras 5kg", 60_000L, 1L, 60_000L, discountAmount = 0L),
                TransactionItem("p2", "Gula 1kg", 30_000L, 1L, 30_000L, discountAmount = 0L),
            ),
            subtotal = 90_000L,
            discountAmount = 9_000L,
            totalAmount = 81_000L,
        )
        val allocated = orderLevelTx.resolvePerItemDiscounts()
        assertEquals(listOf(6_000L, 3_000L), allocated)
        assertEquals(9_000L, allocated.sum())

        val combinedTx = PosTransaction(
            receiptNumber = "INV-DISC-3",
            items = listOf(
                TransactionItem("p1", "Item A", 50_000L, 1L, 50_000L, discountAmount = 10_000L),
                TransactionItem("p2", "Item B", 40_000L, 1L, 40_000L, discountAmount = 0L),
            ),
            subtotal = 90_000L,
            discountAmount = 18_000L, // 10_000 explicit + 8_000 extra split across remaining 40_000 & 40_000
            totalAmount = 72_000L,
        )
        val combined = combinedTx.resolvePerItemDiscounts()
        assertEquals(listOf(14_000L, 4_000L), combined)
        assertEquals(18_000L, combined.sum())
    }

    @Test
    fun `receipt text and thermal print show discount per item instead of bottom totals`() {
        val store = StoreProfile(storeName = "Toko Hemat")
        val tx = PosTransaction(
            receiptNumber = "INV-ITEM-DISC",
            items = listOf(
                TransactionItem("p1", "Teh Botol", 5_000L, 4L, 20_000L, discountAmount = 2_000L),
                TransactionItem("p2", "Kacang Atom", 10_000L, 1L, 10_000L, discountAmount = 0L),
            ),
            itemCount = 5L,
            subtotal = 30_000L,
            discountAmount = 2_000L,
            taxAmount = 0L,
            totalAmount = 28_000L,
            paymentMethod = PaymentMethod.CASH.code,
            cashReceived = 30_000L,
            changeAmount = 2_000L,
        )

        val shareText = buildShareableReceiptText(tx, store)
        val shareDiscIdx = shareText.indexOf("Diskon: -Rp 2.000 -> Rp 18.000")
        val shareTotalIdx = shareText.indexOf("TOTAL      : Rp 28.000")
        assertTrue(shareDiscIdx >= 0)
        assertTrue(shareTotalIdx > shareDiscIdx)
        assertFalse(shareText.substring(shareTotalIdx).contains("Diskon"))

        val thermalText = String(
            EscPosFormatter.buildReceiptBytes(tx, store, ThermalPaperWidth.MM_58, autoCut = false),
            Charsets.UTF_8,
        )
        val thermalDiscIdx = thermalText.indexOf("Diskon -Rp 2.000")
        val thermalTotalIdx = thermalText.indexOf("TOTAL")
        assertTrue(thermalDiscIdx >= 0)
        assertTrue(thermalTotalIdx > thermalDiscIdx)
        assertFalse(thermalText.substring(thermalTotalIdx).contains("Diskon"))
    }

    @Test
    fun `FinancialReportCalculator computes COGS, Laba Kotor, Expenses, and Laba Bersih accurately`() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        fun tsAt(hour: Int): Timestamp {
            val cal = Calendar.getInstance(tz).apply {
                set(2026, Calendar.NOVEMBER, 22, hour, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return Timestamp(Date(cal.timeInMillis))
        }
        val anchorNow = tsAt(15).toDate().time

        val txs = listOf(
            PosTransaction(
                id = "tx1",
                receiptNumber = "INV-100",
                items = listOf(
                    // Explicit snapshot costPrice = 10_000 * 2 = 20_000 HPP
                    TransactionItem("p1", "Kopi Susu", unitPrice = 18_000L, costPrice = 10_000L, quantity = 2L, subtotal = 36_000L),
                    // Legacy costPrice = 0, falls back to productsById["p2"].costPrice = 14_000 * 3 = 42_000 HPP
                    TransactionItem("p2", "Roti Bakar", unitPrice = 20_000L, costPrice = 0L, quantity = 3L, subtotal = 60_000L),
                    // No cost anywhere -> counted in itemsMissingCostCount
                    TransactionItem("custom1", "Es Batu", unitPrice = 4_000L, costPrice = 0L, quantity = 1L, subtotal = 4_000L),
                ),
                itemCount = 6L,
                subtotal = 100_000L,
                discountAmount = 5_000L,
                taxAmount = 0L,
                totalAmount = 95_000L,
                paymentMethod = PaymentMethod.CASH.code,
                status = TransactionStatus.COMPLETED.code,
                createdAt = tsAt(10),
            )
        )

        val productsById = mapOf(
            "p2" to Product(id = "p2", name = "Roti Bakar", price = 20_000L, costPrice = 14_000L)
        )

        val expenses = listOf(
            Expense(
                id = "e1",
                title = "Beli Susu",
                category = ExpenseCategory.STOCK.code,
                amount = 15_000L,
                createdAt = tsAt(9),
            ),
            Expense(
                id = "e2",
                title = "Listrik",
                category = ExpenseCategory.UTILITY.code,
                amount = 10_000L,
                createdAt = tsAt(11),
            ),
        )

        assertEquals(ExpenseCategory.OPERATIONAL, ExpenseCategory.fromCode("UNKNOWN_CAT"))
        assertEquals(ExpenseCategory.UTILITY, ExpenseCategory.fromCode("UTILITY"))

        val report = FinancialReportCalculator.buildReport(
            transactions = txs,
            period = ReportPeriod.DAILY,
            offset = 0,
            nowMillis = anchorNow,
            timeZone = tz,
            expenses = expenses,
            productsById = productsById,
        )

        // salesAfterDiscount = 100_000 - 5_000 = 95_000
        // totalCostOfGoods = (10_000 * 2) + (14_000 * 3) = 62_000
        // grossProfit = 95_000 - 62_000 = 33_000
        // totalExpenses = 25_000
        // netProfit = 33_000 - 25_000 = 8_000
        assertEquals(62_000L, report.totalCostOfGoods)
        assertEquals(33_000L, report.grossProfit)
        assertEquals(25_000L, report.totalExpenses)
        assertEquals(8_000L, report.netProfit)
        assertEquals(2, report.expenseCount)
        assertEquals(1, report.itemsMissingCostCount)

        val shareText = FinancialReportCalculator.buildShareableReportText(report, StoreProfile(storeName = "Toko Maju"))
        assertTrue(shareText.contains("Modal (HPP)"))
        assertTrue(shareText.contains("Rp 62.000"))
        assertTrue(shareText.contains("Laba Kotor"))
        assertTrue(shareText.contains("Rp 33.000"))
        assertTrue(shareText.contains("Pengeluaran (2x)"))
        assertTrue(shareText.contains("Laba Bersih"))
        assertTrue(shareText.contains("Rp 8.000"))
    }

    @Test
    fun `PosBackupCodec encodes and decodes complete store, product, transaction, expense, and preset backup`() {
        val createdTs = Timestamp(Date(1_760_000_000_000L))
        val bundle = PosBackupBundle(
            exportedAtMillis = 1_760_100_000_000L,
            sourceMode = "CLOUD",
            storeProfile = StoreProfile(
                storeName = "Toko Berkah Jaya",
                address = "Jl. Ahmad Yani No. 45",
                phone = "081299887766",
                receiptFooter = "Selamat berbelanja kembali",
                taxPercent = 11.0,
            ),
            categoryPresets = listOf("Minuman", "Sembako", "Jajanan"),
            products = listOf(
                Product(
                    id = "prd_1",
                    name = "Beras Ramos 5kg",
                    category = "Sembako",
                    price = 78_000L,
                    costPrice = 64_000L,
                    wholesalePrice = 72_000L,
                    wholesaleMinQty = 5L,
                    wholesaleUnit = "karung",
                    stock = 18L,
                    trackStock = true,
                    unit = "sak",
                    sku = "BRS-005",
                    createdAt = createdTs,
                    updatedAt = createdTs,
                )
            ),
            transactions = listOf(
                PosTransaction(
                    id = "tx_1",
                    receiptNumber = "INV-20261125-007",
                    customerName = "Ibu Sari",
                    saleMode = SaleMode.WHOLESALE.code,
                    items = listOf(
                        TransactionItem(
                            productId = "prd_1",
                            name = "Beras Ramos 5kg",
                            unitPrice = 72_000L,
                            quantity = 5L,
                            subtotal = 360_000L,
                            discountAmount = 10_000L,
                            costPrice = 64_000L,
                        )
                    ),
                    itemCount = 5L,
                    subtotal = 360_000L,
                    discountAmount = 10_000L,
                    taxAmount = 0L,
                    totalAmount = 350_000L,
                    paymentMethod = PaymentMethod.TRANSFER.code,
                    cashReceived = 350_000L,
                    changeAmount = 0L,
                    status = TransactionStatus.COMPLETED.code,
                    note = "Kirim sore",
                    createdAt = createdTs,
                    updatedAt = createdTs,
                )
            ),
            expenses = listOf(
                Expense(
                    id = "exp_1",
                    title = "Plastik & Kardus Packing",
                    category = ExpenseCategory.OPERATIONAL.code,
                    amount = 45_000L,
                    note = "Belanja mingguan",
                    createdAt = createdTs,
                    updatedAt = createdTs,
                )
            ),
        )

        val json = PosBackupCodec.encodeToJson(bundle)
        val decoded = PosBackupCodec.decodeFromJson(json).getOrThrow()

        assertEquals(PosBackupCodec.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals("Toko Berkah Jaya", decoded.storeProfile.storeName)
        assertEquals(11.0, decoded.storeProfile.taxPercent, 0.001)
        assertEquals(listOf("Minuman", "Sembako", "Jajanan"), decoded.categoryPresets)

        assertEquals(1, decoded.products.size)
        assertEquals("prd_1", decoded.products[0].id)
        assertEquals(64_000L, decoded.products[0].costPrice)
        assertEquals(72_000L, decoded.products[0].wholesalePrice)

        assertEquals(1, decoded.transactions.size)
        assertEquals("tx_1", decoded.transactions[0].id)
        assertEquals("INV-20261125-007", decoded.transactions[0].receiptNumber)
        assertEquals(10_000L, decoded.transactions[0].items[0].discountAmount)
        assertEquals(64_000L, decoded.transactions[0].items[0].costPrice)

        assertEquals(1, decoded.expenses.size)
        assertEquals("exp_1", decoded.expenses[0].id)
        assertEquals(45_000L, decoded.expenses[0].amount)
    }

    @Test
    fun `PosBackupCodec rejects invalid JSON and sanitizes cloud document IDs and timestamps`() {
        assertTrue(PosBackupCodec.decodeFromJson("").isFailure)
        assertTrue(PosBackupCodec.decodeFromJson("{not-json}").isFailure)
        assertTrue(PosBackupCodec.decodeFromJson("""{"schemaVersion":99,"appName":"KasirKu","products":[]}""").isFailure)
        assertTrue(PosBackupCodec.decodeFromJson("""{"schemaVersion":1,"appName":"OtherApp","products":[]}""").isFailure)

        val validId = PosBackupCodec.normalizeDocumentId("prod_ABC-123", "prd", 0)
        assertEquals("prod_ABC-123", validId)

        val sanitizedId = PosBackupCodec.normalizeDocumentId("bad id/with spaces!", "prd", 2)
        assertTrue(sanitizedId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")))

        val safeNow = 1_760_000_000_000L
        assertEquals(safeNow, PosBackupCodec.clampMillisForCloud(safeNow + 90_000L, safeNow))
        assertEquals(1_750_000_000_000L, PosBackupCodec.clampMillisForCloud(1_750_000_000_000L, safeNow))
    }

    @Test
    fun `ShopeeResiParser parses Cashless Shopee SPX thermal label barcode and items accurately`() {
        val ocrText = """
            Shopee
            SPX EXPRESS - Reguler
            NON-COD
            No. Resi:
            SPXID049182736451
            Penerima: Siti Nurhaliza (+62812****890)
            Jl. Merdeka No. 10, Bandung
            Pengirim: Toko Maju
            No. Pesanan: 241129K8M4X91P
            Nama Produk | Variasi | Qty
            1. Kaos Polos Cotton Combed | Hitam XL | Qty: 2
            2. Hijab Bella Square | Dusty Pink | Qty: 3
            Batas Kirim: 02-12-2026
        """.trimIndent()

        val result = ShopeeResiParser.parse(
            barcodes = listOf("SPXID049182736451"),
            ocrText = ocrText,
        )

        assertEquals("SPXID049182736451", result.receiptNumber)
        assertEquals("Siti Nurhaliza", result.customerName)
        assertEquals(PaymentMethod.CASH, result.paymentMethod)
        assertTrue(result.note.contains("SPX Express"))
        assertTrue(result.note.contains("241129K8M4X91P"))
        assertEquals(2, result.items.size)
        assertEquals(2L, result.items[0].quantity)
        assertTrue(result.items[0].name.contains("Kaos Polos"))
        assertEquals(3L, result.items[1].quantity)
        assertTrue(result.items[1].name.contains("Hijab Bella Square"))
    }

    @Test
    fun `ShopeeResiParser parses Shopee COD label and multiline OCR tracking number`() {
        val ocrText = """
            Shopee
            J&T Express
            COD: Rp 145.000
            No. Resi:
            JP8899001122
            Penerima:
            Budi Santoso
            No. Pesanan: 241201XYZ987
        """.trimIndent()

        val result = ShopeeResiParser.parse(
            barcodes = emptyList(),
            ocrText = ocrText,
        )

        assertEquals("JP8899001122", result.receiptNumber)
        assertEquals("Budi Santoso", result.customerName)
        assertEquals(PaymentMethod.UNPAID, result.paymentMethod)
        assertEquals(145_000L, result.totalAmount)
        assertEquals(1, result.items.size)
        assertTrue(result.note.contains("241201XYZ987"))
    }

    @Test
    fun `ShopeeResiParser mergeCloudAndLocal rescues mistaken Order ID and blank receiptNumber`() {
        val local = ShopeeResiParser.parse(
            barcodes = listOf("SPXID051122334455"),
            ocrText = "Shopee SPX Express\nNo. Pesanan: 241129ABC123\nPenerima: Rina",
        )
        // Simulate Cloud AI confusing No. Pesanan with No. Resi
        val cloudMistaken = ScannedResiResult(
            receiptNumber = "241129ABC123",
            customerName = "",
            items = listOf(ScannedResiItem(name = "Sepatu Sneakers", unitPrice = 120_000L, quantity = 1L)),
            paymentMethod = PaymentMethod.CASH,
            note = "No. Pesanan: 241129ABC123",
        )

        val merged = ShopeeResiParser.mergeCloudAndLocal(
            cloud = cloudMistaken,
            local = local,
            barcodes = listOf("SPXID051122334455"),
        )

        assertEquals("SPXID051122334455", merged.receiptNumber)
        assertEquals("Rina", merged.customerName)
        assertEquals(1, merged.items.size)
        assertEquals("Sepatu Sneakers", merged.items[0].name)
        assertEquals(120_000L, merged.totalAmount)
    }

    @Test
    fun `ProductVariant pricing, range, CartItem cartKey, and PosBackupCodec roundtrip work accurately`() {
        val vHot = ProductVariant(id = "v_hot", name = "Panas", price = 0L, costPrice = 0L, sku = "KPS-H")
        val vIce = ProductVariant(id = "v_ice", name = "Dingin", price = 22_000L, costPrice = 12_000L, sku = "KPS-I")
        val product = Product(
            id = "p_kopi",
            name = "Kopi Susu",
            category = "Minuman",
            price = 18_000L,
            costPrice = 9_500L,
            stock = 30L,
            trackStock = true,
            unit = "cup",
            variants = listOf(vHot, vIce),
        )

        assertTrue(product.hasVariants)
        assertEquals(18_000L, product.effectivePriceFor(vHot))
        assertEquals(9_500L, product.effectiveCostPriceFor(vHot))
        assertEquals(22_000L, product.effectivePriceFor(vIce))
        assertEquals(12_000L, product.effectiveCostPriceFor(vIce))
        assertEquals(18_000L to 22_000L, product.priceRange())

        val cartHot = CartItem(
            productId = product.id,
            name = product.name,
            retailPrice = product.effectivePriceFor(vHot),
            quantity = 1L,
            unit = product.unit,
            trackStock = true,
            availableStock = product.stock,
            variantId = vHot.id,
            variantName = vHot.name,
        )
        val cartIce = cartHot.copy(
            retailPrice = product.effectivePriceFor(vIce),
            variantId = vIce.id,
            variantName = vIce.name,
        )
        assertEquals("p_kopi__v_hot", cartHot.cartKey)
        assertEquals("Kopi Susu (Panas)", cartHot.displayName)
        assertEquals("p_kopi__v_ice", cartIce.cartKey)
        assertEquals("Kopi Susu (Dingin)", cartIce.displayName)

        val bundle = PosBackupBundle(
            exportedAtMillis = 1_760_100_000_000L,
            sourceMode = "LOCAL",
            storeProfile = StoreProfile(storeName = "Toko Kopi"),
            categoryPresets = listOf("Minuman"),
            products = listOf(product),
            transactions = emptyList(),
            expenses = emptyList(),
        )
        val decoded = PosBackupCodec.decodeFromJson(PosBackupCodec.encodeToJson(bundle)).getOrThrow()
        assertEquals(1, decoded.products.size)
        assertEquals(2, decoded.products[0].variants.size)
        assertEquals("Panas", decoded.products[0].variants[0].name)
        assertEquals(22_000L, decoded.products[0].variants[1].price)
        assertEquals(12_000L, decoded.products[0].variants[1].costPrice)
    }

    @Test
    fun `CartItem per-unit discount multiplies by quantity and clamps to unitPrice`() {
        val baseItem = CartItem(
            productId = "p_disc",
            name = "Beras Premium",
            retailPrice = 20_000L,
            wholesalePrice = 17_000L,
            wholesaleMinQty = 5L,
            wholesaleUnit = "karung",
            quantity = 3L,
            unit = "kg",
            trackStock = true,
            availableStock = 50L,
            unitDiscountAmount = 2_000L,
        )

        // 3 items * Rp 2.000 per-unit discount = Rp 6.000
        assertEquals(60_000L, baseItem.subtotal)
        assertEquals(2_000L, baseItem.effectiveUnitDiscount)
        assertEquals(6_000L, baseItem.effectiveDiscount)
        assertEquals(54_000L, baseItem.netSubtotal)

        // Incrementing to 4 items scales discount to 4 * Rp 2.000 = Rp 8.000
        val fourItems = baseItem.copy(quantity = 4L)
        assertEquals(80_000L, fourItems.subtotal)
        assertEquals(8_000L, fourItems.effectiveDiscount)
        assertEquals(72_000L, fourItems.netSubtotal)

        // Clamping when per-unit discount exceeds wholesale unitPrice after reaching min qty
        val wholesaleOverDiscount = baseItem.copy(
            quantity = 5L,
            unitDiscountAmount = 19_000L, // > wholesale unitPrice 17_000L
        )
        assertTrue(wholesaleOverDiscount.wholesaleActive)
        assertEquals(17_000L, wholesaleOverDiscount.unitPrice)
        assertEquals(17_000L, wholesaleOverDiscount.effectiveUnitDiscount)
        assertEquals(85_000L, wholesaleOverDiscount.effectiveDiscount)
        assertEquals(0L, wholesaleOverDiscount.netSubtotal)

        // Multi-item cart discount + cart-level discount aggregation
        val secondItem = CartItem(
            productId = "p_tea",
            name = "Teh Celup",
            retailPrice = 10_000L,
            quantity = 2L,
            unit = "box",
            trackStock = false,
            availableStock = 99L,
            unitDiscountAmount = 1_500L,
        )
        val cartItems = listOf(baseItem, secondItem)
        val cartSubtotal = cartItems.sumOf { it.subtotal }
        val totalItemDiscounts = cartItems.sumOf { it.effectiveDiscount }
        assertEquals(80_000L, cartSubtotal)
        assertEquals(9_000L, totalItemDiscounts) // (2_000 * 3) + (1_500 * 2) = 9_000
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `KasirViewModel deleteTransaction deletes only selected transaction and clears active receipt if matching`() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val tx1 = PosTransaction(
                    id = "tx_1",
                    userId = "u1",
                    receiptNumber = "INV-001",
                    totalAmount = 25_000L,
                )
                val tx2 = PosTransaction(
                    id = "tx_2",
                    userId = "u1",
                    receiptNumber = "INV-002",
                    totalAmount = 50_000L,
                )
                val txFlow = MutableStateFlow(listOf(tx1, tx2))
                val fakeRepo = object : PosDataSource {
                    override fun observeStoreProfile(userId: String): Flow<StoreProfile?> =
                        MutableStateFlow(StoreProfile(userId = userId))

                    override suspend fun saveStoreProfile(userId: String, profile: StoreProfile) =
                        Result.success(Unit)

                    override fun observeProducts(userId: String): Flow<List<Product>> =
                        MutableStateFlow(emptyList())

                    override suspend fun saveProduct(userId: String, product: Product) =
                        Result.success(Unit)

                    override suspend fun deleteProduct(userId: String, productId: String) =
                        Result.success(Unit)

                    override suspend fun seedStarterProducts(userId: String) = Result.success(Unit)

                    override fun observeTransactions(userId: String): Flow<List<PosTransaction>> = txFlow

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
                    ) = Result.failure<PosTransaction>(UnsupportedOperationException())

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
                    ) = Result.failure<PosTransaction>(UnsupportedOperationException())

                    override suspend fun settleUnpaidTransaction(
                        userId: String,
                        transactionId: String,
                        totalAmount: Long,
                        paymentMethod: PaymentMethod,
                        cashReceived: Long,
                    ) = Result.success(Unit)

                    override suspend fun voidTransaction(userId: String, transactionId: String) =
                        Result.success(Unit)

                    override suspend fun deleteTransaction(userId: String, transactionId: String): Result<Unit> {
                        txFlow.value = txFlow.value.filterNot { it.id == transactionId }
                        return Result.success(Unit)
                    }

                    override suspend fun clearTransactionHistory(userId: String): Result<Unit> {
                        txFlow.value = emptyList()
                        return Result.success(Unit)
                    }

                    override fun observeExpenses(userId: String): Flow<List<Expense>> =
                        MutableStateFlow(emptyList())

                    override suspend fun saveExpense(userId: String, expense: Expense) =
                        Result.success(Unit)

                    override suspend fun deleteExpense(userId: String, expenseId: String) =
                        Result.success(Unit)

                    override suspend fun clearExpenses(userId: String) = Result.success(Unit)

                    override suspend fun restoreBackup(
                        userId: String,
                        bundle: PosBackupBundle,
                        mode: RestoreMode,
                    ) = Result.failure<RestoreResult>(UnsupportedOperationException())
                }
                val fakeScanner = object : ResiScanner {
                    override suspend fun scanResiBitmap(bitmap: Bitmap) = ScannedResiResult()
                }
                val viewModel = KasirViewModel(
                    repository = fakeRepo,
                    currentUserId = "u1",
                    resiScanner = fakeScanner,
                )

                viewModel.showReceipt(tx1)
                viewModel.deleteTransaction(tx1)

                assertEquals(listOf(tx2), txFlow.value)
                assertNull(viewModel.activeReceipt.value)
                assertEquals("Transaksi INV-001 berhasil dihapus.", viewModel.statusMessage.value)
                val state = viewModel.transactionsState.first { it is UiState.Success } as UiState.Success
                assertEquals(listOf(tx2), state.data)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}


