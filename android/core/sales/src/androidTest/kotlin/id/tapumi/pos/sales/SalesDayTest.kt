package id.tapumi.pos.sales

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.SalesGuards
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.order.ModifierGroup
import id.tapumi.pos.order.ModifierOption
import id.tapumi.pos.order.PaymentMethod
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SalesDayTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dbName = "sales-day-test"
    private val jayapura = ZoneId.of("Asia/Jayapura")
    private var now = ZonedDateTime.of(2026, 12, 13, 9, 0, 0, 0, jayapura).toInstant().toEpochMilli()
    private val clock = Clock { now }
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales

    private fun open() {
        db =
            Room
                .databaseBuilder(context, PosDatabase::class.java, dbName)
                .addCallback(SalesGuards.callback)
                .build()
        sales = Sales(db, clock)
    }

    @Before
    fun setUp() =
        runBlocking {
            context.deleteDatabase(dbName)
            open()
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "o1",
                    name = "Senja",
                    edition = "counter",
                    timezone = "Asia/Jayapura",
                    businessDayStartsAt = "04:00",
                    taxRateBp = 1000,
                    taxLabel = "PBJT",
                    taxInclusive = false,
                    serviceRateBp = 500,
                    serviceTaxable = true,
                    updatedAtMillis = 1,
                    cashRoundingUnit = 500,
                    cashRoundingMode = "down",
                    manualDiscountLimitBp = 1000,
                    cashOutLimit = 50_000
                )
            )
        }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
    }

    private val sugar = ModifierGroup("g1", "Level gula", 1, 1, listOf(ModifierOption("m1", "Normal", 0, true)))

    private fun kopi(qty: Long = 1) =
        CartItem(
            "i1", "v1", "Kopi Susu", "Large", "Kopi", 25_000, true, true,
            listOf(
                ChosenModifier("g1", "Level gula", "m1", "Normal", 0)
            ),
            qty
        )

    private fun roti() = CartItem("i2", "v2", "Roti", "", "Roti", 15_000, true, false)

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    private fun <T> Sales.Result<T>.reason() = (this as Sales.Result.Refused).reason

    @Test
    fun fullDayInAirplaneMode() =
        runBlocking {
            // no sale without an open shift (CLAUDE.md rule 7)
            assertEquals(Sales.Reason.NoOpenShift, sales.addItem(null, "st1", kopi(), listOf(sugar)).reason())
            val shift = sales.openShift("st1", 200_000).ok()
            assertEquals(Sales.Reason.ShiftAlreadyOpen, sales.openShift("st1", 0).reason())
            assertEquals("2026-12-13", shift.businessDate)

            // required Tambahan missing is refused
            assertEquals(
                Sales.Reason.ModifiersInvalid,
                sales.addItem(null, "st1", kopi().copy(modifiers = emptyList()), listOf(sugar)).reason()
            )

            // order 1: 2 kopi + roti, cash with change and rounding down to Rp500
            var o1 = sales.addItem(null, "st1", kopi(), listOf(sugar)).ok()
            o1 = sales.addItem(o1.id, "st1", kopi(), listOf(sugar)).ok()
            o1 = sales.addItem(o1.id, "st1", roti(), emptyList()).ok()
            assertEquals(2, db.sales().lines(o1.id).size)
            // subtotal 65.000, service 5% of 50.000 = 2.500, tax 10% of 67.500 = 6.750
            assertEquals(65_000L, o1.subtotal)
            assertEquals(2_500L, o1.service)
            assertEquals(6_750L, o1.tax)
            assertEquals(74_250L, o1.total)
            val pay1 = sales.pay(o1.id, PaymentMethod.Cash, 100_000, "", "st1").ok()
            assertEquals(OrderEntity.PAID, pay1.order.status)
            assertEquals(74_000L, pay1.payment.amount)
            assertEquals(26_000L, pay1.payment.changeAmount)
            assertEquals(-250L, pay1.order.roundingAmount)
            assertEquals("A1-261213-0001", pay1.order.receiptNo)
            assertEquals("preparing", pay1.order.prepStatus)
            // Orders list: Diproses → Siap → Diambil, and a mistaken tap can step back
            assertEquals(2, sales.observeKitchenQueueLines().first().count { it.orderId == o1.id })
            sales.advancePrep(o1.id)
            assertEquals("ready", db.sales().order(o1.id)!!.prepStatus)
            sales.revertPrep(o1.id)
            assertEquals("preparing", db.sales().order(o1.id)!!.prepStatus)
            sales.advancePrep(o1.id)
            sales.advancePrep(o1.id)
            assertEquals("picked_up", db.sales().order(o1.id)!!.prepStatus)
            assertTrue(sales.observeKitchenQueue().first().none { it.id == o1.id })
            sales.revertPrep(o1.id)
            assertEquals("ready", db.sales().order(o1.id)!!.prepStatus)
            sales.revertPrep(o1.id)
            sales.revertPrep(o1.id)
            assertEquals("preparing", db.sales().order(o1.id)!!.prepStatus)
            assertEquals(Sales.Reason.OrderFinal, sales.addItem(o1.id, "st1", roti(), emptyList()).reason())

            // order 2: QRIS for the whole bill; a part of it is refused and leaves no trace
            val o2 = sales.addItem(null, "st1", roti(), emptyList()).ok()
            assertEquals(Sales.Reason.InvalidAmount, sales.pay(o2.id, PaymentMethod.QrisStatic, 99_999, "", "st1").reason())
            assertEquals(Sales.Reason.NotEnough, sales.pay(o2.id, PaymentMethod.QrisStatic, 10_000, "", "st1").reason())
            assertEquals(Sales.Reason.NotEnough, sales.pay(o2.id, PaymentMethod.Cash, 10_000, "", "st1").reason())
            assertTrue(db.sales().payments(o2.id).isEmpty())
            assertEquals(OrderEntity.DRAFT, db.sales().order(o2.id)!!.status)
            val whole = sales.pay(o2.id, PaymentMethod.QrisStatic, 16_500, "AB12", "st1").ok()
            assertEquals(OrderEntity.PAID, whole.order.status)
            assertEquals("A1-261213-0002", whole.order.receiptNo)

            // order 3: Open bill then voided with a reason
            val o3 = sales.addItem(null, "st1", kopi(), listOf(sugar)).ok()
            val bill = sales.saveOpenBill(o3.id).ok()
            assertEquals("A1-261213-0003", bill.order.receiptNo)
            assertEquals(Sales.KitchenSend.Kind.New, bill.kitchen!!.kind)
            assertEquals(Sales.Reason.ReasonRequired, sales.void(o3.id, " ", "st1", null).reason())
            // it is already at the kitchen, so voiding it needs a manager
            assertEquals(Sales.Reason.NotManager, sales.void(o3.id, "Pelanggan batal", "st1", null).reason())
            assertEquals(OrderEntity.VOIDED, sales.void(o3.id, "Pelanggan batal", "st1", "mgr1").ok()!!.status)
            assertEquals(1L, sales.kitchenCancel(o3.id)!!.lines.single().qty)

            // a discount above the 10% limit needs a manager
            val o4 = sales.addItem(null, "st1", roti(), emptyList()).ok()
            assertEquals(Sales.Reason.NotManager, sales.setOrderDiscount(o4.id, Discount(DiscountKind.Percent, 2000), "st1", null).reason())
            val disc = sales.setOrderDiscount(o4.id, Discount(DiscountKind.Percent, 2000), "st1", "mgr1").ok()
            assertEquals(12_000L, disc.subtotal)
            // a cart without a number is just discarded
            assertNull(sales.void(o4.id, "", "st1", null).ok())
            assertNull(db.sales().order(o4.id))

            // cash out above Rp50.000 needs a manager
            assertEquals(Sales.Reason.NotManager, sales.cashMovement("out", 60_000, "Beli es", "st1").reason())
            sales.cashMovement("out", 20_000, "Beli es", "st1").ok()
            sales.cashMovement("in", 50_000, "Tambah kembalian", "st1").ok()

            // crossing 04:00 local starts a new receipt day; open bill carried to the next shift keeps its number
            val o5 = sales.addItem(null, "st1", roti(), emptyList()).ok()
            sales.saveOpenBill(o5.id).ok()

            // close: expected = 200.000 + 74.000 + 50.000 - 20.000 = 304.000; QRIS is not in the drawer
            val summary = sales.shiftSummary(shift.id)!!
            assertEquals(304_000L, summary.expectedCash)
            assertEquals(2, summary.paidOrders)
            assertEquals(1, summary.voidedOrders)
            assertEquals(1, summary.openBills)
            assertEquals(Sales.Reason.NoteRequired, sales.closeShift("st1", 303_500, "").reason())
            val closed = sales.closeShift("st1", 303_500, "Kurang Rp500").ok()
            assertEquals(-500L, closed.shift.difference)

            // the outbox survives a crash: reopen the database file
            val queued = db.sales().outboxCount()
            assertTrue(queued >= 9)
            db.close()
            open()
            assertEquals(queued, db.sales().outboxCount())

            now = ZonedDateTime.of(2026, 12, 14, 3, 59, 0, 0, jayapura).toInstant().toEpochMilli()
            val shift2 = sales.openShift("st1", 100_000).ok()
            assertEquals("2026-12-13", shift2.businessDate)
            assertEquals(shift2.id, db.sales().order(o5.id)!!.shiftId)
            val late = sales.addItem(null, "st1", roti(), emptyList()).ok()
            assertEquals("A1-261213-0005", sales.pay(late.id, PaymentMethod.Transfer, late.total, "", "st1").ok().order.receiptNo)
            now = ZonedDateTime.of(2026, 12, 14, 4, 0, 0, 0, jayapura).toInstant().toEpochMilli()
            val early = sales.addItem(null, "st1", roti(), emptyList()).ok()
            assertEquals("A1-261214-0001", sales.pay(early.id, PaymentMethod.CardDebit, early.total, "", "st1").ok().order.receiptNo)
        }
}
