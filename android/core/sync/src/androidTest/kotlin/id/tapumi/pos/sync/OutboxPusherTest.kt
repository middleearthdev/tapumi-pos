package id.tapumi.pos.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.SalesGuards
import id.tapumi.pos.db.SyncStates
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.sales.CartItem
import id.tapumi.pos.sales.RefundWhat
import id.tapumi.pos.sales.Sales
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** docs/OFFLINE_SYNC.md → Test wajib: repeated and interrupted pushes leave one copy of every sale on the server. */
@RunWith(AndroidJUnit4::class)
class OutboxPusherTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var now = Instant.parse("2026-12-01T03:00:00Z").toEpochMilli()
    private val clock = Clock { now++ }
    private val server = MockWebServer()
    private val fake = FakeServer()
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales
    private lateinit var pusher: OutboxPusher

    /** Stores like the real server: by entity id, final rows answer duplicate. */
    private class FakeServer : Dispatcher() {
        val stored = mutableMapOf<String, String>()
        val received = mutableListOf<String>()
        var dropReplies = 0
        var rejectEntity: String? = null
        var serverTime = "2026-12-01T03:00:00Z"

        override fun dispatch(request: RecordedRequest): MockResponse {
            val items = Json.parseToJsonElement(request.body!!.utf8()).jsonObject["items"]!!.jsonArray
            val results =
                items.map { el ->
                    val item = el.jsonObject
                    val entity = item["entity"]!!.jsonPrimitive.content
                    val key = if (entity == "cash_movement") "cashMovement" else entity
                    val body = item[key]!!.jsonObject
                    val id = body["id"]!!.jsonPrimitive.content
                    received += entity
                    val final =
                        when (entity) {
                            "order" -> body["status"]!!.jsonPrimitive.content != "open"
                            "shift" -> body["closedAtMillis"]?.jsonPrimitive?.content.let { it != null && it != "null" }
                            else -> true
                        }
                    val status =
                        when {
                            entity == rejectEntity -> "rejected"
                            stored[id] == "final" -> "duplicate"
                            else -> "accepted".also { stored[id] = if (final) "final" else "open" }
                        }
                    val code = if (status == "rejected") ""","code":"validation_failed"""" else ""
                    """{"id":"${item["id"]!!.jsonPrimitive.content}","status":"$status"$code}"""
                }
            val reply =
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"results":[${results.joinToString(",")}],"serverTime":"$serverTime"}""")
            // the server stored the batch but the device never hears back
            if (dropReplies > 0) {
                dropReplies--
                reply.onResponseStart(SocketEffect.CloseSocket())
            }
            return reply.build()
        }
    }

    @Before
    fun setUp() =
        runBlocking {
            server.dispatcher = fake
            server.start()
            db =
                Room
                    .inMemoryDatabaseBuilder(context, PosDatabase::class.java)
                    .addCallback(SalesGuards.callback)
                    .build()
            sales = Sales(db, clock)
            pusher = OutboxPusher(db, PosApi(server.url("/").toString().trimEnd('/'), { "tok" }, "test"), clock)
            db.device().upsert(
                DeviceIdentityEntity(
                    "0193b6a0-0000-7000-8000-0000000000d1",
                    "Kasir 1",
                    "A1",
                    "0193b6a0-0000-7000-8000-0000000000a1",
                    1,
                    false
                )
            )
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "0193b6a0-0000-7000-8000-0000000000a1",
                    name = "Senja",
                    edition = "counter",
                    timezone = "Asia/Jakarta",
                    businessDayStartsAt = "04:00",
                    taxRateBp = 1000,
                    taxLabel = "PBJT",
                    taxInclusive = false,
                    serviceRateBp = 0,
                    serviceTaxable = false,
                    updatedAtMillis = 1,
                    cashRoundingUnit = 0,
                    cashRoundingMode = "none",
                    manualDiscountLimitBp = 1000,
                    cashOutLimit = 50_000
                )
            )
        }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private val staff = "0193b6a0-0000-7000-8000-000000000051"

    private fun kopi() =
        CartItem(
            "0193b6a0-0000-7000-8000-0000000000e1",
            "0193b6a0-0000-7000-8000-0000000000f1",
            "Kopi Susu",
            "Regular",
            "Kopi",
            25_000,
            true,
            true
        )

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    /** Opens a shift, sells two coffees for cash and closes the shift: shift, order, shift in the outbox. */
    private suspend fun sellADay(): String {
        sales.openShift(staff, 100_000).ok()
        val o = sales.addItem(null, staff, kopi().copy(qty = 2), emptyList()).ok()
        sales.pay(o.id, PaymentMethod.Cash, 60_000, "", staff).ok()
        sales.closeShift(staff, 155_000, "").ok()
        return o.id
    }

    @Test
    fun pushesTheDayOnceAndMarksItSynced() =
        runBlocking {
            val orderId = sellADay()
            assertEquals(3, pusher.pending.first())

            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(listOf("shift", "order", "shift"), fake.received)
            assertEquals(0, pusher.pending.first())
            assertEquals(SyncStates.SYNCED, db.sales().order(orderId)!!.syncState)

            // nothing left: a second run sends nothing
            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(3, fake.received.size)
        }

    @Test
    fun refundFollowsItsSaleAndIsMarkedSynced() =
        runBlocking {
            sales.openShift(staff, 100_000).ok()
            val o = sales.addItem(null, staff, kopi(), emptyList()).ok()
            sales.pay(o.id, PaymentMethod.Cash, 27_500, "", staff).ok()
            val refund = sales.refund(o.id, RefundWhat.Amount(5_000), PaymentMethod.Cash, "", "Salah pesanan", staff, staff).ok()

            assertEquals(SyncState.Idle, pusher.push())
            assertTrue(fake.received.toString(), fake.received.indexOf("order") < fake.received.indexOf("refund"))
            assertEquals(0, pusher.pending.first())
            assertEquals(SyncStates.SYNCED, db.sales().refund(refund.id)!!.syncState)
        }

    @Test
    fun lostReplyIsRetriedWithoutDuplicates() =
        runBlocking {
            sellADay()
            fake.dropReplies = 1
            // OkHttp may retry the dropped call itself; either way the next run finishes the outbox
            pusher.push()
            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(0, pusher.pending.first())
            // the server saw every row twice but stored each once
            assertEquals(6, fake.received.size)
            assertEquals(2, fake.stored.size)
        }

    @Test
    fun rejectedRowStaysOnTheDeviceAndIsNotResent() =
        runBlocking {
            val orderId = sellADay()
            fake.rejectEntity = "order"
            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(0, pusher.pending.first())
            assertEquals(1, pusher.failed.first())
            assertEquals(SyncStates.FAILED, db.sales().order(orderId)!!.syncState)
            // the sale still counts in the local shift summary
            assertEquals(1, db.sales().shiftTotals(db.sales().order(orderId)!!.shiftId).paidOrders)

            fake.rejectEntity = null
            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(3, fake.received.size)
        }

    @Test
    fun rejectedRowsCanBeSentAgainByHand() =
        runBlocking {
            val orderId = sellADay()
            fake.rejectEntity = "order"
            pusher.push()
            val rejected = pusher.rejected.first().single()
            assertEquals("validation_failed", rejected.lastError)
            assertEquals(db.sales().order(orderId)!!.receiptNo, rejected.receiptNo)

            fake.rejectEntity = null
            pusher.retryRejected()
            assertEquals(SyncStates.PENDING, db.sales().order(orderId)!!.syncState)
            assertEquals(SyncState.Idle, pusher.push())
            assertEquals(0, pusher.failed.first())
            assertEquals(SyncStates.SYNCED, db.sales().order(orderId)!!.syncState)
        }

    @Test
    fun revokedDeviceStillSendsItsSales() =
        runBlocking {
            sellADay()
            db.device().markRevoked()
            assertEquals(SyncState.Revoked, pusher.push())
            assertEquals(3, fake.received.size)
            assertEquals(0, pusher.pending.first())
        }

    @Test
    fun recordsClockSkewFromServerTime() =
        runBlocking {
            assertNull(pusher.clockSkewMillis.first())
            sellADay()
            fake.serverTime = "2026-12-01T02:50:00Z"
            pusher.push()
            assertEquals(true, OutboxPusher.skewed(pusher.clockSkewMillis.first()))
        }
}
