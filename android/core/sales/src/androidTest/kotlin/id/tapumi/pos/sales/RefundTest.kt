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
import id.tapumi.pos.order.PaymentMethod
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Refund rules of docs/ORDERS.md, offline on a real SQLite database. */
@RunWith(AndroidJUnit4::class)
class RefundTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private var now = ZonedDateTime.of(2026, 12, 13, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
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
            sales = Sales(db, Clock { now })
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "o1",
                    name = "Senja",
                    edition = "counter",
                    timezone = "Asia/Jakarta",
                    businessDayStartsAt = "04:00",
                    taxRateBp = 1000,
                    taxLabel = "PBJT",
                    taxInclusive = false,
                    serviceRateBp = 500,
                    serviceTaxable = true,
                    updatedAtMillis = 1,
                    cashRoundingUnit = 500,
                    cashRoundingMode = "down",
                    paymentMethods = "cash,qris_static"
                )
            )
        }

    @After
    fun tearDown() = db.close()

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    private fun <T> Sales.Result<T>.reason() = (this as Sales.Result.Refused).reason

    /** 2 kopi with service + roti: total 74.250, paid 74.000 in cash after rounding. */
    private suspend fun paidOrder(): OrderEntity {
        val kopi = CartItem("i1", "v1", "Kopi Susu", "Large", "Kopi", 25_000, true, true, qty = 2)
        val o = sales.addItem(null, "st1", kopi, emptyList()).ok()
        sales.addItem(o.id, "st1", CartItem("i2", "v2", "Roti", "", "Roti", 15_000, true, false), emptyList()).ok()
        return sales.pay(o.id, PaymentMethod.Cash, 100_000, "", "st1").ok().order
    }

    private suspend fun give(
        orderId: String,
        what: RefundWhat,
        method: PaymentMethod = PaymentMethod.Cash,
        reason: String = "Salah pesanan",
        approver: String? = "mgr1"
    ) = sales.refund(orderId, what, method, "", reason, "st1", approver)

    @Test
    fun itemsComeBackOnceAndTheOrderStays() =
        runBlocking {
            sales.openShift("st1", 100_000).ok()
            val order = paidOrder()
            val before = db.sales().order(order.id)
            val (kopi, roti) = db.sales().lines(order.id).map { it.id }
            val one = RefundWhat.Items(mapOf(kopi to 1L))

            assertEquals(Sales.Reason.ReasonRequired, give(order.id, one, reason = " ").reason())
            assertEquals(Sales.Reason.NotManager, give(order.id, one, approver = null).reason())
            assertEquals(Sales.Reason.MethodDisabled, give(order.id, one, PaymentMethod.Transfer).reason())
            assertEquals(Sales.Reason.InvalidAmount, give(order.id, RefundWhat.Items(emptyMap())).reason())
            assertEquals(Sales.Reason.MoreThanRefundable, give(order.id, RefundWhat.Items(mapOf(kopi to 3L))).reason())
            assertEquals(Sales.Reason.MoreThanRefundable, give(order.id, RefundWhat.Items(mapOf("other" to 1L))).reason())

            val outbox = db.sales().outboxCount()
            val first = give(order.id, one).ok()
            // refund and its override, in the same transaction
            assertEquals(outbox + 2, db.sales().outboxCount())
            assertEquals("refund", db.sales().overrides().last().action)
            assertEquals(Sales.Reason.MoreThanRefundable, give(order.id, RefundWhat.Items(mapOf(kopi to 2L))).reason())
            val rest = give(order.id, RefundWhat.Items(mapOf(kopi to 1L, roti to 1L))).ok()

            assertEquals(74_000L, first.amount + rest.amount)
            assertEquals(rest.amount, db.sales().refundLines(rest.id).sumOf { it.amount })
            assertEquals(0L, sales.refundable(order.id)!!.left)
            assertEquals(Sales.Reason.MoreThanRefundable, give(order.id, RefundWhat.Amount(1)).reason())
            assertEquals(before, db.sales().order(order.id))
            assertEquals(mapOf(order.id to 74_000L), sales.observeRefunded().first())
        }

    @Test
    fun amountRefundLimitsLaterItems() =
        runBlocking {
            sales.openShift("st1", 100_000).ok()
            val order = paidOrder()
            assertEquals(Sales.Reason.MoreThanRefundable, give(order.id, RefundWhat.Amount(74_001)).reason())
            assertEquals(Sales.Reason.InvalidAmount, give(order.id, RefundWhat.Amount(0)).reason())
            give(order.id, RefundWhat.Amount(70_000)).ok()
            val all = db.sales().lines(order.id).associate { it.id to it.qty }
            val last = give(order.id, RefundWhat.Items(all)).ok()
            assertEquals(4_000L, last.amount)
            assertEquals(4_000L, db.sales().refundLines(last.id).sumOf { it.amount })
        }

    @Test
    fun cashComesOutOfTheShiftOpenNow() =
        runBlocking {
            sales.openShift("st1", 100_000).ok()
            val order = paidOrder()
            sales.closeShift("st1", 174_000, "").ok()
            assertEquals(Sales.Reason.NoOpenShift, give(order.id, RefundWhat.Amount(10_000)).reason())

            now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
            val today = sales.openShift("st1", 50_000).ok()
            val refund = give(order.id, RefundWhat.Amount(10_000)).ok()
            assertEquals("2026-12-14", refund.businessDate)
            // a non-cash refund leaves the drawer alone
            give(order.id, RefundWhat.Amount(5_000), PaymentMethod.QrisStatic).ok()
            val summary = sales.shiftSummary(today.id)!!
            assertEquals(40_000L, summary.expectedCash)
            assertEquals(10_000L, summary.cashRefunds)
            assertEquals(2, summary.refunds)
            assertEquals(15_000L, summary.refundTotal)

            // yesterday's receipt is found from today's shift, by number and by any case
            assertEquals(emptyList<OrderEntity>(), sales.observeClosedOrders(today.id).first())
            assertEquals(order.id, sales.observeHistory("a1-261213").first().single().id)
            assertEquals(0, sales.observeHistory("%").first().size)
        }

    @Test
    fun onlyPaidOrdersCanBeRefunded() =
        runBlocking {
            sales.openShift("st1", 0).ok()
            val o = sales.addItem(null, "st1", CartItem("i2", "v2", "Roti", "", "Roti", 15_000, true, false), emptyList()).ok()
            assertNull(sales.refundable(o.id))
            assertEquals(Sales.Reason.NotPaid, give(o.id, RefundWhat.Amount(1_000)).reason())
            assertEquals(Sales.Reason.OrderNotFound, give("none", RefundWhat.Amount(1_000)).reason())
        }
}
