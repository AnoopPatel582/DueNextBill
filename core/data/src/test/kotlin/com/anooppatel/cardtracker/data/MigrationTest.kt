package com.anooppatel.cardtracker.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Upgrades a real database file from an old version and checks that the result matches the
 * exported schema exactly, and that your data is still there. One test per migration.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = instrumentation,
        file = instrumentation.targetContext.getDatabasePath("migration-test"),
        driver = AndroidSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun `version 1 to 2 adds the ledger tables and keeps your cards`() {
        // Version 1, written with plain SQL: the Kotlin classes now describe version 2
        helper.createDatabase(1).use { v1 ->
            v1.execSQL(
                "INSERT INTO cards (bank, last4, nickname, statement_day, due_offset_days) " +
                        "VALUES ('SBI', '1111', 'SBI Card', 8, 20)",
            )
        }

        // Runs the auto-migration, then fails if any table differs from schemas/2.json
        helper.runMigrationsAndValidate(2).use { v2 ->
            v2.prepare("SELECT last4, statement_day FROM cards").use { row ->
                row.step() shouldBe true
                row.getText(0) shouldBe "1111"
                row.getLong(1) shouldBe 8
            }
            v2.execSQL(
                "INSERT INTO ledger_entries (card_id, type, amount_paise, date, converted_to_emi, description) " +
                        "VALUES (1, 'SPEND', 30000, 20746, 0, '')",
            )
        }
    }
    @Test
    fun `version 2 to 3 adds the posted date and keeps your entries`() {
        helper.createDatabase(2).use { v2 ->
            v2.execSQL(
                "INSERT INTO cards (bank, last4, nickname, statement_day, due_offset_days) " +
                        "VALUES ('SBI', '1111', 'SBI Card', 8, 20)",
            )
            v2.execSQL(
                "INSERT INTO ledger_entries (card_id, type, amount_paise, date, converted_to_emi, description) " +
                        "VALUES (1, 'SPEND', 45000, 20825, 0, 'Swiggy')",
            )
        }

        helper.runMigrationsAndValidate(3).use { v3 ->
            v3.prepare("SELECT amount_paise, description, posted_date FROM ledger_entries").use { row ->
                row.step() shouldBe true
                row.getLong(0) shouldBe 45000
                row.getText(1) shouldBe "Swiggy"
                row.isNull(2) shouldBe true // existing entries are billed by their own date
            }
        }
    }
    @Test
    fun `version 3 to 4 adds the EMI table and keeps your data`() {
        helper.createDatabase(3).use { v3 ->
            v3.execSQL(
                "INSERT INTO cards (bank, last4, nickname, statement_day, due_offset_days) " +
                        "VALUES ('SBI', '1111', 'SBI Card', 8, 20)",
            )
            v3.execSQL(
                "INSERT INTO ledger_entries (card_id, type, amount_paise, date, converted_to_emi, description) " +
                        "VALUES (1, 'SPEND', 45000, 20825, 0, 'Swiggy')",
            )
        }
        helper.runMigrationsAndValidate(4).use { v4 ->
            v4.prepare("SELECT amount_paise FROM ledger_entries").use { row ->
                row.step() shouldBe true
                row.getLong(0) shouldBe 45000
            }
            // 20765 is 8 Nov 2026, counted in days since 1970
            v4.execSQL(
                "INSERT INTO emi_plans (card_id, name, first_bill, months, monthly_paise, first_month_paise) " +
                        "VALUES (1, 'Phone', 20765, 12, 23852, 26459)",
            )
        }
    }

    @Test
    fun `version 4 to 5 adds the SMS table and keeps your data`() {
        helper.createDatabase(4).use { v4 ->
            v4.execSQL(
                "INSERT INTO cards (bank, last4, nickname, statement_day, due_offset_days) " +
                        "VALUES ('SBI', '1111', 'SBI Card', 8, 20)",
            )
            v4.execSQL(
                "INSERT INTO ledger_entries (card_id, type, amount_paise, date, converted_to_emi, description) " +
                        "VALUES (1, 'SPEND', 45000, 20825, 0, 'Swiggy')",
            )
        }
        helper.runMigrationsAndValidate(5).use { v5 ->
            v5.prepare("SELECT amount_paise FROM ledger_entries").use { row ->
                row.step() shouldBe true
                row.getLong(0) shouldBe 45000
            }
            v5.execSQL(
                "INSERT INTO sms_messages (sender, body, sent_at, received_on, dedupe_key, status, card_id, entry_id) " +
                        "VALUES ('VM-SBICRD-S', 'Rs.450.00 spent', 1790000000000, 20825, 'key', 'SAVED', 1, 1)",
            )
        }
    }
}