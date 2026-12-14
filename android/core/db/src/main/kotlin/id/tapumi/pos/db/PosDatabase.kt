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
        StaffEntity::class,
        PinLockoutEntity::class,
        DeviceIdentityEntity::class,
        SyncStateEntity::class
    ],
    version = PosDatabase.VERSION,
    exportSchema = true
)
abstract class PosDatabase : RoomDatabase() {
    abstract fun outletSettings(): OutletSettingsDao

    abstract fun catalog(): CatalogDao

    abstract fun staff(): StaffDao

    abstract fun device(): DeviceDao

    companion object {
        const val FILE_NAME = "pos.db"
        const val VERSION = 2

        // no fallbackToDestructiveMigration: unsynced sales must survive every upgrade (CLAUDE.md)
        fun open(context: Context): PosDatabase =
            Room
                .databaseBuilder(context, PosDatabase::class.java, FILE_NAME)
                .addMigrations(*Migrations.ALL)
                .build()
    }
}
