package id.tapumi.pos.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), PosDatabase::class.java)

    @Test
    fun migrate1To2KeepsTheOutlet() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                "INSERT INTO outlet_settings (outletId, name, edition, timezone, businessDayStartsAt, taxRateBp, taxLabel, " +
                    "taxInclusive, serviceRateBp, serviceTaxable, updatedAtMillis) " +
                    "VALUES ('o1', 'Senja Kemang', 'counter', 'Asia/Jakarta', '04:00', 1000, 'PBJT', 0, 500, 1, 1)"
            )
        }
        helper.runMigrationsAndValidate(dbName, 2, true, Migrations.MIGRATION_1_2).close()

        val db =
            Room
                .databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java, dbName)
                .addMigrations(*Migrations.ALL)
                .build()
        runBlocking {
            val outlet = db.outletSettings().get()!!
            assertEquals("Senja Kemang", outlet.name)
            assertEquals(500, outlet.serviceRateBp)
            assertEquals("none", outlet.cashRoundingMode)
            assertEquals(0, db.catalog().itemCount())
        }
        db.close()
    }

    @Test
    fun migrate2To3KeepsSettingsAndInstallsGuards() {
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL(
                "INSERT INTO outlet_settings (outletId, name, edition, timezone, businessDayStartsAt, taxRateBp, taxLabel, " +
                    "taxInclusive, serviceRateBp, serviceTaxable, updatedAtMillis) " +
                    "VALUES ('o1', 'Senja Kemang', 'counter', 'Asia/Jakarta', '04:00', 1000, 'PBJT', 0, 500, 1, 1)"
            )
        }
        helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3).use { db ->
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger'").use { c ->
                c.moveToFirst()
                assertEquals(SalesGuards.SQL.size, c.getInt(0))
            }
        }
        val db =
            Room
                .databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PosDatabase::class.java, dbName)
                .addMigrations(*Migrations.ALL)
                .build()
        runBlocking {
            val outlet = db.outletSettings().get()!!
            assertEquals("kitchen", outlet.counterPreset)
            assertEquals("dine_in,take_away", outlet.orderTypes)
            assertEquals(5, outlet.idleLockMinutes)
            assertEquals(0, db.sales().outboxCount())
        }
        db.close()
    }

    @Test
    fun migrate3To4KeepsOpenBillLines() {
        helper.createDatabase(dbName, 3).use { db ->
            db.execSQL(
                "INSERT INTO order_lines (id, orderId, position, itemId, variantId, itemName, variantName, categoryName, unitPrice, qty, " +
                    "note, taxable, serviceApplies, discountValue, gross, lineDiscount, orderDiscount, net) " +
                    "VALUES ('l1', 'o1', 0, 'i1', 'v1', 'Kopi Susu', 'Regular', 'Kopi', 25000, 2, '', 1, 1, 0, 50000, 0, 0, 50000)"
            )
        }
        helper.runMigrationsAndValidate(dbName, 4, true, Migrations.MIGRATION_3_4).use { db ->
            db.query("SELECT qty, kitchenQty FROM order_lines WHERE id = 'l1'").use { c ->
                c.moveToFirst()
                assertEquals(2, c.getInt(0))
                assertEquals(0, c.getInt(1))
            }
        }
    }

    @Test
    fun migrate4To5KeepsUnsentSalesAndGuardsRefunds() {
        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL(
                "INSERT INTO sync_outbox (id, entity, entityId, payloadJson, createdAtMillis, attempts, lastError) " +
                    "VALUES ('x1', 'order', 'o1', '{}', 1, 0, '')"
            )
        }
        helper.runMigrationsAndValidate(dbName, 5, true, Migrations.MIGRATION_4_5).use { db ->
            db.query("SELECT COUNT(*) FROM sync_outbox").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'refund%'").use { c ->
                c.moveToFirst()
                assertEquals(SalesGuards.REFUND_SQL.size, c.getInt(0))
            }
        }
    }

    @Test
    fun migrate5To6PullsMasterDataAgainAndGuardsCorrections() {
        helper.createDatabase(dbName, 5).use { db ->
            db.execSQL("INSERT INTO sync_state (`key`, value) VALUES ('pull_cursor', '42'), ('last_push_millis', '7')")
            db.execSQL(
                "INSERT INTO sync_outbox (id, entity, entityId, payloadJson, createdAtMillis, attempts, lastError) " +
                    "VALUES ('x1', 'order', 'o1', '{}', 1, 0, '')"
            )
        }
        helper.runMigrationsAndValidate(dbName, 6, true, Migrations.MIGRATION_5_6).use { db ->
            db.query("SELECT `key` FROM sync_state").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("last_push_millis", c.getString(0))
            }
            db.query("SELECT COUNT(*) FROM sync_outbox").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'shift_adjustments%'").use { c ->
                c.moveToFirst()
                assertEquals(SalesGuards.ADJUSTMENT_SQL.size, c.getInt(0))
            }
        }
    }

    @Test
    fun migrate6To7KeepsUnsentSalesAndPullsSettingsAgain() {
        helper.createDatabase(dbName, 6).use { db ->
            db.execSQL("INSERT INTO sync_state (`key`, value) VALUES ('pull_cursor', '42'), ('last_push_millis', '7')")
            db.execSQL(
                "INSERT INTO sync_outbox (id, entity, entityId, payloadJson, createdAtMillis, attempts, lastError) " +
                    "VALUES ('x1', 'order', 'o1', '{}', 1, 0, '')"
            )
            db.execSQL(
                "INSERT INTO outlet_settings (outletId, name, edition, timezone, businessDayStartsAt, taxRateBp, taxLabel, taxInclusive, " +
                    "serviceRateBp, serviceTaxable, updatedAtMillis) " +
                    "VALUES ('o', 'Senja', 'counter', 'Asia/Jakarta', '04:00', 1000, 'PBJT', 0, 0, 0, 1)"
            )
        }
        helper.runMigrationsAndValidate(dbName, 7, true, Migrations.MIGRATION_6_7).use { db ->
            db.query("SELECT pinPerTransaction, qrisImageHash, logoImageHash FROM outlet_settings").use { c ->
                c.moveToFirst()
                assertEquals(0, c.getInt(0))
                assertEquals("", c.getString(1))
                assertEquals("", c.getString(2))
            }
            db.query("SELECT `key` FROM sync_state").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("last_push_millis", c.getString(0))
            }
            db.query("SELECT COUNT(*) FROM sync_outbox").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
        }
    }

    @Test
    fun migrate7To8KeepsUnsentSalesAndPullsSettingsAgain() {
        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL("INSERT INTO sync_state (`key`, value) VALUES ('pull_cursor', '42'), ('last_push_millis', '7')")
            db.execSQL(
                "INSERT INTO sync_outbox (id, entity, entityId, payloadJson, createdAtMillis, attempts, lastError) " +
                    "VALUES ('x1', 'order', 'o1', '{}', 1, 0, '')"
            )
            db.execSQL(
                "INSERT INTO outlet_settings (outletId, name, edition, timezone, businessDayStartsAt, taxRateBp, taxLabel, taxInclusive, " +
                    "serviceRateBp, serviceTaxable, updatedAtMillis) " +
                    "VALUES ('o', 'Uji', 'counter', 'Asia/Jakarta', '04:00', 1000, 'PBJT', 0, 0, 0, 1)"
            )
        }
        helper.runMigrationsAndValidate(dbName, 8, true, Migrations.MIGRATION_7_8).use { db ->
            db.query("SELECT receiptItemLayout FROM outlet_settings").use { c ->
                c.moveToFirst()
                assertEquals("compact", c.getString(0))
            }
            db.query("SELECT `key` FROM sync_state").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("last_push_millis", c.getString(0))
            }
            db.query("SELECT COUNT(*) FROM sync_outbox").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
        }
    }

    @Test
    fun everyVersionOpensWithAllMigrations() {
        helper.createDatabase(dbName, 1).close()
        helper.runMigrationsAndValidate(
            dbName,
            PosDatabase.VERSION,
            true,
            *Migrations.ALL
        ).close()
    }
}
