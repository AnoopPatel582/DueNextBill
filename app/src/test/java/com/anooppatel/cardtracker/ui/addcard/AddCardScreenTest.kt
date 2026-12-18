package com.anooppatel.cardtracker.ui.addcard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anooppatel.cardtracker.data.AppDatabase
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.SmsImporter
import com.anooppatel.cardtracker.engine.Paise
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
class AddCardScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDate.of(2026, 12, 13).atStartOfDay(zone).toInstant(), zone)
    private val savedState = SavedStateHandle()
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository
    private var done = 0

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CardRepository(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun show() {
        val viewModel = AddCardViewModel(repository, clock, savedState, SmsImporter(db, clock))
        compose.setContent { DueNextBillTheme { AddCardScreen(onDone = { done++ }, viewModel = viewModel) } }
    }

    private fun type(label: String, text: String) {
        compose.onNodeWithText(label).performScrollTo().performTextInput(text)
    }

    private fun fillInSbi() {
        compose.onNodeWithText("SBI").performClick() // also fills in the usual 20 days
        type("Last 4 digits of the card", "1111")
        type("Statement day of the month", "8")
        type("Total amount due, 8 Dec bill", "1,200.50")
    }

    private fun savedCards() = runBlocking { repository.observeAllOverviews().first() }

    @Test
    fun `filling in the form saves the card with its last statement`() {
        show()
        fillInSbi()
        compose.onNodeWithText("Your last bill: statement 8 Dec, due 28 Dec.", substring = true).assertExists()

        compose.onNodeWithText("Save card").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle() // lets the main thread pick up the database's answer
            done == 1
        }

        val overview = savedCards().single()
        overview.card.nickname shouldBe "SBI Card"
        overview.summary!!.lastStatement.remaining shouldBe Paise.ofRupees(1200, 50)
    }

    @Test
    fun `from an SMS about a new card, its bank and last 4 are filled in`() {
        // What navigation does when it opens AddCard("SBI", "9999")
        savedState["bank"] = "SBI"
        savedState["last4"] = "9999"
        show()

        compose.onNodeWithText("9999").assertExists()
        compose.onNodeWithText("20").assertExists() // SBI's usual due days
        type("Statement day of the month", "8")
        type("Total amount due, 8 Dec bill", "0")
        compose.onNodeWithText("Save card").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            done == 1
        }

        savedCards().single().card.let { (it.bank to it.last4) shouldBe ("SBI" to "9999") }
    }

    @Test
    fun `saving too early says what is missing, and saves nothing`() {
        show()

        compose.onNodeWithText("Save card").performClick()

        compose.onNodeWithText("Choose your bank").assertIsDisplayed()
        compose.onNodeWithText("Enter the last 4 digits").assertIsDisplayed()
        done shouldBe 0
        savedCards().shouldBeEmpty()
    }

    @Test
    fun `a card you already have is not added twice`() {
        runBlocking {
            repository.addCard(AddCardForm(BankChoice.SBI, last4 = "1111", statementDay = "8", dueDays = "20").toCard())
        }
        show()
        fillInSbi()

        compose.onNodeWithText("Save card").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("You've already added this card").fetchSemanticsNodes().isNotEmpty()
        }

        done shouldBe 0
        savedCards().size shouldBe 1
    }

    @Test
    fun `what you typed is still there if Android closed the app meanwhile`() {
        savedState["form"] = AddCardForm(BankChoice.ICICI, last4 = "2222")

        show()

        compose.onNodeWithText("2222").assertIsDisplayed()
    }
}
