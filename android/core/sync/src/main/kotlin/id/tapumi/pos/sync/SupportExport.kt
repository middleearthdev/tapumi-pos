package id.tapumi.pos.sync

import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.PosDatabase
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Everything the server does not have yet, encrypted for support; reads only, the outbox stays as it is (docs/OFFLINE_SYNC.md). */
class SupportExport(
    private val db: PosDatabase,
    private val clock: Clock,
    private val appVersion: String,
    private val publicKeyPem: () -> String
) {
    suspend fun fileName(): String {
        val at = STAMP.format(Instant.ofEpochMilli(clock.nowMillis()))
        return "tapumipos-${db.device().get()?.deviceCode ?: "XX"}-$at.tpx"
    }

    suspend fun build(): ByteArray =
        withContext(Dispatchers.Default) {
            SupportEnvelope.seal(content().toByteArray(), SupportEnvelope.publicKey(publicKeyPem()))
        }

    internal suspend fun content(): String {
        val device = db.device().get()
        val sync = db.device()
        val doc =
            buildJsonObject {
                put("format", 1)
                put("createdAtMillis", clock.nowMillis())
                put("appVersion", appVersion)
                put("databaseVersion", PosDatabase.VERSION)
                put("outletId", device?.outletId)
                put("deviceId", device?.deviceId)
                put("deviceCode", device?.deviceCode)
                put("revoked", device?.revoked)
                for (key in listOf(OutboxPusher.KEY_LAST_PUSH, OutboxPusher.KEY_CLOCK_SKEW, MasterDataSync.KEY_LAST_PULL)) {
                    put(key, sync.observeSyncValue(key).first()?.let(::JsonPrimitive) ?: JsonNull)
                }
                putJsonArray("outbox") {
                    db.outbox().all().forEach { row ->
                        addJsonObject {
                            put("id", row.id)
                            put("entity", row.entity)
                            put("entityId", row.entityId)
                            put("createdAtMillis", row.createdAtMillis)
                            put("attempts", row.attempts)
                            put("lastError", row.lastError)
                            // kept as text: a payload that cannot be parsed is exactly what support needs to see
                            put("payload", row.payloadJson)
                        }
                    }
                }
            }
        return doc.toString()
    }

    private companion object {
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)
    }
}
