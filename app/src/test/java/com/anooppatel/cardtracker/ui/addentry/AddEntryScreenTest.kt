package com.anooppatel.cardtracker.ui.addentry

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import com.anooppatel.cardtracker.ui.JustAdded
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import io.kotest.matchers.collections.shouldBeEmpty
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

// The real screen, ViewModel and repository together, on a database in memory. "Today" is 13 Dec 2026.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class AddEntryScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDate.of(2026, 12, 13).atStartOfDay(zone).toInstant(), zone)
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var result: JustAdded? = null
    private var closed = false

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CardRepository(db, clock)
        sbiId = addCard("SBI", "1111", statementDay = 8, dueDays = 20, statement = LocalDate.of(2026, 12, 8))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun addCard(bank: String, last4: String, statementDay: Int, dueDays: Int, statement: LocalDate) = runBlocking {
        repository.addCard(
            CardEntity(bank = bank, last4 = last4, nickname = "$bank Card", statementDay = statementDay, dueOffsetDays = dueDays),
            StatementAnchor(statement, Paise.ofRupees(2957)),
        )
    }

    /** Opens the form to add an entry, or with [entryId], to change that one. [smsId]: to add one for a bank SMS. */
    private fun show(entryId: Long? = null, smsId: Long? = null) {
        val route = when {
            entryId != null -> SavedStateHandle(mapOf("entryId" to entryId))
            smsId != null -> SavedStateHandle(mapOf("smsId" to smsId))
            else -> SavedStateHandle()
        }
        val viewModel = AddEntryViewModel(repository, clock, route, SmsReview(db))
        compose.setContent {
            DueNextBillTheme { AddEntryScreen(onDone = { if (it == null) closed = true else result = it }, viewModel = viewModel) }
        }
        compose.waitUntil(5_000) {
            compose.waitForIdle() // lets the main thread pick up the database's answer
            runCatching { compose.onNodeWithText(if (entryId == null) "Add entry" else "Edit entry").assertExists() }.isSuccess
        }
    }

    private fun entries(cardId: Long) = runBlocking { repository.observeEntries(cardId).first() }

    @Test
    fun `a spend on your only card is saved, and Home is told what was added`() {
        show()
        compose.onNodeWithText("Amount").performTextInput("450")
        compose.onNodeWithText("Note (optional)").performTextInput("Swiggy")
        compose.onNodeWithText("Goes on your 8 Jan bill, due 28 Jan.").assertIsDisplayed()

        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        result!!.message shouldBe "Spend of ₹450.00 added to SBI Card"
        val saved = entries(sbiId).single()
        saved.id shouldBe result!!.entryId
        saved.type shouldBe EntryType.SPEND
        saved.amountPaise shouldBe 45_000
        saved.date shouldBe LocalDate.of(2026, 12, 13)
        saved.description shouldBe "Swiggy"
    }

    @Test
    fun `switching to Payment says which bill it pays`() {
        show()

        compose.onNodeWithText("Payment").performClick()

        compose.onNodeWithText("Pays your 8 Dec bill, due 28 Dec.").assertIsDisplayed()
    }

    @Test
    fun `with two cards you must pick one`() {
        val iciciId = addCard("ICICI", "2222", statementDay = 16, dueDays = 18, statement = LocalDate.of(2026, 11, 16))
        show()
        compose.onNodeWithText("Amount").performTextInput("300")

        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Choose a card").assertIsDisplayed()

        compose.onNodeWithText("ICICI •• 2222").performClick()
        compose.onNodeWithText("Goes on your 16 Dec bill, due 3 Jan.").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        entries(iciciId).single().amountPaise shouldBe 30_000
        entries(sbiId).shouldBeEmpty()
    }

    @Test
    fun `for an SMS that doesn't say which card, what it read is filled in and you pick the card`() {
        addCard("SBI", "3333", statementDay = 20, dueDays = 20, statement = LocalDate.of(2026, 11, 20))
        val smsId = runBlocking {
            val body = "Dear SBI Cardholder, payment of Rs. 3595.00 for your SBI Credit Card has been successfully processed. " +
                "ref no : ESBI00TEST0001."
            SmsImporter(db, clock).import(IncomingSms("VM-SBICRD-S", body, LocalDate.of(2026, 12, 12).atTime(10, 0).atZone(zone).toInstant()))
            db.smsDao().all().single().id
        }
        show(smsId = smsId)
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runCatching { compose.onNodeWithText("3595").assertExists() }.isSuccess
        }

        compose.onNodeWithText("SBI •• 1111").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        val payment = entries(sbiId).single()
        payment.type shouldBe EntryType.PAYMENT
        payment.amountPaise shouldBe 359_500
        payment.date shouldBe LocalDate.of(2026, 12, 12)
        runBlocking { db.smsDao().byId(smsId)!! }.let {
            it.status shouldBe SmsStatus.DONE
            it.entryId shouldBe payment.id
        }
    }

    @Test
    fun `closing saves nothing`() {
        show()
        compose.onNodeWithText("Amount").performTextInput("450")

        compose.onNodeWithContentDescription("Close").performClick()

        closed shouldBe true
        entries(sbiId).shouldBeEmpty()
    }
    private fun addSwiggy() = runBlocking {
        repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(450, 50), LocalDate.of(2026, 12, 10)), "Swiggy")
    }

    @Test
    fun `an entry opens filled in, and a change is saved to it`() {
        val id = addSwiggy()
        show(entryId = id)
        compose.onNodeWithText("450.50").assertIsDisplayed()
        compose.onNodeWithText("Swiggy").assertIsDisplayed()

        compose.onNodeWithText("450.50").performTextReplacement("500")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        result!!.message shouldBe "Spend of ₹500.00 saved"
        val saved = entries(sbiId).single()
        saved.id shouldBe id
        saved.amountPaise shouldBe 50_000
        saved.date shouldBe LocalDate.of(2026, 12, 10)
    }

    @Test
    fun `an entry can be deleted, after asking`() {
        val id = addSwiggy()
        show(entryId = id)

        compose.onNodeWithText("Delete entry").performScrollTo().performClick()
        compose.onNodeWithText("Delete this entry?").assertIsDisplayed()
        compose.onNodeWithText("Keep").performClick() // changed your mind: nothing happens
        compose.onNodeWithText("Delete this entry?").assertDoesNotExist()
        entries(sbiId).size shouldBe 1

        compose.onNodeWithText("Delete entry").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        entries(sbiId).shouldBeEmpty()
    }


    @Test
    fun `a spend turned into EMI is saved that way`() {
        show()
        compose.onNodeWithText("Amount").performTextInput("2549.39")

        compose.onNodeWithText("Turned into EMI").performScrollTo().performClick()
        compose.onNodeWithText("Not added to your bill as one amount.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        entries(sbiId).single().convertedToEmi shouldBe true
    }

    @Test
    fun `the switch is only for spends, and turning it off is saved`() {
        val id = runBlocking {
            repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(2549, 39), LocalDate.of(2026, 12, 10), convertedToEmi = true), "Phone")
        }
        show(entryId = id)
        compose.onNodeWithText("Turned into EMI").performScrollTo().assertIsOn()

        compose.onNodeWithText("Payment").performClick()
        compose.onNodeWithText("Turned into EMI").assertDoesNotExist()
        compose.onNodeWithText("Spend").performClick()
        compose.onNodeWithText("Turned into EMI").performScrollTo().performClick().assertIsOff()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            result != null
        }

        entries(sbiId).single().convertedToEmi shouldBe false
    }
}
