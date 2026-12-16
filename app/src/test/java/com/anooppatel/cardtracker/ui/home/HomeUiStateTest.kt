package com.anooppatel.cardtracker.ui.home

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.engine.EmiInstallment
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.amountThatMayMove
import com.anooppatel.cardtracker.engine.cardSummary
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

// The overviews come from the real engine, so these tests check the words against real numbers.
class HomeUiStateTest {

    private val sbi = CardEntity(1, "SBI", "1111", "SBI Card", statementDay = 8, dueOffsetDays = 20)
    private val icici = CardEntity(2, "ICICI", "2222", "ICICI Card", statementDay = 16, dueOffsetDays = 18)
    private val sbiEmi = EmiInstallment(day(11, 8), principal = rs(196, 40), interest = rs(57, 79), tax = rs(10, 40))

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int) = LocalDate.of(2026, month, dayOfMonth)
    private fun spend(amount: Paise, date: LocalDate) = LedgerEntry(EntryType.SPEND, amount, date)
    private fun payment(amount: Paise, date: LocalDate) = LedgerEntry(EntryType.PAYMENT, amount, date)

    private fun overview(
        card: CardEntity,
        today: LocalDate,
        anchor: StatementAnchor,
        entries: List<LedgerEntry> = emptyList(),
        installments: List<EmiInstallment> = emptyList(),
    ): CardOverview {
        val summary = cardSummary(anchor, card.billingConfig(), entries, installments, today)
        return CardOverview(
            card = card,
            summary = summary,
            amountThatMayMove = amountThatMayMove(summary.nextBillSoFar.cycle, entries),
            reminder = null,
            lastBillIsEstimate = summary.lastStatement.cycle.statementDate != anchor.statementDate,
        )
    }

    /** The 8 Oct SBI bill of ₹3,595 on [today]. */
    private fun sbiOn(today: LocalDate, vararg entries: LedgerEntry) =
        overview(sbi, today, StatementAnchor(day(10, 8), rs(3595)), entries.toList())

    @Test
    fun `the design's home screen - both bills paid, next ones building up`() {
        val today = day(11, 6)
        val sbiPaid = overview(
            sbi, today, StatementAnchor(day(10, 8), rs(3595)),
            entries = listOf(payment(rs(3595), day(10, 10)), spend(rs(2692, 61), day(10, 20))),
            installments = listOf(sbiEmi),
        )
        val iciciPaid = overview(
            icici, today, StatementAnchor(day(10, 16), rs(800)),
            entries = listOf(payment(rs(800), day(10, 20)), spend(rs(1245, 50), day(10, 25))),
        )

        val state = homeUiState(listOf(sbiPaid, iciciPaid), today)

        state.today shouldBe "Fri, 6 Nov"
        state.banner shouldBe
                Banner("Nothing due right now", "₹0", "Next due: SBI Card, 28 Nov · about ₹2,957 so far")
        state.cards[0] shouldBe CardTile(
            id = 1,
            bank = "SBI",
            name = "SBI Card",
            last4 = "1111",
            chip = Chip("Paid", Tone.GOOD),
            lastBill = null,
            nextBill = BillFigure("Next bill so far", "₹2,957.20", "Statement · Due", "8 Nov · 28 Nov"),
            notes = listOf("Includes EMI ₹264.59.", "Closes on 8 Nov, in 2 days."),
        )
        state.cards[1].nextBill!!.amount shouldBe "₹1,245.50"
        state.cards[1].notes.shouldBeEmpty()
    }

    @Test
    fun `an unpaid bill shows what is left, and that the next bill includes it`() {
        val today = day(10, 25)

        val state = homeUiState(
            listOf(sbiOn(today, payment(rs(1000), day(10, 10)), spend(rs(450), day(10, 20)))),
            today,
        )

        state.banner shouldBe Banner("Left to pay", "₹2,595.00", "SBI Card, due 28 Oct · 3 days left")
        val tile = state.cards.single()
        tile.chip shouldBe Chip("Due in 3 days", Tone.ATTENTION)
        tile.lastBill shouldBe BillFigure("Left to pay", "₹2,595.00", "8 Oct bill", "Due 28 Oct")
        tile.nextBill!!.amount shouldBe "₹3,045.00" // 2595 unpaid + 450
        tile.notes shouldContain "Next bill includes ₹2,595.00 still unpaid."
    }

    @Test
    fun `the chip counts down calmly to the due date and past it`() {
        fun chipOn(today: LocalDate) = homeUiState(listOf(sbiOn(today)), today).cards.single().chip

        chipOn(day(10, 10)) shouldBe Chip("Due in 18 days", Tone.NEUTRAL)
        chipOn(day(10, 27)) shouldBe Chip("Due tomorrow", Tone.ATTENTION)
        chipOn(day(10, 28)) shouldBe Chip("Due today", Tone.ATTENTION)
        chipOn(day(10, 30)) shouldBe Chip("Past due date", Tone.ATTENTION)
    }

    @Test
    fun `with two unpaid bills, the banner adds them up and names the earliest`() {
        val today = day(10, 25)
        val iciciDue = overview(icici, today, StatementAnchor(day(10, 16), rs(800)))

        homeUiState(listOf(iciciDue, sbiOn(today)), today).banner shouldBe
                Banner("Left to pay", "₹4,395.00", "First: SBI Card, due 28 Oct · 3 days left")
    }

    @Test
    fun `a bill you haven't confirmed yet is called an estimate`() {
        val today = day(11, 9) // the 8 Nov statement exists, but its total isn't entered

        val state = homeUiState(listOf(sbiOn(today, payment(rs(3595), day(10, 10)), spend(rs(450), day(10, 20)))), today)

        state.banner!!.label shouldBe "Left to pay · estimate"
        state.cards.single().notes.first() shouldBe
                "The 8 Nov bill is our estimate until you add its statement total."
    }

    @Test
    fun `a card without a statement asks for one, and the banner says it is not counted`() {
        val today = day(10, 25)
        val noStatement = CardOverview(icici, summary = null, amountThatMayMove = null, reminder = null)

        val state = homeUiState(listOf(sbiOn(today), noStatement), today)

        state.banner!!.detail shouldBe "SBI Card, due 28 Oct · 3 days left\nNot counted yet: ICICI Card"
        state.cards[1].chip.shouldBeNull()
        state.cards[1].nextBill.shouldBeNull()
        state.cards[1].notes shouldContainExactly listOf("Add your last statement total to see this card's bills.")
    }

    @Test
    fun `without any statement there is no banner, rather than a false nothing due`() {
        val noStatement = CardOverview(sbi, summary = null, amountThatMayMove = null, reminder = null)

        homeUiState(listOf(noStatement), day(10, 25)).banner.shouldBeNull()
        homeUiState(emptyList(), day(10, 25)).banner.shouldBeNull()
    }

    @Test
    fun `a spend on the closing day is flagged as may move`() {
        val today = day(11, 8)

        homeUiState(listOf(sbiOn(today, payment(rs(3595), day(10, 10)), spend(rs(300), today))), today)
            .cards.single().notes shouldContainExactly
                listOf("₹300.00 may move to the bill after this one.", "Closes today.")
    }

    @Test
    fun `an overpaid card is explained and nothing is due`() {
        val today = day(10, 25)

        val state = homeUiState(listOf(sbiOn(today, payment(rs(4000), day(10, 10)))), today)

        state.banner shouldBe Banner("Nothing due right now", "₹0", "No new spends to bill yet")
        state.cards.single().nextBill!!.amount shouldBe "-₹405.00"
        state.cards.single().notes shouldContainExactly listOf("You've paid more than you owe. The bank will adjust it.")
    }

    @Test
    fun `paying a bill that the bank rounded leaves nothing due, and no talk of a few paise`() {
        fun stateOn(today: LocalDate): HomeUiState {
            val paid = overview(
                sbi, today, StatementAnchor(day(11, 8), rs(2957, 20)),
                entries = listOf(payment(rs(2957), day(11, 20))),
            )
            return homeUiState(listOf(paid), today)
        }

        val afterDueDate = stateOn(day(12, 1))
        afterDueDate.banner shouldBe Banner("Nothing due right now", "₹0", "No new spends to bill yet")
        afterDueDate.cards.single().chip shouldBe Chip("Paid", Tone.GOOD)
        afterDueDate.cards.single().lastBill.shouldBeNull()

        // The 20 paise is all there is on the 8 Dec bill
        stateOn(day(12, 13)).cards.single().chip shouldBe Chip("Nothing due", Tone.GOOD)
    }
    @Test
    fun `a bill we only estimated asks for its statement total`() {
        val state = homeUiState(listOf(sbiOn(day(11, 10))), day(11, 10))

        state.cards.single().statementAction shouldBe "Add the 8 Nov statement total"
    }

    @Test
    fun `on the statement day, it asks for today's statement`() {
        val state = homeUiState(listOf(sbiOn(day(11, 8))), day(11, 8))

        state.cards.single().statementAction shouldBe "Add today's statement total"
    }

    @Test
    fun `with the latest statement entered, there's nothing to ask`() {
        val state = homeUiState(listOf(sbiOn(day(10, 20))), day(10, 20))

        state.cards.single().statementAction.shouldBeNull()
    }
}
