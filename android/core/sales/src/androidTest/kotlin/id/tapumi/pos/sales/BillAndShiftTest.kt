package id.tapumi.pos.sales

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.DiscountPresetEntity
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.SalesGuards
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.order.PaymentMethod
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Presets, Move table, Split bill (docs/ORDERS.md) and shift corrections (docs/PAYMENTS.md) on a real SQLite database. */
@RunWith(AndroidJUnit4::class)
class BillAndShiftTest {
    private var now = 1_797_000_000_000L
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales

    @Before
    fun setUp() =
        runBlocking {
            db =
                Room
                    .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java)
                    .addCallback(SalesGuards.callback)
                    .build()
            sales = Sales(db, Clock { now++ })
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "o1", name = "Senja", edition = "counter", timezone = "Asia/Jakarta", businessDayStartsAt = "04:00",
                    taxRateBp = 1000, taxLabel = "PBJT", taxInclusive = false, serviceRateBp = 0, serviceTaxable = false,
                    updatedAtMillis = 1, counterPreset = "kitchen", manualDiscountLimitBp = 0
                )
            )
            db.catalog().upsertDiscountPresets(
                listOf(
                    DiscountPresetEntity("p10", "Promo Senin", "percent", 1_000, "order", 0),
                    DiscountPresetEntity("pcup", "Bawa tumbler", "amount", 3_000, "line", 1)
                )
            )
            sales.openShift("st1", 100_000).ok()
            Unit
        }

    @After
    fun tearDown() = db.close()

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    private fun <T> Sales.Result<T>.reason() = (this as Sales.Result.Refused).reason

    private val gula = ChosenModifier("g1", "Topping", "m1", "Boba", 5_000)

    /** 3 kopi with Boba at 25.000 and 1 roti at 15.000: gross 90.000. */
    private suspend fun cart(): OrderEntity {
        val kopi = CartItem("i1", "v1", "Kopi Susu", "Large", "Kopi", 20_000, true, true, listOf(gula), qty = 3)
        val group = id.tapumi.pos.order.ModifierGroup(
            "g1",
            "Topping",
            0,
            1,
            listOf(id.tapumi.pos.order.ModifierOption("m1", "Boba", 5_000, true))
        )
        val o = sales.addItem(null, "st1", kopi, listOf(group)).ok()
        return sales.addItem(o.id, "st1", CartItem("i2", "v2", "Roti", "", "Roti", 15_000, true, true), emptyList()).ok()
    }

    private suspend fun lines(id: String) = db.sales().lines(id)

    @Test
    fun presetsNeedNoPinAndLeaveTheirName() =
        runBlocking {
            val o = cart()
            val manual = Discount(DiscountKind.Percent, 1_000)
            assertEquals(Sales.Reason.NotManager, sales.setOrderDiscount(o.id, manual, "st1", null).reason())

            val off = sales.applyPreset(o.id, null, "p10").ok()
            assertEquals(9_000L, off.discountTotal)
            assertEquals("Promo Senin", off.orderDiscountName)
            assertNull(off.orderDiscountApprovedBy)
            assertEquals(0, db.sales().overrides().size)

            val roti = lines(o.id).last()
            sales.applyPreset(o.id, roti.id, "pcup").ok()
            assertEquals(3_000L, lines(o.id).last().lineDiscount)
            assertEquals("Bawa tumbler", lines(o.id).last().discountName)

            // the wrong scope and a preset the owner removed are refused
            assertEquals(Sales.Reason.PresetGone, sales.applyPreset(o.id, null, "pcup").reason())
            db.catalog().deleteDiscountPresets(listOf("p10"))
            assertEquals(Sales.Reason.PresetGone, sales.applyPreset(o.id, null, "p10").reason())
            // what was already given stays, and a manual discount drops the preset's name
            assertEquals("Promo Senin", db.sales().order(o.id)!!.orderDiscountName)
            assertEquals("", sales.setOrderDiscount(o.id, manual, "st1", "mgr1").ok().orderDiscountName)
        }

    @Test
    fun movingATableTellsTheKitchenOnce() =
        runBlocking {
            val o = cart()
            assertEquals(Sales.Reason.OrderFinal, sales.moveBill(o.id, "Meja 5").reason())
            sales.setOrderInfo(o.id, "dine_in", "Meja 3").ok()
            val saved = sales.saveOpenBill(o.id).ok().order
            assertEquals(Sales.Reason.NameRequired, sales.moveBill(o.id, " ").reason())

            val outbox = db.sales().outboxCount()
            val moved = sales.moveBill(o.id, " Meja 5 ").ok()
            assertEquals("Meja 5", moved.order.customerName)
            assertEquals(saved.receiptNo, moved.order.receiptNo)
            assertEquals(Sales.KitchenSend.Kind.Moved, moved.kitchen!!.kind)
            assertEquals("#1 Meja 3", moved.kitchen!!.from)
            assertEquals(listOf(3L, 1L), moved.kitchen!!.lines.map { it.qty })
            assertEquals(outbox + 1, db.sales().outboxCount())

            assertNull(sales.moveBill(o.id, "Meja 5").ok().kitchen)
            assertEquals(outbox + 1, db.sales().outboxCount())
        }

    @Test
    fun splitMovesPartOfALineAndBothBillsArePaidApart() =
        runBlocking {
            val o = cart()
            sales.setOrderInfo(o.id, "dine_in", "Meja 3").ok()
            val whole = sales.saveOpenBill(o.id).ok().order
            // one more kopi the kitchen does not have yet
            val (kopi, roti) = lines(o.id)
            sales.setQty(kopi.id, o.id, 4).ok()

            val split = sales.splitBill(o.id, mapOf(kopi.id to 1L, roti.id to 1L), "Budi", "st1").ok()
            assertEquals(OrderEntity.OPEN, split.bill.status)
            assertEquals("Budi", split.bill.customerName)
            assertEquals("Meja 3", split.source.customerName)
            assertEquals(whole.receiptNo, split.source.receiptNo)
            assertNotEquals(whole.receiptNo, split.bill.receiptNo)
            assertEquals(listOf(40_000L, 75_000L), listOf(split.bill.gross, split.source.gross))

            val moved = lines(split.bill.id)
            assertEquals(listOf(1L, 1L), moved.map { it.qty })
            assertEquals(emptySet<String>(), moved.map { it.id }.toSet() intersect setOf(kopi.id, roti.id))
            assertEquals(listOf("Boba"), db.sales().modifiers(split.bill.id).map { it.name })
            assertEquals(listOf(3L), lines(o.id).map { it.qty })
            assertEquals(1, db.sales().modifiers(o.id).size)
            assertEquals(Sales.KitchenSend.Kind.Moved, split.kitchen!!.kind)
            assertEquals("#1 Meja 3", split.kitchen!!.from)
            assertEquals(listOf(1L, 1L), split.kitchen!!.lines.map { it.qty })

            // three kopi were sent and one was not: over both bills the kitchen gets exactly that one
            val first = sales.pay(split.bill.id, PaymentMethod.Cash, 100_000, "", "st1").ok()
            assertNull(first.kitchen)
            assertEquals(44_000L, first.order.total)
            val second = sales.pay(o.id, PaymentMethod.Cash, 100_000, "", "st1").ok()
            assertEquals(listOf(1L), second.kitchen!!.lines.map { it.qty })
            assertEquals(82_500L, second.order.total)
        }

    @Test
    fun splitSharesRupiahDiscountsWithoutLosingARupiah() =
        runBlocking {
            val o = cart()
            val (kopi, _) = lines(o.id)
            sales.setLineDiscount(kopi.id, o.id, Discount(DiscountKind.Amount, 10_000), "st1", "mgr1").ok()
            val whole = sales.setOrderDiscount(o.id, Discount(DiscountKind.Amount, 7_777), "st1", "mgr1").ok()
            assertEquals(17_777L, whole.discountTotal)

            val split = sales.splitBill(o.id, mapOf(kopi.id to 1L), "", "st1").ok()
            assertEquals(3_333L, lines(split.bill.id).single().lineDiscount)
            assertEquals(6_667L, lines(o.id).first().lineDiscount)
            assertEquals(17_777L, split.source.discountTotal + split.bill.discountTotal)
            // a cart that was never saved stays a cart; only the new bill has a number
            assertEquals(OrderEntity.DRAFT, split.source.status)
            assertNull(split.source.receiptNo)
            assertNull(split.kitchen)
        }

    @Test
    fun percentDiscountGoesWithBothBills() =
        runBlocking {
            val o = cart()
            sales.applyPreset(o.id, null, "p10").ok()
            val roti = lines(o.id).last()
            val split = sales.splitBill(o.id, mapOf(roti.id to 1L), "", "st1").ok()
            assertEquals(listOf(1_500L, 7_500L), listOf(split.bill.discountTotal, split.source.discountTotal))
            assertEquals("Promo Senin", split.bill.orderDiscountName)
        }

    @Test
    fun splitRefusesWhatWouldBreakABill() =
        runBlocking {
            val o = cart()
            val all = lines(o.id).associate { it.id to it.qty }
            val kopi = lines(o.id).first().id
            assertEquals(Sales.Reason.SplitNothing, sales.splitBill(o.id, mapOf(kopi to 0L), "", "st1").reason())
            assertEquals(Sales.Reason.SplitEverything, sales.splitBill(o.id, all, "", "st1").reason())
            assertEquals(Sales.Reason.InvalidAmount, sales.splitBill(o.id, mapOf(kopi to 4L), "", "st1").reason())
            assertEquals(Sales.Reason.InvalidAmount, sales.splitBill(o.id, mapOf("other" to 1L), "", "st1").reason())
            // a part payment can only come from an older app version; its money must not be split or voided away
            val shift = db.sales().openShift()!!.id
            db.sales().insertPayment(PaymentEntity("old", o.id, shift, "qris_static", 10_000, 10_000, 0, "", "st1", 1))
            assertEquals(Sales.Reason.PartlyPaid, sales.splitBill(o.id, mapOf(kopi to 1L), "", "st1").reason())
            assertEquals(Sales.Reason.PartlyPaid, sales.void(o.id, "salah", "st1", "mgr1").reason())
            assertTrue(db.sales().openBills().isEmpty())
        }

    @Test
    fun correctionIsRecordedApartFromTheClosedShift() =
        runBlocking {
            val open = db.sales().openShift()!!
            assertEquals(Sales.Reason.ShiftNotClosed, sales.adjustShift(open.id, 1, "Salah hitung", "st1", "mgr1").reason())
            sales.closeShift("st1", 95_000, "Kurang").ok()
            val closed = db.sales().shift(open.id)

            assertEquals(Sales.Reason.ReasonRequired, sales.adjustShift(open.id, 99_000, " ", "st1", "mgr1").reason())
            assertEquals(Sales.Reason.NothingToCorrect, sales.adjustShift(open.id, 95_000, "Sama", "st1", "mgr1").reason())
            assertEquals(Sales.Reason.NotManager, sales.adjustShift(open.id, 99_000, "Salah hitung", "st1", null).reason())

            val outbox = db.sales().outboxCount()
            assertEquals(4_000L, sales.adjustShift(open.id, 99_000, "Salah hitung", "st1", "mgr1").ok().amount)
            assertEquals(outbox + 2, db.sales().outboxCount())
            assertEquals("shift_adjustment", db.sales().overrides().last().action)
            // a second correction counts from the corrected figure
            assertEquals(1_000L, sales.adjustShift(open.id, 100_000, "Ada di laci kecil", "st1", "mgr1").ok().amount)

            assertEquals(closed, db.sales().shift(open.id))
            val row = sales.observeClosedShifts().first().single()
            assertEquals(100_000L, row.counted)
            assertEquals(0L, row.difference)
            assertEquals(-5_000L, row.shift.difference)
            assertThrows(android.database.sqlite.SQLiteException::class.java) {
                db.openHelper.writableDatabase.execSQL("UPDATE shift_adjustments SET amount = 1")
            }
            Unit
        }
}
