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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Open bill and the kitchen: add-on tickets for new items, BATAL plus manager PIN for items already sent. */
@RunWith(AndroidJUnit4::class)
class KitchenTicketsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var now = 1_765_600_000_000L
    private val clock = Clock { now++ }
    private lateinit var db: PosDatabase
    private lateinit var sales: Sales

    private fun setUp(preset: String) {
        runBlocking {
            db = Room.inMemoryDatabaseBuilder(context, PosDatabase::class.java).addCallback(SalesGuards.callback).build()
            sales = Sales(db, clock)
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            db.outletSettings().upsert(
                OutletSettingsEntity(
                    outletId = "o1", name = "Senja", edition = "counter", timezone = "Asia/Jakarta", businessDayStartsAt = "04:00",
                    taxRateBp = 0, taxLabel = "PBJT", taxInclusive = false, serviceRateBp = 0, serviceTaxable = false,
                    updatedAtMillis = 1, counterPreset = preset
                )
            )
            sales.openShift("st1", 0)
        }
    }

    @Before
    fun kitchen() {
        setUp("kitchen")
    }

    @After
    fun tearDown() = db.close()

    private fun <T> Sales.Result<T>.ok(): T = (this as Sales.Result.Ok<T>).value

    private fun <T> Sales.Result<T>.reason() = (this as Sales.Result.Refused).reason

    private fun kopi(qty: Long = 1) = CartItem("i1", "v1", "Kopi Susu", "Regular", "Kopi", 20_000, true, true, emptyList(), qty)

    private fun roti() = CartItem("i2", "v2", "Roti Bakar", "", "Roti", 15_000, true, true)

    @Test
    fun openBillSendsOnlyWhatIsNew() =
        runBlocking {
            val o = sales.addItem(null, "st1", kopi(2), emptyList()).ok()
            val first = sales.saveOpenBill(o.id).ok().kitchen!!
            assertEquals(Sales.KitchenSend.Kind.New, first.kind)
            assertEquals(listOf(2L), first.lines.map { it.qty })

            // saving again with nothing new prints nothing
            assertNull(sales.saveOpenBill(o.id).ok().kitchen)

            // one more coffee and a new item: the add-on ticket has just those
            sales.addItem(o.id, "st1", kopi(1), emptyList()).ok()
            sales.addItem(o.id, "st1", roti(), emptyList()).ok()
            val add = sales.saveOpenBill(o.id).ok().kitchen!!
            assertEquals(Sales.KitchenSend.Kind.Add, add.kind)
            assertEquals(listOf("Kopi Susu" to 1L, "Roti Bakar" to 1L), add.lines.map { it.name to it.qty })

            // an item added after the last save goes out when the bill is paid
            sales.addItem(o.id, "st1", roti(), emptyList()).ok()
            val paid = sales.pay(o.id, PaymentMethod.Cash, 100_000, "", "st1").ok()
            assertEquals(Sales.KitchenSend.Kind.Add, paid.kitchen!!.kind)
            assertEquals(listOf("Roti Bakar" to 1L), paid.kitchen!!.lines.map { it.name to it.qty })
        }

    @Test
    fun sentItemsNeedAManagerAndPrintBatal() =
        runBlocking {
            val o = sales.addItem(null, "st1", kopi(3), emptyList()).ok()
            sales.saveOpenBill(o.id).ok()
            val line = db.sales().lines(o.id).single()

            // plain quantity edits cannot take back what the kitchen has
            assertEquals(Sales.Reason.SentToKitchen, sales.setQty(line.id, o.id, 2).reason())
            assertEquals(Sales.Reason.SentToKitchen, sales.setQty(line.id, o.id, 0).reason())
            // going up is still an ordinary edit
            sales.setQty(line.id, o.id, 4).ok()

            assertEquals(Sales.Reason.ReasonRequired, sales.voidSentItem(line.id, o.id, 1, " ", "st1", "mgr1").reason())
            assertEquals(Sales.Reason.NotManager, sales.voidSentItem(line.id, o.id, 1, "Salah input", "st1", null).reason())
            val batal = sales.voidSentItem(line.id, o.id, 1, "Salah input", "st1", "mgr1").ok()
            assertEquals(Sales.KitchenSend.Kind.Void, batal.kind)
            // 3 were sent, 1 stays: the kitchen cancels 2
            assertEquals(2L, batal.lines.single().qty)
            val kept = db.sales().lines(o.id).single()
            assertEquals(1L, kept.qty)
            assertEquals(1L, kept.kitchenQty)
            assertEquals(20_000L, db.sales().order(o.id)!!.total)
            assertEquals(1, db.sales().overrides().count { it.action == "void_item" && it.reason == "Salah input" })

            // removing the rest deletes the line
            assertEquals(1L, sales.voidSentItem(line.id, o.id, 0, "Pelanggan batal", "st1", "mgr1").ok().lines.single().qty)
            assertEquals(0, db.sales().lines(o.id).size)
        }

    @Test
    fun quickPresetHasNoKitchen() =
        runBlocking {
            db.close()
            setUp("quick")
            val o = sales.addItem(null, "st1", kopi(2), emptyList()).ok()
            assertNull(sales.saveOpenBill(o.id).ok().kitchen)
            val line = db.sales().lines(o.id).single()
            sales.setQty(line.id, o.id, 1).ok()
            assertEquals(OrderEntity.VOIDED, sales.void(o.id, "Pelanggan batal", "st1", null).ok()!!.status)
        }
}
