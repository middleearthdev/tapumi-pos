package id.tapumi.pos.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** The paired outlet's settings from pairing and pull; a device belongs to exactly one outlet. */
@Entity(tableName = "outlet_settings")
data class OutletSettingsEntity(
    @PrimaryKey val outletId: String,
    val name: String,
    val edition: String,
    val timezone: String,
    val businessDayStartsAt: String,
    val taxRateBp: Int,
    val taxLabel: String,
    val taxInclusive: Boolean,
    val serviceRateBp: Int,
    val serviceTaxable: Boolean,
    val updatedAtMillis: Long,
    @ColumnInfo(defaultValue = "") val address: String = "",
    @ColumnInfo(defaultValue = "0") val cashRoundingUnit: Int = 0,
    @ColumnInfo(defaultValue = "none") val cashRoundingMode: String = "none",
    @ColumnInfo(defaultValue = "0") val manualDiscountLimitBp: Int = 0,
    @ColumnInfo(defaultValue = "") val receiptHeader: String = "",
    @ColumnInfo(defaultValue = "") val receiptFooter: String = "",
    @ColumnInfo(defaultValue = "") val taxNumber: String = "",
    @ColumnInfo(defaultValue = "kitchen") val counterPreset: String = "kitchen",
    /** Comma-separated codes, e.g. "dine_in,take_away". */
    @ColumnInfo(defaultValue = "dine_in,take_away") val orderTypes: String = "dine_in,take_away",
    @ColumnInfo(defaultValue = "optional") val orderName: String = "optional",
    @ColumnInfo(defaultValue = "cash,qris_static,card_debit,card_credit,transfer")
    val paymentMethods: String = "cash,qris_static,card_debit,card_credit,transfer",
    @ColumnInfo(defaultValue = "100000") val cashOutLimit: Long = 100_000,
    @ColumnInfo(defaultValue = "1") val blindClose: Boolean = true,
    @ColumnInfo(defaultValue = "5") val idleLockMinutes: Int = 5,
    @ColumnInfo(defaultValue = "0") val pinPerTransaction: Boolean = false,
    /** SHA-256 of the images in OutletImages; empty without one. */
    @ColumnInfo(defaultValue = "") val qrisImageHash: String = "",
    @ColumnInfo(defaultValue = "") val logoImageHash: String = "",
    /** compact, detailed or itemized (docs/PRINTING.md). */
    @ColumnInfo(defaultValue = "compact") val receiptItemLayout: String = "compact"
)

@Dao
interface OutletSettingsDao {
    @Query("SELECT * FROM outlet_settings LIMIT 1")
    fun observe(): Flow<OutletSettingsEntity?>

    @Query("SELECT * FROM outlet_settings LIMIT 1")
    suspend fun get(): OutletSettingsEntity?

    @Upsert
    suspend fun upsert(settings: OutletSettingsEntity)

    @Query("DELETE FROM outlet_settings")
    suspend fun clear()
}
