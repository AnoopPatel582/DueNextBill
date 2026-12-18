package com.anooppatel.cardtracker.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * The app's single database. Every change to a table bumps [version] and needs a migration,
 * so that your data survives app updates.
 *
 * Version history:
 * 1. cards
 * 2. ledger_entries, emi_installments, statement_anchors. Only new tables, so Room writes
 *    the migration itself by comparing schemas/1.json with schemas/2.json.
 * 3. ledger_entries.posted_date, for a spend the bank billed a statement later. A new column that may be
 *     empty, so Room writes this migration too.
 * 4. emi_plans, the EMIs you enter. A new table only, so Room writes this migration too.
 * 5. sms_messages, the card SMS the app has read. A new table only, so Room writes this migration too.
 */
@Database(
    entities = [
        CardEntity::class,
        LedgerEntryEntity::class,
        EmiInstallmentEntity::class,
        StatementAnchorEntity::class,
        EmiPlanEntity::class,
        SmsMessageEntity::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    abstract fun ledgerDao(): LedgerDao

    abstract fun smsDao(): SmsDao
}