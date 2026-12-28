package id.tapumi.pos.sales

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.PinLockout
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.PosDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** docs/AUTH.md: five wrong PINs lock the staff member and are reported once. */
@RunWith(AndroidJUnit4::class)
class PinLockoutsTest {
    private val db =
        Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java).build()
    private val lockouts = PinLockouts(db, Clock { 1_000 })

    @After
    fun tearDown() = db.close()

    @Test
    fun onlyTheFifthFailureIsReported() =
        runBlocking {
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, false))
            repeat(PinLockout.MAX_FAILURES - 1) { assertFalse(PinLockout.isLocked(lockouts.failed("s1", 1_000), 1_000)) }
            assertEquals(0, db.sales().outboxCount())
            assertTrue(PinLockout.isLocked(lockouts.failed("s1", 1_000), 1_000))

            val row = db.outbox().all().single()
            assertEquals("pin_lockout", row.entity)
            assertTrue(row.payloadJson, row.payloadJson.contains("\"staffId\":\"s1\""))
            assertEquals(1_000 + PinLockout.LOCK_MILLIS, lockouts.state("s1")!!.lockedUntilMillis)
        }
}
