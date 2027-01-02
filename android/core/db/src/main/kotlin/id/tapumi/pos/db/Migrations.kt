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

    /** v3 (P2): register settings, shifts, orders, payments, cash movements, overrides, receipt counters, outbox. */
    val MIGRATION_2_3 =
        object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "ALTER TABLE `outlet_settings` ADD COLUMN `counterPreset` TEXT NOT NULL DEFAULT 'kitchen'",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `orderTypes` TEXT NOT NULL DEFAULT 'dine_in,take_away'",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `orderName` TEXT NOT NULL DEFAULT 'optional'",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `paymentMethods` TEXT NOT NULL DEFAULT 'cash,qris_static,card_debit,card_credit,transfer'",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `cashOutLimit` INTEGER NOT NULL DEFAULT 100000",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `blindClose` INTEGER NOT NULL DEFAULT 1",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `idleLockMinutes` INTEGER NOT NULL DEFAULT 5",
                    "CREATE TABLE IF NOT EXISTS `shifts` (`id` TEXT NOT NULL, `outletId` TEXT NOT NULL, `deviceId` TEXT NOT NULL, `openedByStaffId` TEXT NOT NULL, `openedAtMillis` INTEGER NOT NULL, `openingCash` INTEGER NOT NULL, `businessDate` TEXT NOT NULL, `closedByStaffId` TEXT, `closedAtMillis` INTEGER, `countedCash` INTEGER, `expectedCash` INTEGER, `difference` INTEGER, `closeNote` TEXT NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_shifts_closedAtMillis` ON `shifts` (`closedAtMillis`)",
                    "CREATE TABLE IF NOT EXISTS `orders` (`id` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `outletId` TEXT NOT NULL, `deviceId` TEXT NOT NULL, `staffId` TEXT NOT NULL, `status` TEXT NOT NULL, `orderType` TEXT NOT NULL, `customerName` TEXT NOT NULL, `receiptNo` TEXT, `queueNo` INTEGER, `businessDate` TEXT, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `closedAtMillis` INTEGER, `orderDiscountKind` TEXT, `orderDiscountValue` INTEGER NOT NULL, `orderDiscountApprovedBy` TEXT, `taxRateBp` INTEGER NOT NULL, `taxLabel` TEXT NOT NULL, `taxInclusive` INTEGER NOT NULL, `serviceRateBp` INTEGER NOT NULL, `serviceTaxable` INTEGER NOT NULL, `gross` INTEGER NOT NULL, `discountTotal` INTEGER NOT NULL, `subtotal` INTEGER NOT NULL, `service` INTEGER NOT NULL, `tax` INTEGER NOT NULL, `total` INTEGER NOT NULL, `roundingAmount` INTEGER NOT NULL, `voidReason` TEXT NOT NULL, `voidedByStaffId` TEXT, `voidApprovedBy` TEXT, `prepStatus` TEXT NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_orders_shiftId` ON `orders` (`shiftId`)",
                    "CREATE INDEX IF NOT EXISTS `index_orders_status` ON `orders` (`status`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_orders_receiptNo` ON `orders` (`receiptNo`)",
                    "CREATE TABLE IF NOT EXISTS `order_lines` (`id` TEXT NOT NULL, `orderId` TEXT NOT NULL, `position` INTEGER NOT NULL, `itemId` TEXT NOT NULL, `variantId` TEXT NOT NULL, `itemName` TEXT NOT NULL, `variantName` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `unitPrice` INTEGER NOT NULL, `qty` INTEGER NOT NULL, `note` TEXT NOT NULL, `taxable` INTEGER NOT NULL, `serviceApplies` INTEGER NOT NULL, `discountKind` TEXT, `discountValue` INTEGER NOT NULL, `discountApprovedBy` TEXT, `gross` INTEGER NOT NULL, `lineDiscount` INTEGER NOT NULL, `orderDiscount` INTEGER NOT NULL, `net` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_order_lines_orderId` ON `order_lines` (`orderId`)",
                    "CREATE TABLE IF NOT EXISTS `order_line_modifiers` (`lineId` TEXT NOT NULL, `position` INTEGER NOT NULL, `orderId` TEXT NOT NULL, `groupId` TEXT NOT NULL, `modifierId` TEXT NOT NULL, `groupName` TEXT NOT NULL, `name` TEXT NOT NULL, `price` INTEGER NOT NULL, PRIMARY KEY(`lineId`, `position`))",
                    "CREATE TABLE IF NOT EXISTS `payments` (`id` TEXT NOT NULL, `orderId` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `method` TEXT NOT NULL, `amount` INTEGER NOT NULL, `tendered` INTEGER NOT NULL, `changeAmount` INTEGER NOT NULL, `reference` TEXT NOT NULL, `staffId` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_payments_orderId` ON `payments` (`orderId`)",
                    "CREATE INDEX IF NOT EXISTS `index_payments_shiftId` ON `payments` (`shiftId`)",
                    "CREATE TABLE IF NOT EXISTS `cash_movements` (`id` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `kind` TEXT NOT NULL, `amount` INTEGER NOT NULL, `reason` TEXT NOT NULL, `staffId` TEXT NOT NULL, `approvedByStaffId` TEXT, `occurredAtMillis` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_cash_movements_shiftId` ON `cash_movements` (`shiftId`)",
                    "CREATE TABLE IF NOT EXISTS `overrides` (`id` TEXT NOT NULL, `action` TEXT NOT NULL, `entityId` TEXT NOT NULL, `requestedByStaffId` TEXT NOT NULL, `approvedByStaffId` TEXT NOT NULL, `reason` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `receipt_counters` (`businessDate` TEXT NOT NULL, `lastSeq` INTEGER NOT NULL, PRIMARY KEY(`businessDate`))",
                    "CREATE TABLE IF NOT EXISTS `sync_outbox` (`id` TEXT NOT NULL, `entity` TEXT NOT NULL, `entityId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_sync_outbox_createdAtMillis` ON `sync_outbox` (`createdAtMillis`)"
                ).forEach(db::execSQL)
                SalesGuards.install(db)
            }
        }

    /** v4 (P3): how much of each line the kitchen already has, for add-on and BATAL tickets. */
    val MIGRATION_3_4 =
        object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // the column changes no money, so the final-order guards stay as they are
                db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `kitchenQty` INTEGER NOT NULL DEFAULT 0")
            }
        }

    /** v5 (P4): refunds of paid orders and the items that came back. */
    val MIGRATION_4_5 =
        object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "CREATE TABLE IF NOT EXISTS `refunds` (`id` TEXT NOT NULL, `orderId` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `outletId` TEXT NOT NULL, `deviceId` TEXT NOT NULL, `businessDate` TEXT NOT NULL, `method` TEXT NOT NULL, `amount` INTEGER NOT NULL, `reference` TEXT NOT NULL, `reason` TEXT NOT NULL, `staffId` TEXT NOT NULL, `approvedByStaffId` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_refunds_orderId` ON `refunds` (`orderId`)",
                    "CREATE INDEX IF NOT EXISTS `index_refunds_shiftId` ON `refunds` (`shiftId`)",
                    "CREATE TABLE IF NOT EXISTS `refund_lines` (`refundId` TEXT NOT NULL, `orderLineId` TEXT NOT NULL, `qty` INTEGER NOT NULL, `amount` INTEGER NOT NULL, PRIMARY KEY(`refundId`, `orderLineId`))",
                    "CREATE INDEX IF NOT EXISTS `index_refund_lines_orderLineId` ON `refund_lines` (`orderLineId`)"
                ).forEach(db::execSQL)
                SalesGuards.installRefunds(db)
            }
        }

    /** v6: discount presets, corrections of closed shifts, and the preset name on what was sold. */
    val MIGRATION_5_6 =
        object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "CREATE TABLE IF NOT EXISTS `discount_presets` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `value` INTEGER NOT NULL, `scope` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `shift_adjustments` (`id` TEXT NOT NULL, `shiftId` TEXT NOT NULL, `outletId` TEXT NOT NULL, `deviceId` TEXT NOT NULL, `amount` INTEGER NOT NULL, `reason` TEXT NOT NULL, `staffId` TEXT NOT NULL, `approvedByStaffId` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_shift_adjustments_shiftId` ON `shift_adjustments` (`shiftId`)",
                    "ALTER TABLE `orders` ADD COLUMN `orderDiscountName` TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE `order_lines` ADD COLUMN `discountName` TEXT NOT NULL DEFAULT ''",
                    // an older app skipped presets it did not know, so master data is pulled from the start once
                    "DELETE FROM `sync_state` WHERE `key` = 'pull_cursor'"
                ).forEach(db::execSQL)
                SalesGuards.installAdjustments(db)
            }
        }

    /** v7: PIN after every sale, and the static QRIS and receipt logo of the outlet. */
    val MIGRATION_6_7 =
        object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "ALTER TABLE `outlet_settings` ADD COLUMN `pinPerTransaction` INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `qrisImageHash` TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE `outlet_settings` ADD COLUMN `logoImageHash` TEXT NOT NULL DEFAULT ''",
                    // an older app dropped these settings, so master data is pulled from the start once
                    "DELETE FROM `sync_state` WHERE `key` = 'pull_cursor'"
                ).forEach(db::execSQL)
            }
        }

    /** v8: item layout of the receipt. */
    val MIGRATION_7_8 =
        object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "ALTER TABLE `outlet_settings` ADD COLUMN `receiptItemLayout` TEXT NOT NULL DEFAULT 'compact'",
                    // an older app dropped this setting, so master data is pulled from the start once
                    "DELETE FROM `sync_state` WHERE `key` = 'pull_cursor'"
                ).forEach(db::execSQL)
            }
        }

    val ALL: Array<Migration> =
        arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
}
