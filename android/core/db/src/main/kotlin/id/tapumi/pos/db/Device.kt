package id.tapumi.pos.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** This device's identity from pairing; the token itself is in the Keystore-backed store, never in Room. */
@Entity(tableName = "device_identity")
data class DeviceIdentityEntity(
    @PrimaryKey val deviceId: String,
    val name: String,
    val deviceCode: String,
    val outletId: String,
    val pairedAtMillis: Long,
    val revoked: Boolean
)

/** Key-value sync bookkeeping: pull cursor and last successful pull. */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Dao
interface DeviceDao {
    @Query("SELECT * FROM device_identity LIMIT 1")
    fun observe(): Flow<DeviceIdentityEntity?>

    @Query("SELECT * FROM device_identity LIMIT 1")
    suspend fun get(): DeviceIdentityEntity?

    @Upsert
    suspend fun upsert(row: DeviceIdentityEntity)

    @Query("UPDATE device_identity SET revoked = 1")
    suspend fun markRevoked()

    @Query("DELETE FROM device_identity")
    suspend fun clear()

    @Query("SELECT value FROM sync_state WHERE `key` = :key")
    suspend fun syncValue(key: String): String?

    @Query("SELECT value FROM sync_state WHERE `key` = :key")
    fun observeSyncValue(key: String): Flow<String?>

    @Upsert
    suspend fun putSync(row: SyncStateEntity)

    @Query("DELETE FROM sync_state")
    suspend fun clearSync()
}
