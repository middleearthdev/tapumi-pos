package id.tapumi.pos.printer

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Snapshots for docs/PRINTING.md → Test wajib, at 32 and 48 columns. */
class RendererTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val at = Instant.parse("2026-12-01T03:05:00Z").toEpochMilli()

    private fun receipt(
        kind: ReceiptKind = ReceiptKind.Sale,
        inclusive: Boolean = false
    ) = ReceiptDoc(
        header = ReceiptHeader("Kopi Senja Kemang", "Jl. Kemang Raya No. 1, Jakarta Selatan", "P.123", "", "Terima kasih, sampai jumpa!"),
        kind = kind,
        receiptNo = "A1-261201-007",
        atMillis = at,
        zone = jakarta,
        cashier = "Sari",
        orderType = "take_away",
        customerName = "Budi",
        queueNo = 7,
        items =
        listOf(
            ReceiptItem(
                2,
                "Es Kopi Susu Gula Aren Spesial Pakai Boba",
                "Large",
                listOf("Less sugar" to 0L, "Extra shot" to 5_000L),
                "Es dipisah",
                60_000,
                6_000
            ),
            ReceiptItem(1, "Croissant", "", emptyList(), "", 22_000, 0)
        ),
        gross = 82_000,
        discountTotal = 10_000,
        service = 3_600,
        serviceRateBp = 500,
        tax = 7_560,
        taxLabel = "PBJT",
        taxRateBp = 1_000,
        taxInclusive = inclusive,
        total = 83_160,
        rounding = -160,
        payments =
        listOf(
            ReceiptPayment("qris_static", 30_000, 30_000, 0, "8812"),
            ReceiptPayment("cash", 53_000, 100_000, 47_000, "")
        )
    )

    @Test
    fun receipt32() {
        assertEquals(
            """
            |       Kopi Senja Kemang
            | Jl. Kemang Raya No. 1, Jakarta
            |            Selatan
            |          NPWPD P.123
            |--------------------------------
            |No                 A1-261201-007
            |Waktu           01/12/2026 10:05
            |Kasir                       Sari
            |Pesanan            Dibawa pulang
            |Nama                        Budi
            |       #7
            |--------------------------------
            |2x Es Kopi Susu Gula    Rp60.000
            |   Aren Spesial Pakai
            |   Boba, Large
            |   Less sugar
            |   Extra shot (+Rp5.000)
            |   Catatan: Es dipisah
            |   Diskon               -Rp6.000
            |1x Croissant            Rp22.000
            |--------------------------------
            |Subtotal                Rp82.000
            |Diskon                  -Rp4.000
            |Service 5%               Rp3.600
            |PBJT 10%                 Rp7.560
            |Pembulatan                -Rp160
            |TOTAL                   Rp83.000
            |--------------------------------
            |QRIS                    Rp30.000
            |   Ref: 8812
            |Tunai                  Rp100.000
            |Kembali                 Rp47.000
            |--------------------------------
            |  Terima kasih, sampai jumpa!
            |       Powered by Tapumi
            |
            |--8<--
            """.trimMargin(),
            ReceiptRenderer.render(receipt(), Paper.Mm58).preview()
        )
    }

    private fun items(layout: ItemLayout) =
        ReceiptRenderer.render(receipt().copy(itemLayout = layout), Paper.Mm58).preview()
            .substringAfter("#7\n").substringAfter("\n").substringBefore("\n---")

    @Test
    fun detailedItemsShowTheUnitPrice() {
        assertEquals(
            """
            |Es Kopi Susu Gula Aren Spesial
            |Pakai Boba, Large
            |  Less sugar
            |  Extra shot (+Rp5.000)
            |  Catatan: Es dipisah
            |  2 x Rp30.000          Rp60.000
            |  Diskon                -Rp6.000
            |Croissant
            |  1 x Rp22.000          Rp22.000
            """.trimMargin(),
            items(ItemLayout.Detailed)
        )
    }

    @Test
    fun itemizedAmountsAddUpToTheLine() {
        assertEquals(
            """
            |2x Es Kopi Susu Gula    Rp50.000
            |   Aren Spesial Pakai
            |   Boba, Large
            |   Less sugar
            |   Extra shot           Rp10.000
            |   Catatan: Es dipisah
            |   Diskon               -Rp6.000
            |1x Croissant            Rp22.000
            """.trimMargin(),
            items(ItemLayout.Itemized)
        )
    }

    @Test
    fun unknownItemLayoutFallsBackToCompact() {
        assertEquals(ItemLayout.Itemized, ItemLayout.of("itemized"))
        assertEquals(ItemLayout.Compact, ItemLayout.of("new-layout"))
    }

    @Test
    fun ownerTextKeepsItsLineBreaks() {
        val header = ReceiptHeader("Kopi", "Jl. Satu\nKarawang", "", "WA 0800\r\nBuka 08.00", "\nTerima kasih\n\n \nSampai jumpa\n")
        val lines = ReceiptRenderer.render(receipt().copy(header = header), Paper.Mm58).lines
        val text = lines.map { (it as? PrintLine.Text)?.text ?: "" }
        assertEquals(listOf("Kopi", "Jl. Satu", "Karawang", "WA 0800", "Buka 08.00"), text.take(5))
        assertTrue(text.joinToString("|").contains("-|Terima kasih||Sampai jumpa|Powered by Tapumi"))
    }

    @Test
    fun receipt48CopyInclusiveWithDrawer() {
        val job = ReceiptRenderer.render(receipt(ReceiptKind.Copy, inclusive = true), Paper.Mm80, openDrawer = true)
        val text = job.preview()
        assertTrue(text.startsWith("[drawer]"))
        assertTrue(text.contains("SALINAN"))
        assertTrue(text.contains("2x Es Kopi Susu Gula Aren Spesial Pakai Rp60.000\n   Boba, Large"))
        assertTrue(text.contains("TOTAL                                   Rp83.000\nTermasuk PBJT 10%                        Rp7.560"))
        assertTrue(!text.contains("\nPBJT 10%"))
        text.lines().forEach { assertTrue("too wide: $it", it.length <= 48) }
    }

    @Test
    fun everyLineFitsBothPapers() {
        for (paper in Paper.entries) {
            val docs =
                listOf(
                    ReceiptRenderer.render(receipt(ReceiptKind.Void), paper),
                    KitchenTicketRenderer.render(
                        KitchenTicketDoc(
                            TicketKind.Void,
                            "A1-261201-007",
                            7,
                            "dine_in",
                            "Meja teras",
                            at,
                            jakarta,
                            listOf(KitchenItem(2, "Nasi Goreng Kampung Spesial", "Pedas", listOf("Telur ceplok"), "Tanpa bawang"))
                        ),
                        paper
                    ),
                    TestPageRenderer.render(paper, "Printer dapur")
                )
            docs.forEach { job ->
                job.lines.filterIsInstance<PrintLine.Text>().forEach {
                    val max = if (it.large) paper.columns / 2 else paper.columns
                    assertTrue("$paper too wide: ${it.text}", it.text.length <= max)
                }
            }
        }
    }

    @Test
    fun refund32() {
        val doc =
            RefundDoc(
                ReceiptHeader("Kopi Senja"), "A1-261201-007", at, at + 86_400_000, jakarta, "Sari", "Dewi", "Budi",
                listOf(RefundItem(1, "Es Kopi Susu Gula Aren Spesial", "Large", 27_500)), "cash", "", 27_500, "Salah pesanan"
            )
        assertEquals(
            """
            |           Kopi Senja
            |     REFUND
            |--------------------------------
            |Struk asal         A1-261201-007
            |Dibayar         01/12/2026 10:05
            |Refund          02/12/2026 10:05
            |Kasir                       Sari
            |Disetujui                   Dewi
            |Nama                        Budi
            |--------------------------------
            |1x Es Kopi Susu Gula    Rp27.500
            |Aren Spesial
            |   Large
            |--------------------------------
            |TOTAL REFUND            Rp27.500
            |Dikembalikan               Tunai
            |Alasan: Salah pesanan
            |--------------------------------
            |       Powered by Tapumi
            |
            |--8<--
            """.trimMargin(),
            RefundRenderer.render(doc, Paper.Mm58).preview()
        )
        val byAmount = RefundRenderer.render(doc.copy(items = emptyList(), method = "transfer", reference = "8812"), Paper.Mm80)
        assertTrue(byAmount.preview().contains("Ref: 8812"))
        byAmount.preview().lines().forEach { assertTrue("too wide: $it", it.length <= 48) }
    }

    @Test
    fun kitchenTicketHasNoPrices() {
        val text =
            KitchenTicketRenderer
                .render(
                    KitchenTicketDoc(
                        TicketKind.New,
                        "A1-261201-007",
                        7,
                        "dine_in",
                        "",
                        at,
                        jakarta,
                        listOf(KitchenItem(1, "Kopi", "Hot", emptyList(), ""))
                    ),
                    Paper.Mm58
                ).preview()
        assertTrue(text.contains("#7"))
        assertTrue(!text.contains("Rp"))
    }

    @Test
    fun movedTicketNamesTheOldAndTheNewPlace() {
        val doc =
            KitchenTicketDoc(
                TicketKind.Moved, "A1-261201-009", 9, "dine_in", "Meja 5", at, jakarta,
                listOf(KitchenItem(1, "Kopi", "Hot", emptyList(), "")), movedFrom = "#7 Meja 3"
            )
        val text = KitchenTicketRenderer.render(doc, Paper.Mm58).preview()
        assertTrue(listOf("PINDAH", "Dari #7 Meja 3 ke", "#9", "Meja 5").all { it in text })
    }

    @Test
    fun addOnAndCancelTicketsSayWhatTheyAre() {
        fun first(kind: TicketKind) =
            KitchenTicketRenderer
                .render(
                    KitchenTicketDoc(
                        kind,
                        "A1-261201-007",
                        7,
                        "dine_in",
                        "",
                        at,
                        jakarta,
                        listOf(KitchenItem(2, "Kopi", "", emptyList(), ""))
                    ),
                    Paper.Mm58
                ).preview()
                .lines()
                .first()
                .trim()
        assertEquals("TAMBAHAN", first(TicketKind.Add))
        assertEquals("BATAL", first(TicketKind.Void))
        assertEquals("#7", first(TicketKind.New))
    }

    @Test
    fun cleansTextToAscii() {
        assertEquals("Cafe creme - Rp12.000", Layout.clean("Café crème – Rp12.000"))
        assertEquals("Kopi", Layout.clean("Kopi ☕"))
        assertEquals("\"Spesial\"...", Layout.clean("“Spesial”…"))
    }

    @Test
    fun ratesPrintWithComma() {
        assertEquals("10%", Labels.rate(1000))
        assertEquals("10,5%", Labels.rate(1050))
        assertEquals("0,25%", Labels.rate(25))
    }
}
