package id.tapumi.pos.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.SalesGuards
import id.tapumi.pos.db.SyncStates
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.sales.RefundWhat
import id.tapumi.pos.sales.Sales
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** docs/ORDERS.md → Refund struk tablet lain: limits hold over all tablets and the local drawer only loses the refund. */
@RunWith(AndroidJUnit4::class)
class SaleLookupTest {
    private val server = MockWebServer()
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales
    private lateinit var lookup: SaleLookup

    private fun uid(n: Int) = "0193b6a0-0000-7000-8000-%012d".format(n)

    private fun refund(
        id: Int,
        qty: Int,
        amount: Int
    ) = """{"id":"${uid(id)}","orderId":"${uid(1)}","shiftId":"${uid(3)}","outletId":"${uid(90)}","deviceId":"${uid(92)}",
        "businessDate":"2026-12-01","method":"cash","amount":$amount,"reference":"","reason":"Salah pesanan","staffId":"${uid(4)}",
        "approvedByStaffId":"${uid(
        5
    )}","occurredAtMillis":1796100000000,"lines":[{"orderLineId":"${uid(2)}","qty":$qty,"amount":$amount}]}"""

    /** 2 kopi at 25.000 with 10% tax, sold on tablet B1. */
    private fun sale(vararg refunds: String) =
        """{"order":{"id":"${uid(1)}","shiftId":"${uid(3)}","outletId":"${uid(90)}","deviceId":"${uid(92)}","staffId":"${uid(4)}",
        "status":"paid","orderType":"take_away","customerName":"","receiptNo":"B1-261201-001","businessDate":"2026-12-01",
        "createdAtMillis":1796090000000,"closedAtMillis":1796090060000,"orderDiscountValue":0,"taxRateBp":1000,"taxLabel":"PBJT",
        "taxInclusive":false,"serviceRateBp":0,"serviceTaxable":false,"gross":50000,"discountTotal":0,"subtotal":50000,"service":0,
        "tax":5000,"total":55000,"roundingAmount":0,"voidReason":"","lines":[{"id":"${uid(2)}","position":0,"itemId":"${uid(6)}",
        "variantId":"${uid(7)}","itemName":"Kopi Susu","variantName":"Large","categoryName":"Kopi","unitPrice":25000,"qty":2,"note":"",
        "taxable":true,"serviceApplies":true,"discountValue":0,"gross":50000,"lineDiscount":0,"orderDiscount":0,"net":50000,
        "modifiers":[{"groupId":"${uid(8)}","modifierId":"${uid(9)}","groupName":"Gula","name":"Less","price":0}]}],
        "payments":[{"id":"${uid(10)}","shiftId":"${uid(3)}","method":"cash","amount":55000,"tendered":55000,"change":0,"reference":"",
        "staffId":"${uid(4)}","occurredAtMillis":1796090060000}]},"refunds":[${refunds.joinToString(",")}]}"""

    private fun reply(
        code: Int,
        body: String
    ) = server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())

    @Before
    fun setUp() =
        runBlocking {
            server.start()
            db =
                Room
                    .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java)
                    .addCallback(SalesGuards.callback)
                    .build()
            var now = 1_796_200_000_000L
            sales = Sales(db, Clock { now++ })
            lookup = SaleLookup(db, PosApi(server.url("/").toString().trimEnd('/'), { "tok" }, "test"))
            db.device().upsert(DeviceIdentityEntity(uid(91), "Kasir 1", "A1", uid(90), 1, false))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = uid(90), name = "Senja", edition = "counter", timezone = "Asia/Jakarta", businessDayStartsAt = "04:00",
                    taxRateBp = 0, taxLabel = "PBJT", taxInclusive = false, serviceRateBp = 0, serviceTaxable = false, updatedAtMillis = 1
                )
            )
            sales.openShift(uid(4), 100_000)
            Unit
        }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private suspend fun give(qty: Long) =
        sales.refund(uid(1), RefundWhat.Items(mapOf(uid(2) to qty)), PaymentMethod.Cash, "", "Salah pesanan", uid(4), uid(5))

    @Test
    fun saleOfAnotherTabletIsRefundedFromThisDrawer() =
        runBlocking {
            val shift = db.sales().openShift()!!.id
            val outbox = db.sales().outboxCount()
            reply(200, sale(refund(20, 1, 27_500)))
            assertEquals(SaleLookup.Result.Found(uid(1)), lookup.fetch(" b1-261201-001 "))
            assertEquals("/v1/device/sales?receiptNo=B1-261201-001", server.takeRequest().target)

            val order = db.sales().order(uid(1))!!
            assertEquals(OrderEntity.PAID, order.status)
            assertEquals(SyncStates.SYNCED, order.syncState)
            assertEquals(outbox, db.sales().outboxCount())
            assertEquals("Less", db.sales().modifiers(uid(1)).single().name)
            // found by the receipts search, but not a sale of this drawer
            assertEquals(1, sales.observeHistory("B1-261201-001").first().size)
            assertEquals(0L, sales.shiftSummary(shift)!!.cashSales)
            assertEquals(100_000L, sales.shiftSummary(shift)!!.expectedCash)

            // one of two already came back on the other tablet
            assertEquals(27_500L, sales.refundable(uid(1))!!.left)
            assertEquals(Sales.Reason.MoreThanRefundable, (give(2) as Sales.Result.Refused).reason)
            assertEquals(27_500L, (give(1) as Sales.Result.Ok).value.amount)
            assertEquals(72_500L, sales.shiftSummary(shift)!!.expectedCash)
        }

    @Test
    fun askingAgainOnlyAddsNewRefunds() =
        runBlocking {
            reply(200, sale())
            lookup.fetch("B1-261201-001")
            assertEquals(55_000L, sales.refundable(uid(1))!!.left)
            reply(200, sale(refund(20, 1, 27_500)))
            lookup.fetch("B1-261201-001")
            reply(200, sale(refund(20, 1, 27_500)))
            lookup.fetch("B1-261201-001")
            assertEquals(27_500L, sales.refundable(uid(1))!!.left)
            assertEquals(1, db.sales().payments(uid(1)).size)
        }

    @Test
    fun unknownReceiptAndNoInternetStoreNothing() =
        runBlocking {
            reply(404, """{"title":"Not Found","status":404,"code":"not_found"}""")
            assertEquals(SaleLookup.Result.NotFound, lookup.fetch("B1-261201-009"))
            reply(500, "{}")
            assertEquals(SaleLookup.Result.Failed, lookup.fetch("B1-261201-009"))
            server.close()
            assertEquals(SaleLookup.Result.Offline, lookup.fetch("B1-261201-001"))
            assertEquals(0, sales.observeHistory("").first().size)
        }
}
