package com.anooppatel.cardtracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anooppatel.cardtracker.engine.EmiInstallment
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.PaymentStatus
import com.anooppatel.cardtracker.engine.ReminderKind
import com.anooppatel.cardtracker.engine.StatementAnchor
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class CardRepositoryTest {

    private lateinit var db: AppDatabase

    private val sbi = CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI", statementDay = 8, dueOffsetDays = 20)
    private val icici = CardEntity(bank = "ICICI", last4 = "2222", nickname = "ICICI", statementDay = 16, dueOffsetDays = 18)

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
    private fun spend(amount: Paise, date: LocalDate) = LedgerEntry(EntryType.SPEND, amount, date)

    /** A repository whose "today" is always [today]. */
    private fun repositoryOn(today: LocalDate): CardRepository {
        val zone = ZoneId.of("Asia/Kolkata")
        return CardRepository(db, Clock.fixed(today.atStartOfDay(zone).toInstant(), zone))
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `a card without a statement yet has no summary`() = runTest {
        val repo = repositoryOn(day(10, 31))
        val id = repo.addCard(sbi)

        val overview = repo.observeOverview(id).first()!!

        overview.card shouldBe sbi.copy(id = id)
        overview.summary.shouldBeNull()
        overview.reminder.shouldBeNull()
    }

    @Test
    fun `your SBI card on 31 Oct - last bill paid, next bill building up`() = runTest {
        val repo = repositoryOn(day(10, 31))
        val id = repo.addCard(sbi)
        repo.saveStatement(id, StatementAnchor(day(10, 8), rs(3595)))
        repo.addEntry(id, LedgerEntry(EntryType.PAYMENT, rs(3595), day(10, 10)))
        repo.addEntry(id, LedgerEntry(EntryType.SPEND, rs(2549, 39), day(10, 10), convertedToEmi = true))
        repo.addEntry(id, spend(rs(2692, 61), day(10, 20)), description = "placeholder")
        repo.addInstallments(id, listOf(EmiInstallment(day(11, 8), rs(196, 40), rs(57, 79), rs(10, 40))))

        val overview = repo.observeOverview(id).first()!!

        overview.summary!!.lastStatement.status shouldBe PaymentStatus.PAID
        overview.summary!!.nextBillSoFar.closing shouldBe rs(2957, 20)
        overview.summary!!.nextBillSoFar.cycle.dueDate shouldBe day(11, 28)
        overview.amountThatMayMove shouldBe Paise.ZERO
        overview.reminder.shouldBeNull()
    }

    @Test
    fun `an unpaid bill near its due date comes with a reminder`() = runTest {
        val repo = repositoryOn(day(10, 25))
        val id = repo.addCard(sbi)
        repo.saveStatement(id, StatementAnchor(day(10, 8), rs(3595)))

        val reminder = repo.observeOverview(id).first()!!.reminder!!

        reminder.kind shouldBe ReminderKind.DUE_SOON
        reminder.remaining shouldBe rs(3595)
    }

    @Test
    fun `spends on the last days of the cycle are flagged as may move`() = runTest {
        val repo = repositoryOn(day(11, 8))
        val id = repo.addCard(sbi)
        repo.saveStatement(id, StatementAnchor(day(10, 8), rs(0)))
        repo.addEntry(id, spend(rs(300), day(11, 8)))
        repo.addEntry(id, spend(rs(100), day(11, 1)))

        repo.observeOverview(id).first()!!.amountThatMayMove shouldBe rs(300)
    }

    @Test
    fun `a statement entered on its own day counts straight away`() = runTest {
        val repo = repositoryOn(day(11, 8))
        val id = repo.addCard(sbi)
        repo.saveStatement(id, StatementAnchor(day(11, 8), rs(2957, 20)))

        val summary = repo.observeOverview(id).first()!!.summary!!
        summary.lastStatement.status shouldBe PaymentStatus.UNPAID
        summary.lastStatement.remaining shouldBe rs(2957, 20)
        summary.nextBillSoFar.cycle.statementDate shouldBe day(12, 8)
    }

    @Test
    fun `an impossible card or statement date is rejected, and nothing is saved`() = runTest {
        val repo = repositoryOn(day(10, 31))
        shouldThrow<IllegalArgumentException> { sbi.copy(statementDay = 0) }
        shouldThrow<IllegalArgumentException> { sbi.copy(dueOffsetDays = 0) }

        val id = repo.addCard(sbi)
        shouldThrow<IllegalArgumentException> { repo.saveStatement(id, StatementAnchor(day(10, 9), rs(3595))) } // not the 8th
        shouldThrow<IllegalArgumentException> { repo.saveStatement(id, StatementAnchor(day(11, 8), rs(3595))) } // not yet
        shouldThrow<IllegalArgumentException> { repo.saveStatement(99, StatementAnchor(day(10, 8), rs(3595))) } // no such card

        repo.observeOverview(id).first()!!.summary.shouldBeNull()
    }

    @Test
    fun `an unknown card has no overview`() = runTest {
        repositoryOn(day(10, 31)).observeOverview(42).first().shouldBeNull()
    }

    @Test
    fun `all overviews come in the order the cards were added`() = runTest {
        val repo = repositoryOn(day(10, 31))
        repo.observeAllOverviews().first().shouldBeEmpty()

        repo.addCard(sbi)
        repo.addCard(icici)

        repo.observeAllOverviews().first().map { it.card.bank } shouldBe listOf("SBI", "ICICI")
    }

    // Room watches the tables on its own background threads, so this test waits in real time (runBlocking)
    @Test
    fun `adding a spend updates the next bill by itself`() = runBlocking {
        val repo = repositoryOn(day(10, 31))
        val id = repo.addCard(sbi)
        repo.saveStatement(id, StatementAnchor(day(10, 8), rs(0)))

        val emissions = Channel<CardOverview?>(Channel.UNLIMITED)
        val collector = launch { repo.observeOverview(id).collect { emissions.send(it) } }

        withTimeout(5_000) {
            emissions.receive()!!.summary!!.nextBillSoFar.closing shouldBe Paise.ZERO

            repo.addEntry(id, spend(rs(450), day(10, 25)))

            // Nobody asks again: the flow pushes the new total on its own
            var latest = emissions.receive()
            while (latest!!.summary!!.nextBillSoFar.closing == Paise.ZERO) latest = emissions.receive()
            latest.summary!!.nextBillSoFar.closing shouldBe rs(450)
        }
        collector.cancel()
    }

    @Test
    fun `a bill generated after your last entered statement is marked as an estimate`() = runTest {
        val before = repositoryOn(day(11, 8))
        val id = before.addCard(sbi)
        before.saveStatement(id, StatementAnchor(day(10, 8), rs(3595)))

        before.observeOverview(id).first()!!.lastBillIsEstimate shouldBe false // the 8 Oct bill, as entered

        val after = repositoryOn(day(11, 9)) // the 8 Nov bill now exists, but its total isn't entered
        after.observeOverview(id).first()!!.lastBillIsEstimate shouldBe true
    }

    @Test
    fun `a card and its first statement are saved together`() = runTest {
        val repo = repositoryOn(day(12, 13))

        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(1200)))

        repo.observeOverview(id).first()!!.summary!!.lastStatement.remaining shouldBe rs(1200)
    }

    @Test
    fun `if the first statement is rejected, the card isn't saved either`() = runTest {
        val repo = repositoryOn(day(12, 13))

        shouldThrow<IllegalArgumentException> { repo.addCard(sbi, StatementAnchor(day(12, 9), rs(1200))) }

        repo.observeAllOverviews().first().shouldBeEmpty()
    }

    @Test
    fun `knows a card it already has, whatever the capitals`() = runTest {
        val repo = repositoryOn(day(12, 13))
        repo.addCard(sbi)

        repo.hasCard("sbi", "1111") shouldBe true
        repo.hasCard("SBI", "2222") shouldBe false
        repo.hasCard("ICICI", "1111") shouldBe false
    }

    @Test
    fun `an entry can be removed by its id, and the bill follows`() = runTest {
        val repo = repositoryOn(day(12, 13))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(0)))
        val entryId = repo.addEntry(id, spend(rs(450), day(12, 10)))
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.closing shouldBe rs(450)

        repo.deleteEntry(entryId)
        repo.deleteEntry(entryId) // a second time does nothing

        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.closing shouldBe rs(0)
    }

    @Test
    fun `the overview says which statement you entered last`() = runTest {
        val repo = repositoryOn(day(12, 13))
        val id = repo.addCard(sbi)
        repo.observeOverview(id).first()!!.anchorDate.shouldBeNull()

        repo.saveStatement(id, StatementAnchor(day(11, 8), rs(2957)))

        repo.observeOverview(id).first()!!.anchorDate shouldBe day(11, 8)
    }
    @Test
    fun `a spend the statement doesn't list is counted on the next bill`() = runTest {
        val repo = repositoryOn(day(1, 9, 2027))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val swiggy = repo.addEntry(id, spend(rs(450), day(1, 7, 2027)))

        repo.saveStatement(id, StatementAnchor(day(1, 8, 2027), rs(2957)), billedLater = setOf(swiggy))

        repo.observeEntries(id).first().single().postedDate shouldBe day(1, 9, 2027)
        val next = repo.observeOverview(id).first()!!.summary!!.nextBillSoFar
        next.cycle.statementDate shouldBe day(2, 8, 2027)
        next.charges shouldBe rs(450)
    }

    @Test
    fun `saving the statement again can put the spend back on it`() = runTest {
        val repo = repositoryOn(day(1, 9, 2027))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val swiggy = repo.addEntry(id, spend(rs(450), day(1, 7, 2027)))
        repo.saveStatement(id, StatementAnchor(day(1, 8, 2027), rs(2957)), billedLater = setOf(swiggy))

        repo.saveStatement(id, StatementAnchor(day(1, 8, 2027), rs(3407)))

        repo.observeEntries(id).first().single().postedDate.shouldBeNull()
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.charges shouldBe rs(0)
    }

    @Test
    fun `only a spend from just before the statement can be billed later, or nothing is saved`() = runTest {
        val repo = repositoryOn(day(1, 9, 2027))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val early = repo.addEntry(id, spend(rs(450), day(1, 2, 2027)))

        shouldThrow<IllegalArgumentException> {
            repo.saveStatement(id, StatementAnchor(day(1, 8, 2027), rs(2957)), billedLater = setOf(early))
        }

        repo.observeOverview(id).first()!!.anchorDate shouldBe day(12, 8)
    }

    @Test
    fun `the ledger estimates a statement, with or without the late spends`() = runTest {
        val repo = repositoryOn(day(1, 9, 2027))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        repo.addEntry(id, LedgerEntry(EntryType.PAYMENT, rs(2957), day(12, 20)))
        repo.addEntry(id, spend(rs(450), day(12, 13)))
        val swiggy = repo.addEntry(id, spend(rs(300), day(1, 7, 2027)))

        val stored = repo.observeLedger(id).first()!!

        stored.spendsNear(day(1, 8, 2027)).map { it.id } shouldBe listOf(swiggy)
        stored.estimate(day(1, 8, 2027), billedLater = emptySet()) shouldBe rs(750)
        stored.estimate(day(1, 8, 2027), billedLater = setOf(swiggy)) shouldBe rs(450)
        stored.estimate(day(12, 8), billedLater = emptySet()).shouldBeNull()
    }

    @Test
    fun `an entry can be changed, and the bill follows`() = runTest {
        val repo = repositoryOn(day(12, 13))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val swiggy = repo.addEntry(id, spend(rs(450), day(12, 10)), description = "Swiggy")

        repo.updateEntry(repo.entry(swiggy)!!.copy(amountPaise = 50_000, description = "Zomato"))

        repo.entry(swiggy)!!.description shouldBe "Zomato"
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.charges shouldBe rs(500)
    }

    @Test
    fun `an impossible change is rejected`() = runTest {
        val repo = repositoryOn(day(12, 13))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val swiggy = repo.addEntry(id, spend(rs(450), day(12, 10)))

        shouldThrow<IllegalArgumentException> { repo.updateEntry(repo.entry(swiggy)!!.copy(amountPaise = 0)) }

        repo.entry(swiggy)!!.amountPaise shouldBe 45_000
    }

    @Test
    fun `deleting a card deletes everything stored for it, and nothing else`() = runTest {
        val repo = repositoryOn(day(12, 13))
        val sbiId = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val iciciId = repo.addCard(icici, StatementAnchor(day(11, 16), rs(800)))
        val swiggy = repo.addEntry(sbiId, spend(rs(450), day(12, 10)))
        repo.addEntry(iciciId, spend(rs(300), day(12, 10)))

        repo.deleteCard(sbiId)

        repo.observeOverview(sbiId).first().shouldBeNull()
        repo.entry(swiggy).shouldBeNull()
        repo.observeAllOverviews().first().map { it.card.id } shouldBe listOf(iciciId)
        repo.observeEntries(iciciId).first().size shouldBe 1
    }
    private val phone = EmiPlan(firstBill = day(11, 8), months = 12, monthly = rs(238, 52), firstMonth = rs(264, 59))

    @Test
    fun `an EMI adds its line to each bill, but not to the ones already in a statement total`() = runTest {
        val repo = repositoryOn(day(12, 20))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))

        repo.addEmi(id, phone, name = "Phone")

        val next = repo.observeOverview(id).first()!!.summary!!.nextBillSoFar
        next.emi shouldBe rs(238, 52)
        next.closing shouldBe rs(2957) + rs(238, 52)
        repo.observeEmis(id).first().single().name shouldBe "Phone"
    }

    @Test
    fun `an EMI must start on one of the card's statement dates`() = runTest {
        val repo = repositoryOn(day(12, 20))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))

        shouldThrow<IllegalArgumentException> { repo.addEmi(id, phone.copy(firstBill = day(11, 16))) }

        repo.observeEmis(id).first().shouldBeEmpty()
    }

    @Test
    fun `an EMI can be changed or deleted, and the bill follows`() = runTest {
        val repo = repositoryOn(day(12, 20))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val emiId = repo.addEmi(id, phone)

        repo.updateEmi(repo.emi(emiId)!!.copy(months = 2)) // ended with the 8 Dec bill
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.emi shouldBe Paise.ZERO

        repo.updateEmi(repo.emi(emiId)!!.copy(months = 12, monthlyPaise = 25_000))
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.emi shouldBe rs(250)

        repo.deleteEmi(emiId)
        repo.emi(emiId).shouldBeNull()
        repo.observeOverview(id).first()!!.summary!!.nextBillSoFar.emi shouldBe Paise.ZERO
    }

    @Test
    fun `deleting a card deletes its EMIs`() = runTest {
        val repo = repositoryOn(day(12, 20))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val emiId = repo.addEmi(id, phone)

        repo.deleteCard(id)

        repo.emi(emiId).shouldBeNull()
    }

    @Test
    fun `a card can be renamed, and its bills stay the same`() = runTest {
        val repo = repositoryOn(day(12, 20))
        val id = repo.addCard(sbi, StatementAnchor(day(12, 8), rs(2957)))
        val before = repo.observeOverview(id).first()!!

        repo.renameCard(id, "  Shopping card  ")

        val after = repo.observeOverview(id).first()!!
        after.card shouldBe before.card.copy(nickname = "Shopping card")
        after.summary shouldBe before.summary
        repo.renameCard(id, "x".repeat(MAX_NICKNAME_LENGTH + 10))
        repo.observeOverview(id).first()!!.card.nickname shouldBe "x".repeat(MAX_NICKNAME_LENGTH)
        repo.renameCard(id, "   ")
        repo.observeOverview(id).first()!!.card.nickname shouldBe ""
    }
}
