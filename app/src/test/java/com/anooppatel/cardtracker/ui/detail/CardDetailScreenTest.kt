package com.anooppatel.cardtracker.ui.detail

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import com.anooppatel.cardtracker.data.AppDatabase
import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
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

// The real screen, ViewModel and repository together, on a database in memory. "Today" is 22 Dec 2026.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class CardDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDate.of(2026, 12, 22).atStartOfDay(zone).toInstant(), zone)
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var swiggyId = 0L
    private var back = false
    private var editing: Long? = null
    private var statementFor: Long? = null
    private var emiFor: Long? = null
    private var editingEmi: Long? = null

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CardRepository(db, clock)
        val sbi = CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI Card", statementDay = 8, dueOffsetDays = 20)
        sbiId = repository.addCard(sbi, StatementAnchor(LocalDate.of(2026, 12, 8), Paise.ofRupees(2957)))
        repository.addEntry(sbiId, LedgerEntry(EntryType.PAYMENT, Paise.ofRupees(2957), LocalDate.of(2026, 12, 20)))
        swiggyId = repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(450), LocalDate.of(2026, 12, 13)), "Swiggy")
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun show() {
        val viewModel = CardDetailViewModel(repository, clock, SavedStateHandle(mapOf("cardId" to sbiId)))
        compose.setContent {
            DueNextBillTheme {
                CardDetailScreen(
                    onBack = { back = true },
                    onAddStatement = { statementFor = it },
                    onEditEntry = { editing = it },
                    onAddEmi = { emiFor = it },
                    onEditEmi = { editingEmi = it },
                    viewModel = viewModel,
                )
            }
        }
        compose.waitUntil(5_000) {
            compose.waitForIdle() // lets the main thread pick up the database's answer
            runCatching { compose.onNodeWithText("Next bill so far").assertExists() }.isSuccess
        }
    }

    /** The list only builds rows near the screen, so scroll the list itself to the bottom row. */
    private fun deleteCardButton(): SemanticsNodeInteraction {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Delete card"))
        return compose.onNodeWithText("Delete card")
    }

    @Test
    fun `shows how the next bill adds up and what was added`() {
        show()

        compose.onNodeWithText("Statement 8 Jan · Due 28 Jan").assertIsDisplayed()
        compose.onNodeWithText("Paid in full").assertIsDisplayed()
        compose.onNodeWithText("Since your 8 Dec statement").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Swiggy").performScrollTo().performClick()

        editing shouldBe swiggyId
    }

    @Test
    fun `the statement button opens the statement screen for this card`() {
        show()

        compose.onNodeWithText("Change the 8 Dec statement total").performScrollTo().performClick()

        statementFor shouldBe sbiId
    }

    @Test
    fun `EMIs are listed, and can be added or opened from here`() {
        val emiId = runBlocking { repository.addEmi(sbiId, EmiPlan(LocalDate.of(2026, 11, 8), 12, Paise.ofRupees(238, 52)), "Phone") }
        show()

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Add EMI"))
        compose.onNodeWithText("Add EMI").performClick()
        compose.onNodeWithText("Phone").performClick()

        emiFor shouldBe sbiId
        editingEmi shouldBe emiId
    }

    @Test
    fun `deleting the card asks first, then removes it and closes`() {
        show()
        deleteCardButton().performClick()
        compose.onNodeWithText("Keep").performClick()
        back shouldBe false

        deleteCardButton().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            back
        }

        runBlocking { repository.observeAllOverviews().first() }.shouldBeEmpty()
    }


    private fun nickname() = runBlocking { repository.observeOverview(sbiId).first()!!.card.nickname }

    @Test
    fun `the card can be renamed, and Cancel changes nothing`() {
        show()

        compose.onNodeWithContentDescription("Rename card").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Shopping")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Card name").assertDoesNotExist()
        nickname() shouldBe "SBI Card"

        compose.onNodeWithContentDescription("Rename card").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Shopping")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runCatching { compose.onNodeWithText("Shopping").assertExists() }.isSuccess
        }

        nickname() shouldBe "Shopping"
    }

    @Test
    fun `an empty name shows the bank's name`() {
        show()

        compose.onNodeWithContentDescription("Rename card").performClick()
        compose.onNodeWithText("Leave it empty to show SBI").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runCatching { compose.onNodeWithText("SBI").assertExists() }.isSuccess
        }

        nickname() shouldBe ""
    }
}