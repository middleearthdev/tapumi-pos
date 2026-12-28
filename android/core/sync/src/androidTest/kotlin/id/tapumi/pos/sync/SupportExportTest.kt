package id.tapumi.pos.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OutboxEntity
import id.tapumi.pos.db.PosDatabase
import java.security.KeyPairGenerator
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SupportExportTest {
    private val db =
        Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java).build()
    private val pem =
        KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair().public.encoded.let {
            "-----BEGIN PUBLIC KEY-----\n${Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(it)}\n-----END PUBLIC KEY-----\n"
        }
    private val export = SupportExport(db, Clock { 1_796_094_000_000 }, "0.1.0") { pem }

    @After
    fun tearDown() = db.close()

    @Test
    fun holdsPendingAndRefusedRowsAndLeavesThemInPlace() =
        runBlocking {
            db.device().upsert(DeviceIdentityEntity("d1", "Kasir 1", "A1", "o1", 1, revoked = true))
            db.sales().insertOutbox(OutboxEntity("x1", "order", "or1", """{"customerName":"Budi"}""", 1))
            db.sales().insertOutbox(OutboxEntity("x2", "order", "or2", "broken", 2, 1, "payload_invalid"))

            val rows = Json.parseToJsonElement(export.content()).jsonObject.getValue("outbox").jsonArray.map { it.jsonObject }
            assertEquals(listOf("x1", "x2"), rows.map { it.getValue("id").jsonPrimitive.content })
            assertEquals("broken", rows[1].getValue("payload").jsonPrimitive.content)

            val sealed = export.build()
            assertEquals("TPX1", String(sealed.copyOf(4)))
            assertFalse(String(sealed, Charsets.ISO_8859_1).contains("Budi"))
            assertEquals(2, db.outbox().all().size)
            assertTrue(export.fileName(), Regex("tapumipos-A1-\\d{8}-\\d{6}\\.tpx").matches(export.fileName()))
        }
}
