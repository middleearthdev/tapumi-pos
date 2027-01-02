package id.tapumi.pos.sync

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PosApiTest {
    private val server = MockWebServer()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun api(token: String? = "tok") = PosApi(server.url("/").toString().trimEnd('/'), { token }, "0.1.0")

    @Test
    fun sendsTokenAndParsesAPage() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """{"nextCursor":42,"hasMore":false,"categories":[],"items":[],"modifierGroups":[],"staff":[],
                        "discountPresets":[],"extra":1}"""
                    )
                    .build()
            )
            val res = api().pull(7)
            assertEquals(42L, (res as ApiResult.Ok).value.nextCursor)
            val req = server.takeRequest()
            assertEquals("Bearer tok", req.headers["Authorization"])
            assertEquals("0.1.0", req.headers["X-App-Version"])
            assertTrue(req.url.toString().endsWith("/v1/device/sync/pull?cursor=7"))
        }

    @Test
    fun mapsProblemCodes() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(403)
                    .addHeader("Content-Type", "application/problem+json")
                    .body("""{"type":"about:blank","title":"Forbidden","status":403,"code":"device_revoked"}""")
                    .build()
            )
            assertEquals(ApiResult.Problem(403, "device_revoked", null), api().pull(0))
        }

    @Test
    fun unreadableAnswerIsAProblemNotACrash() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """{"nextCursor":42,"hasMore":false,"categories":[],"items":[],"modifierGroups":[],"discountPresets":[],
                        "staff":[{"id":"s1","name":"","role":"","activationPending":false,"deleted":true}]}"""
                    )
                    .build()
            )
            assertEquals(ApiResult.Problem(0, "unreadable_response", null), api().pull(0))
        }

    @Test
    fun noConnectionIsOffline() =
        runTest {
            val url = server.url("/").toString().trimEnd('/')
            server.close()
            assertEquals(ApiResult.Offline, PosApi(url, { null }, "0.1.0").pull(0))
        }
}
