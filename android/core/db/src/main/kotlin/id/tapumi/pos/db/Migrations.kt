package id.tapumi.pos.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Numbered Room migrations; every new schema version adds one here and a test in androidTest. */
object Migrations {
    /** v2 (P1): full outlet settings, catalog, staff with PIN hashes, device identity, sync state. */
    val MIGRATION_1_2 =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "ALTER TABLE `outlet_settings` ADD COLUMN `address` TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `cashRoundingUnit` INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `cashRoundingMode` TEXT NOT NULL DEFAULT 'none'",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `manualDiscountLimitBp` INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `receiptHeader` TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `receiptFooter` TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `taxNumber` TEXT NOT NULL DEFAULT ''",
                    "CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `items` (`id` TEXT NOT NULL, `categoryId` TEXT, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `sku` TEXT NOT NULL, `barcode` TEXT NOT NULL, `taxable` INTEGER NOT NULL, `serviceApplies` INTEGER NOT NULL, `position` INTEGER NOT NULL, `available` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_items_categoryId` ON `items` (`categoryId`)",
                    "CREATE TABLE IF NOT EXISTS `variants` (`id` TEXT NOT NULL, `itemId` TEXT NOT NULL, `name` TEXT NOT NULL, `price` INTEGER NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_variants_itemId` ON `variants` (`itemId`)",
                    "CREATE TABLE IF NOT EXISTS `modifier_groups` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `minSelect` INTEGER NOT NULL, `maxSelect` INTEGER NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `modifiers` (`id` TEXT NOT NULL, `groupId` TEXT NOT NULL, `name` TEXT NOT NULL, `price` INTEGER NOT NULL, `available` INTEGER NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_modifiers_groupId` ON `modifiers` (`groupId`)",
                    "CREATE TABLE IF NOT EXISTS `item_modifier_groups` (`itemId` TEXT NOT NULL, `groupId` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`itemId`, `groupId`))",
                    "CREATE INDEX IF NOT EXISTS `index_item_modifier_groups_groupId` ON `item_modifier_groups` (`groupId`)",
                    "CREATE TABLE IF NOT EXISTS `staff` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `role` TEXT NOT NULL, `pinHash` TEXT, `activationPending` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `pin_lockouts` (`staffId` TEXT NOT NULL, `failures` INTEGER NOT NULL, `lockedUntilMillis` INTEGER NOT NULL, PRIMARY KEY(`staffId`))",
                    "CREATE TABLE IF NOT EXISTS `device_identity` (`deviceId` TEXT NOT NULL, `name` TEXT NOT NULL, `deviceCode` TEXT NOT NULL, `outletId` TEXT NOT NULL, `pairedAtMillis` INTEGER NOT NULL, `revoked` INTEGER NOT NULL, PRIMARY KEY(`deviceId`))",
                    "CREATE TABLE IF NOT EXISTS `sync_state` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))"
                ).forEach(db::execSQL)
            }
        }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
