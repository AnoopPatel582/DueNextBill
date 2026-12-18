package com.anooppatel.cardtracker.ui.emi

import androidx.compose.ui.test.assertIsDisplayed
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
import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.data.IncomingSms
import com.anooppatel.cardtracker.data.SmsImporter
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.data.SmsStatus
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

// The real screen, ViewModel and repository together, on a database in memory. "Today" is 20 Dec 2026.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class EmiScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDate.of(2026, 12, 20).atStartOfDay(zone).toInstant(), zone)
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var done = false

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CardRepository(db, clock)
        val sbi = CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI Card", statementDay = 8, dueOffsetDays = 20)
        sbiId = repository.addCard(sbi, StatementAnchor(LocalDate.of(2026, 12, 8), Paise.ofRupees(2957)))
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Opens the form to add an EMI, or with [emiId], to change that one. [smsId] is the bank SMS it opened from. */
    private fun show(emiId: Long? = null, smsId: Long? = null) {
        val route = when {
            emiId != null -> SavedStateHandle(mapOf("emiId" to emiId))
            smsId != null -> SavedStateHandle(mapOf("cardId" to sbiId, "smsId" to smsId))
            else -> SavedStateHandle(mapOf("cardId" to sbiId))
        }
        val viewModel = EmiViewModel(repository, clock, route, SmsReview(db))
        compose.setContent { DueNextBillTheme { EmiScreen(onDone = { done = true }, viewModel = viewModel) } }
        compose.waitUntil(5_000) {
            compose.waitForIdle() // lets the main thread pick up the database's answer
            runCatching { compose.onNodeWithText("SBI Card •• 1111").assertExists() }.isSuccess
        }
    }

    private fun waitUntilDone() = compose.waitUntil(5_000) {
        compose.waitForIdle()
        done
    }

    private fun emis(): List<EmiPlanEntity> = runBlocking { repository.observeEmis(sbiId).first() }

    @Test
    fun `an EMI from last month is added with its own first amount`() {
        show()
        compose.onNodeWithText("8 Jan 2027").assertIsDisplayed() // the next statement, by default

        compose.onNodeWithText("Monthly amount").performTextInput("238.52")
        compose.onNodeWithText("Months").performTextInput("12")
        compose.onNodeWithContentDescription("Earlier statement").performClick()
        compose.onNodeWithContentDescription("Earlier statement").performClick()
        compose.onNodeWithText("The first EMI was a different amount").performClick()
        compose.onNodeWithText("First EMI amount").performTextInput("264.59")
        compose.onNodeWithText("Name (optional)").performScrollTo().performTextInput("Phone")
        compose.onNodeWithText("Your 8 Dec statement total already includes the first 2", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        waitUntilDone()

        emis().single().toEngine() shouldBe
                EmiPlan(LocalDate.of(2026, 11, 8), 12, Paise.ofRupees(238, 52), Paise.ofRupees(264, 59))
        emis().single().name shouldBe "Phone"
    }

    @Test
    fun `from SBI's EMI SMS, the name and months are filled in, and saving marks the spend it came from`() {
        val day = LocalDate.of(2026, 12, 12)
        val spend = runBlocking { repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(2549, 39), day.minusDays(2)), "Amazon") }
        val smsId = runBlocking {
            val body = "Dear SBI Credit Cardholder, Your EMI Booking amount of Rs.2549.39 at AMAZONPAYINDIAP has been converted " +
                "to 12 EMIs at 17 percent reducing rate of interest and Processing Fee of Rs.0 on 12/12/2026. TnC apply."
            SmsImporter(db, clock).import(IncomingSms("VM-SBICRD-S", body, day.atTime(11, 0).atZone(zone).toInstant()))
            db.smsDao().all().single().id
        }
        show(smsId = smsId)
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runCatching { compose.onNodeWithText("AMAZONPAYINDIAP").assertExists() }.isSuccess
        }

        compose.onNodeWithText("Monthly amount").performTextInput("238.52")
        compose.onNodeWithText("Save").performClick()
        waitUntilDone()

        emis().single().name shouldBe "AMAZONPAYINDIAP"
        emis().single().months shouldBe 12
        runBlocking {
            repository.entry(spend)!!.convertedToEmi shouldBe true
            db.smsDao().byId(smsId)!!.status shouldBe SmsStatus.DONE
        }
    }

    @Test
    fun `nothing is saved while a box is wrong`() {
        show()

        compose.onNodeWithText("Save").performClick()

        compose.onNodeWithText("Enter the monthly amount, like 238.52").assertIsDisplayed()
        compose.onNodeWithText("Enter how many months, like 12").assertIsDisplayed()
        emis().shouldBeEmpty()
    }

    private fun addPhone(): Long =
        runBlocking { repository.addEmi(sbiId, EmiPlan(LocalDate.of(2026, 11, 8), 12, Paise.ofRupees(250)), "Phone") }

    @Test
    fun `an EMI opens filled in, and a change is saved to it`() {
        val id = addPhone()
        show(emiId = id)
        compose.onNodeWithText("Edit EMI").assertIsDisplayed()
        compose.onNodeWithText("8 Nov 2026").assertIsDisplayed()

        compose.onNodeWithText("250").performTextReplacement("238.52")
        compose.onNodeWithText("Save").performClick()
        waitUntilDone()

        emis().single().monthlyPaise shouldBe 23_852
        emis().single().id shouldBe id
    }

    @Test
    fun `an EMI can be deleted, after asking`() {
        show(emiId = addPhone())

        compose.onNodeWithText("Delete EMI").performScrollTo().performClick()
        compose.onNodeWithText("Keep").performClick() // changed your mind: nothing happens
        emis().size shouldBe 1
        compose.onNodeWithText("Delete EMI").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        waitUntilDone()

        emis().shouldBeEmpty()
    }
}