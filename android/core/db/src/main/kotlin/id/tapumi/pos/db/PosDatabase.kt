package id.tapumi.pos.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [OutletSettingsEntity::class], version = 1, exportSchema = true)
abstract class PosDatabase : RoomDatabase() {
    abstract fun outletSettings(): OutletSettingsDao

    companion object {
        const val FILE_NAME = "pos.db"

        // no fallbackToDestructiveMigration: unsynced sales must survive every upgrade (CLAUDE.md)
        fun open(context: Context): PosDatabase = Room.databaseBuilder(context, PosDatabase::class.java, FILE_NAME)
            .addMigrations(*Migrations.ALL)
            .build()
    }
}
