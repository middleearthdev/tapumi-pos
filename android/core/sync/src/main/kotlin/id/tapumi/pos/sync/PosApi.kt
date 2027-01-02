package id.tapumi.pos.sync

import id.tapumi.pos.api.generated.apis.DeviceApi
import id.tapumi.pos.api.generated.infrastructure.ClientError
import id.tapumi.pos.api.generated.infrastructure.ServerError
import id.tapumi.pos.api.generated.infrastructure.Success
import id.tapumi.pos.api.generated.models.DevicePairingClaim
import id.tapumi.pos.api.generated.models.DevicePairingResult
import id.tapumi.pos.api.generated.models.DeviceSale
import id.tapumi.pos.api.generated.models.OutletImage
import id.tapumi.pos.api.generated.models.OutletImageKind
import id.tapumi.pos.api.generated.models.StaffPinActivation
import id.tapumi.pos.api.generated.models.SyncPull
import id.tapumi.pos.api.generated.models.SyncPushRequest
import id.tapumi.pos.api.generated.models.SyncPushResult
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient

/** Outcome of an API call; the register never waits on it (docs/OFFLINE_SYNC.md). */
sealed interface ApiResult<out T> {
    data class Ok<T>(
        val value: T
    ) : ApiResult<T>

    /** No connection or timeout: try again later, nothing is lost. */
    data object Offline : ApiResult<Nothing>

    /** An application/problem+json answer; code is the stable machine code. */
    data class Problem(
        val status: Int,
        val code: String,
        val detail: String?
    ) : ApiResult<Nothing>
}

/** The device endpoints over the generated client; the bearer token comes from the Keystore store. */
class PosApi(
    baseUrl: String,
    tokenProvider: () -> String?,
    appVersion: String
) {
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder().header("X-App-Version", appVersion)
                tokenProvider()?.let { req.header("Authorization", "Bearer $it") }
                chain.proceed(req.build())
            }.build()
    private val device = DeviceApi(baseUrl, client)

    suspend fun claimPairing(code: String): ApiResult<DevicePairingResult> = call {
        device.claimDevicePairingWithHttpInfo(DevicePairingClaim(code))
    }

    suspend fun pull(cursor: Long): ApiResult<SyncPull> = call { device.pullChangesWithHttpInfo(cursor) }

    suspend fun push(request: SyncPushRequest): ApiResult<SyncPushResult> = call { device.pushChangesWithHttpInfo(request) }

    suspend fun findSale(receiptNo: String): ApiResult<DeviceSale> = call { device.findDeviceSaleWithHttpInfo(receiptNo) }

    suspend fun outletImage(kind: OutletImageKind): ApiResult<OutletImage> = call { device.getDeviceOutletImageWithHttpInfo(kind) }

    suspend fun activatePin(
        staffId: String,
        code: String,
        pin: String
    ): ApiResult<Unit> = call { device.activateStaffPinWithHttpInfo(staffId, StaffPinActivation(code, pin)) }

    private suspend fun <T> call(block: () -> id.tapumi.pos.api.generated.infrastructure.ApiResponse<T?>): ApiResult<T> =
        withContext(Dispatchers.IO) {
            try {
                when (val res = block()) {
                    is Success -> {
                        @Suppress("UNCHECKED_CAST")
                        ApiResult.Ok(res.data ?: Unit as T)
                    }

                    is ClientError -> problem(res.statusCode, res.body)
                    is ServerError -> problem(res.statusCode, res.body)
                    else -> ApiResult.Problem(res.statusCode, "unexpected", null)
                }
            } catch (_: IOException) {
                ApiResult.Offline
            } catch (_: SerializationException) {
                // an answer this version cannot read must not crash the register
                ApiResult.Problem(0, "unreadable_response", null)
            }
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        internal fun problem(
            status: Int,
            body: Any?
        ): ApiResult.Problem {
            val obj = (body as? String)?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            val code = obj?.get("code")?.jsonPrimitive?.content ?: "http_$status"
            val detail = obj?.get("detail")?.jsonPrimitive?.content
            return ApiResult.Problem(status, code, detail)
        }
    }
}
