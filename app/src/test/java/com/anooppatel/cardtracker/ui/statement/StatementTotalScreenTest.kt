package com.anooppatel.cardtracker.ui.statement

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anooppatel.cardtracker.data.AppDatabase
import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.IncomingSms
import com.anooppatel.cardtracker.data.SmsImporter
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.data.SmsStatus
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

// The real screen, ViewModel and repository together, on a database in memory. "Today" is 9 Jan 2027.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class StatementTotalScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDate.of(2027, 1, 9).atStartOfDay(zone).toInstant(), zone)
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var swiggyId = 0L
    private var done = false

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CardRepository(db, clock)
        val sbi = CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI Card", statementDay = 8, dueOffsetDays = 20)
        sbiId = repository.addCard(sbi, StatementAnchor(LocalDate.of(2026, 12, 8), Paise.ofRupees(2957)))
        // Paid the 8 Dec bill, spent ₹450 in December and ₹300 the day before the 8 Jan statement
        repository.addEntry(sbiId, LedgerEntry(EntryType.PAYMENT, Paise.ofRupees(2957), LocalDate.of(2026, 12, 20)))
        repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(450), LocalDate.of(2026, 12, 13)))
        swiggyId = repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(300), LocalDate.of(2027, 1, 7)), "Swiggy")
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun show(cardId: Long = sbiId, smsId: Long? = null, card: String = "SBI •• 1111") {
        // What navigation does when it opens StatementTotal(cardId) or StatementTotal(cardId, smsId)
        val route = if (smsId == null) mapOf("cardId" to cardId) else mapOf("cardId" to cardId, "smsId" to smsId)
        val viewModel = StatementTotalViewModel(repository, clock, SavedStateHandle(route), SmsReview(db))
        compose.setContent { DueNextBillTheme { StatementTotalScreen(onDone = { done = true }, viewModel = viewModel) } }
        compose.waitUntil(5_000) {
            compose.waitForIdle() // lets the main thread pick up the database's answer
            runCatching { compose.onNodeWithText(card).assertExists() }.isSuccess
        }
    }

    private fun saveAndWait() {
        compose.onNodeWithText("Save statement").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            done
        }
    }

    private fun ledger() = runBlocking { repository.observeLedger(sbiId).first()!! }

    @Test
    fun `a total that matches our estimate is saved as the new starting point`() {
        show()
        compose.onNodeWithText("8 Jan").assertIsDisplayed()

        compose.onNodeWithText("Total amount due").performTextInput("750")
        compose.onNodeWithText("Matches our estimate exactly.").assertIsDisplayed()
        saveAndWait()

        ledger().anchor shouldBe StatementAnchor(LocalDate.of(2027, 1, 8), Paise.ofRupees(750))
    }

    @Test
    fun `a spend the statement doesn't list is ticked and moves to the next bill`() {
        show()
        compose.onNodeWithText("Total amount due").performTextInput("450")
        compose.onNodeWithText("₹300.00 less than our estimate.").assertIsDisplayed()

        compose.onNodeWithText("₹300.00 · Swiggy").performScrollTo().performClick()
        compose.onNodeWithText("Matches our estimate exactly.").assertIsDisplayed()
        saveAndWait()

        ledger().entries.single { it.id == swiggyId }.postedDate shouldBe LocalDate.of(2027, 1, 9)
        runBlocking { repository.observeOverview(sbiId).first()!!.summary!!.nextBillSoFar.charges } shouldBe Paise.ofRupees(300)
    }

    @Test
    fun `from ICICI's statement SMS, the total is filled in, and saving takes the SMS off the list`() {
        val (iciciId, smsId) = runBlocking {
            val icici = CardEntity(bank = "ICICI", last4 = "2222", nickname = "ICICI Card", statementDay = 16, dueOffsetDays = 18)
            val id = repository.addCard(icici, StatementAnchor(LocalDate.of(2026, 11, 16), Paise.ofRupees(998, 22)))
            // Due 3 Jan: the 16 Dec statement
            val body = "ICICI Bank Credit Card XX2222 Statement is sent to us*********00@example.com. Total of Rs 3,644.95 or " +
                "minimum of Rs 190.00 is due by 03-JAN-27."
            SmsImporter(db, clock).import(IncomingSms("AX-ICICIT-S", body, LocalDate.of(2026, 12, 16).atTime(9, 0).atZone(zone).toInstant()))
            id to db.smsDao().all().single().id
        }
        show(iciciId, smsId, card = "ICICI •• 2222")
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runCatching { compose.onNodeWithText("3644.95").assertExists() }.isSuccess
        }

        saveAndWait()

        runBlocking {
            repository.observeLedger(iciciId).first()!!.anchor shouldBe StatementAnchor(LocalDate.of(2026, 12, 16), Paise.ofRupees(3644, 95))
            db.smsDao().byId(smsId)!!.status shouldBe SmsStatus.DONE
        }
    }

    @Test
    fun `without a total, it says what to enter and saves nothing`() {
        show()

        compose.onNodeWithText("Save statement").performClick()

        compose.onNodeWithText("Enter the total amount due, like 2957.20").assertIsDisplayed()
        ledger().anchor!!.statementDate shouldBe LocalDate.of(2026, 12, 8)
    }
}