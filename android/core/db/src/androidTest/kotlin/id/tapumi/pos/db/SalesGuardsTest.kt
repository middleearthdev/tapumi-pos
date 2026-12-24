package id.tapumi.pos.db

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SalesGuardsTest {
    private lateinit var db: PosDatabase
    private val sales get() = db.sales()

    @Before
    fun open() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java)
                .addCallback(SalesGuards.callback)
                .build()
    }

    @After
    fun close() = db.close()

    private fun shift(
        id: String = "s1",
        closed: Long? = null
    ) = ShiftEntity(id, "o1", "d1", "st1", 1, 100_000, "2026-12-13", closedAtMillis = closed)

    private fun order(status: String) =
        OrderEntity(
            id = "ord1",
            shiftId = "s1",
            outletId = "o1",
            deviceId = "d1",
            staffId = "st1",
            status = status,
            orderType = "take_away",
            createdAtMillis = 1,
            updatedAtMillis = 1,
            total = 20_000
        )

    private fun line() = OrderLineEntity("l1", "ord1", 0, "i1", "v1", "Kopi", "", "Kopi", 20_000, 1, taxable = true, serviceApplies = true)

    private fun mustAbort(block: suspend () -> Unit) =
        runBlocking {
            try {
                block()
                fail("expected the guard to abort")
            } catch (_: SQLiteConstraintException) {
            }
        }

    @Test
    fun paidOrderCannotChange() =
        runBlocking {
            sales.insertShift(shift())
            sales.insertOrder(order(OrderEntity.DRAFT))
            sales.upsertLines(listOf(line()))
            sales.updateOrder(order(OrderEntity.PAID))
            mustAbort { sales.updateOrder(order(OrderEntity.PAID).copy(total = 1)) }
            mustAbort { sales.updateOrder(order(OrderEntity.OPEN)) }
            mustAbort { sales.deleteLine("l1") }
            mustAbort { sales.upsertLines(listOf(line().copy(id = "l2", position = 1))) }
            sales.setPrepStatus("ord1", "ready", 2)
            assertEquals("ready", sales.order("ord1")!!.prepStatus)
        }

    @Test
    fun paymentsAreAppendOnly() =
        runBlocking {
            sales.insertShift(shift())
            sales.insertOrder(order(OrderEntity.DRAFT))
            sales.insertPayment(PaymentEntity("p1", "ord1", "s1", "cash", 20_000, 50_000, 30_000, "", "st1", 1))
            mustAbort { db.openHelper.writableDatabase.execSQL("DELETE FROM payments") }
            mustAbort { db.openHelper.writableDatabase.execSQL("UPDATE payments SET amount = 1") }
        }

    @Test
    fun oneOpenShiftAndClosedShiftIsFinal() =
        runBlocking {
            sales.insertShift(shift())
            mustAbort { sales.insertShift(shift(id = "s2")) }
            val closed = shift().copy(closedAtMillis = 5, countedCash = 100_000, expectedCash = 100_000, difference = 0)
            sales.updateShift(closed)
            mustAbort { sales.updateShift(closed.copy(countedCash = 90_000)) }
            sales.insertShift(shift(id = "s2"))
        }

    @Test
    fun refundsNeedAPaidOrderAndAreAppendOnly() =
        runBlocking {
            val refund = RefundEntity("r1", "ord1", "s1", "o1", "d1", "2026-12-13", "cash", 5_000, "", "Salah", "st1", "mgr1", 3)
            sales.insertShift(shift())
            sales.insertOrder(order(OrderEntity.OPEN))
            mustAbort { sales.insertRefund(refund) }
            sales.updateOrder(order(OrderEntity.PAID))
            sales.insertRefund(refund)
            sales.insertRefundLines(listOf(RefundLineEntity("r1", "l1", 1, 5_000)))
            val raw = db.openHelper.writableDatabase
            mustAbort { raw.execSQL("UPDATE refunds SET amount = 1") }
            mustAbort { raw.execSQL("DELETE FROM refunds") }
            mustAbort { raw.execSQL("UPDATE refund_lines SET qty = 9") }
            mustAbort { raw.execSQL("DELETE FROM refund_lines") }
            db.outbox().setRefundState("r1", SyncStates.SYNCED)
            assertEquals(SyncStates.SYNCED, sales.refund("r1")!!.syncState)
        }
}
