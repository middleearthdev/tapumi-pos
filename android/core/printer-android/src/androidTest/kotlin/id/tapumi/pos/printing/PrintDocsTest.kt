package id.tapumi.pos.printing

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.SalesGuards
import id.tapumi.pos.db.StaffEntity
import id.tapumi.pos.order.ModifierGroup
import id.tapumi.pos.order.ModifierOption
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.printer.KitchenTicketRenderer
import id.tapumi.pos.printer.Paper
import id.tapumi.pos.printer.PrintLine
import id.tapumi.pos.printer.ReceiptKind
import id.tapumi.pos.printer.ReceiptRenderer
import id.tapumi.pos.printer.RefundRenderer
import id.tapumi.pos.printer.ShiftSummaryRenderer
import id.tapumi.pos.sales.CartItem
import id.tapumi.pos.sales.ChosenModifier
import id.tapumi.pos.sales.RefundWhat
import id.tapumi.pos.sales.Sales
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A real sale in Room comes out on paper with its snapshot names and amounts. */
@RunWith(AndroidJUnit4::class)
class PrintDocsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var now = Instant.parse("2026-12-01T03:00:00Z").toEpochMilli()
    private val clock = Clock { now++ }
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales
    private lateinit var docs: PrintDocs

    @Before
    fun setUp() =
        runBlocking {
            db = Room.inMemoryDatabaseBuilder(context, PosDatabase::class.java).addCallback(SalesGuards.callback).build()
            sales = Sales(db, clock)
            docs = PrintDocs(db)
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            db.staff().upsert(listOf(StaffEntity("st1", "Sari", "cashier", null, false)))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "o1", name = "Kopi Senja", edition = "counter", timezone = "Asia/Jakarta",
                    businessDayStartsAt = "04:00", taxRateBp = 1000, taxLabel = "PBJT", taxInclusive = false,
                    serviceRateBp = 0, serviceTaxable = false, updatedAtMillis = 1, address = "Jl. Kemang 1",
                    receiptFooter = "Terima kasih"
                )
            )
        }

    @After
    fun tearDown() = db.close()

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    @Test
    fun receiptKitchenTicketAndShiftSummary() =
        runBlocking {
            val shift = sales.openShift("st1", 100_000).ok()
            val kopi =
                CartItem(
                    "i1", "v1", "Kopi Susu", "Large", "Kopi", 25_000, true, true,
                    listOf(ChosenModifier("g1", "Gula", "m1", "Less sugar", 0)), 2, "Es dipisah"
                )
            val o = sales.addItem(
                null,
                "st1",
                kopi,
                listOf(ModifierGroup("g1", "Gula", 0, 1, listOf(ModifierOption("m1", "Less sugar", 0, true))))
            ).ok()
            sales.pay(o.id, PaymentMethod.Cash, 60_000, "", "st1").ok()

            val receipt = ReceiptRenderer.render(docs.receipt(o.id, ReceiptKind.Sale)!!, Paper.Mm58, openDrawer = true)
            val text = receipt.preview()
            assertTrue(text, text.contains("2x Kopi Susu, Large     Rp50.000"))
            assertTrue(text, text.contains("   Less sugar"))
            assertTrue(text, text.contains("PBJT 10%                 Rp5.000"))
            assertTrue(text, text.contains("TOTAL                   Rp55.000"))
            assertTrue(text, text.contains("Tunai                   Rp60.000"))
            assertTrue(text, text.contains("Kembali                  Rp5.000"))
            assertTrue(text, text.contains("Kasir                       Sari"))
            assertEquals(PrintLine.OpenDrawer, receipt.lines.first())

            val copy = ReceiptRenderer.render(docs.receipt(o.id, ReceiptKind.Copy)!!, Paper.Mm80).preview()
            assertTrue(copy.contains("SALINAN"))

            db.outletSettings().upsert(db.outletSettings().get()!!.copy(receiptItemLayout = "detailed"))
            val detailed = ReceiptRenderer.render(docs.receipt(o.id, ReceiptKind.Sale)!!, Paper.Mm58).preview()
            val lines = "Kopi Susu, Large\n  Less sugar\n  Catatan: Es dipisah\n  2 x Rp25.000          Rp50.000"
            assertTrue(detailed, detailed.contains(lines))

            val ticket = KitchenTicketRenderer.render(docs.kitchenTicket(o.id)!!, Paper.Mm58).preview()
            assertTrue(ticket, ticket.contains("#1"))
            assertTrue(ticket, ticket.contains("! Es dipisah"))

            val line = db.sales().lines(o.id).single().id
            val back =
                sales.refund(o.id, RefundWhat.Items(mapOf(line to 1L)), PaymentMethod.Cash, "", "Salah pesanan", "st1", "st1").ok()
            val slip = RefundRenderer.render(docs.refund(back.id)!!, Paper.Mm58, openDrawer = true)
            assertTrue(slip.preview(), slip.preview().contains("1x Kopi Susu            Rp27.500"))
            assertEquals(PrintLine.OpenDrawer, slip.lines.first())

            sales.closeShift("st1", 127_500, "").ok()
            val summary = ShiftSummaryRenderer.render(docs.shift(shift.id)!!, Paper.Mm58).preview()
            assertTrue(summary, summary.contains("Seharusnya             Rp127.500"))
            assertTrue(summary, summary.contains("Refund (1)             -Rp27.500"))
            assertTrue(summary, summary.contains("Refund tunai           -Rp27.500"))
            assertTrue(summary, summary.contains("Selisih                      Rp0"))
        }

    @Test
    fun rasterCoversThePaperWidth() {
        val job = ReceiptRenderer.render(
            id.tapumi.pos.printer.ReceiptDoc(
                id.tapumi.pos.printer.ReceiptHeader(
                    "Kopi Senja"
                ),
                ReceiptKind.Sale, "A1-261201-001", now, java.time.ZoneId.of("Asia/Jakarta"),
                "Sari", "take_away", "", null, emptyList(), 0, 0, 0, 0, 0, "PBJT", 0, false, 0, 0, emptyList()
            ),
            Paper.Mm80
        )
        val img = Rasterizer.render(job)
        assertEquals(576, img.width)
        var black = 0
        for (y in 0 until img.height) for (x in 0 until img.width) if (img[x, y]) black++
        assertTrue("image has ink", black > 500)
    }
}
