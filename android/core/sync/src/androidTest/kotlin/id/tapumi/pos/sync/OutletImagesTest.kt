package id.tapumi.pos.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The static QRIS works offline once downloaded, and a replaced one is never shown again. */
@RunWith(AndroidJUnit4::class)
class OutletImagesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val dir = File(context.cacheDir, "outlet-images-test")
    private lateinit var db: PosDatabase
    private lateinit var images: OutletImages

    @Before
    fun setUp() {
        dir.deleteRecursively()
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, PosDatabase::class.java).build()
        images = OutletImages(dir, db, PosApi(server.url("/").toString().trimEnd('/'), { "tok" }, "test"))
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
        dir.deleteRecursively()
    }

    private fun hash(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun settings(qris: String) =
        OutletSettingsEntity(
            outletId = "o1", name = "Senja", edition = "counter", timezone = "Asia/Jakarta", businessDayStartsAt = "04:00",
            taxRateBp = 0, taxLabel = "PBJT", taxInclusive = false, serviceRateBp = 0, serviceTaxable = false,
            updatedAtMillis = 1, qrisImageHash = qris
        )

    private fun answer(
        hash: String,
        bytes: ByteArray
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .body("""{"contentType":"image/png","hash":"$hash","data":"${Base64.getEncoder().encodeToString(bytes)}"}""")
            .build()
    )

    @Test
    fun downloadsOnceAndForgetsTheReplacedImage() =
        runBlocking {
            val old = byteArrayOf(1, 2, 3)
            db.outletSettings().upsert(settings(hash(old)))
            answer(hash(old), old)
            images.download()
            images.download()
            assertEquals(1, server.requestCount)
            assertArrayEquals(old, images.files.first().qris!!.readBytes())

            // the owner replaced it and the download fails: better no QRIS than the wrong account
            db.outletSettings().upsert(settings(hash(byteArrayOf(9))))
            server.enqueue(MockResponse.Builder().code(500).build())
            images.download()
            assertNull(images.current().qris)
            assertEquals(0, dir.listFiles()!!.size)
        }

    @Test
    fun rejectsBytesThatDoNotMatchTheHash() =
        runBlocking {
            val wanted = hash(byteArrayOf(1))
            db.outletSettings().upsert(settings(wanted))
            answer(wanted, byteArrayOf(2))
            images.download()
            assertNull(images.current().qris)
        }
}
