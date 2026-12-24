package id.tapumi.pos.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        OutletSettingsEntity::class,
        CategoryEntity::class,
        ItemEntity::class,
        VariantEntity::class,
        ModifierGroupEntity::class,
        ModifierEntity::class,
        ItemModifierGroupEntity::class,
        DiscountPresetEntity::class,
        StaffEntity::class,
        PinLockoutEntity::class,
        DeviceIdentityEntity::class,
        SyncStateEntity::class,
        ShiftEntity::class,
        OrderEntity::class,
        OrderLineEntity::class,
        OrderLineModifierEntity::class,
        PaymentEntity::class,
        RefundEntity::class,
        RefundLineEntity::class,
        CashMovementEntity::class,
        ShiftAdjustmentEntity::class,
        OverrideEntity::class,
        ReceiptCounterEntity::class,
        OutboxEntity::class
    ],
    version = PosDatabase.VERSION,
    exportSchema = true
)
abstract class PosDatabase : RoomDatabase() {
    abstract fun outletSettings(): OutletSettingsDao

    abstract fun catalog(): CatalogDao

    abstract fun staff(): StaffDao

    abstract fun device(): DeviceDao

    abstract fun sales(): SalesDao

    abstract fun outbox(): OutboxDao

    companion object {
        const val FILE_NAME = "pos.db"
        const val VERSION = 6

        // no fallbackToDestructiveMigration: unsynced sales must survive every upgrade (CLAUDE.md)
        fun open(context: Context): PosDatabase =
            Room
                .databaseBuilder(context, PosDatabase::class.java, FILE_NAME)
                .addMigrations(*Migrations.ALL)
                .addCallback(SalesGuards.callback)
                .build()
    }
}
