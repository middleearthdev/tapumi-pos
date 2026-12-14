package id.tapumi.pos.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Staff of this outlet with the argon2id PIN hash checked offline (docs/AUTH.md → Staf: PIN). */
@Entity(tableName = "staff")
data class StaffEntity(
    @PrimaryKey val id: String,
    val name: String,
    val role: String,
    val pinHash: String?,
    val activationPending: Boolean
)

/** Wrong-PIN counter kept on the device; 5 failures lock the staff for 15 minutes. */
@Entity(tableName = "pin_lockouts")
data class PinLockoutEntity(
    @PrimaryKey val staffId: String,
    val failures: Int,
    val lockedUntilMillis: Long
)

@Dao
interface StaffDao {
    @Query("SELECT * FROM staff ORDER BY CASE role WHEN 'owner' THEN 0 WHEN 'manager' THEN 1 ELSE 2 END, name, id")
    fun observe(): Flow<List<StaffEntity>>

    @Query("SELECT * FROM staff WHERE id = :id")
    suspend fun get(id: String): StaffEntity?

    @Upsert
    suspend fun upsert(rows: List<StaffEntity>)

    @Query("DELETE FROM staff WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("DELETE FROM staff")
    suspend fun clear()

    @Query("SELECT * FROM pin_lockouts WHERE staffId = :staffId")
    suspend fun lockout(staffId: String): PinLockoutEntity?

    @Upsert
    suspend fun upsertLockout(row: PinLockoutEntity)

    @Query("DELETE FROM pin_lockouts WHERE staffId = :staffId")
    suspend fun clearLockout(staffId: String)
}
