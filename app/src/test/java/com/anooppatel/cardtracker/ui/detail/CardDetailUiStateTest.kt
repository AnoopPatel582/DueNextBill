package com.anooppatel.cardtracker.ui.detail

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.data.LedgerEntryEntity
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.amountThatMayMove
import com.anooppatel.cardtracker.engine.cardSummary
import com.anooppatel.cardtracker.ui.emi.EmiRow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

// The overview comes from the real engine, so the lines are checked against real numbers.
class CardDetailUiStateTest {

    private val sbi = CardEntity(1, "SBI", "1111", "SBI Card", statementDay = 8, dueOffsetDays = 20)
    private val dec8 = StatementAnchor(LocalDate.of(2026, 12, 8), Paise.ofRupees(2957))

    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
    private fun entry(id: Long, type: EntryType, rupees: Long, date: LocalDate, note: String = "", posted: LocalDate? = null) =
        LedgerEntryEntity(id, 1, type, rupees * 100, date, description = note, postedDate = posted)

    private fun stateOn(
        today: LocalDate,
        entries: List<LedgerEntryEntity>,
        anchor: StatementAnchor = dec8,
        emis: List<EmiPlanEntity> = emptyList(),
    ): CardDetailUiState {
        val engine = entries.map { it.toEngine() }
        val lines = emis.flatMap { it.toEngine().installments(sbi.billingConfig()) }
        val summary = cardSummary(anchor, sbi.billingConfig(), engine, lines, today)
        val overview = CardOverview(
            card = sbi,
            summary = summary,
            amountThatMayMove = amountThatMayMove(summary.nextBillSoFar.cycle, engine),
            reminder = null,
            lastBillIsEstimate = summary.lastStatement.cycle.statementDate != anchor.statementDate,
            anchorDate = anchor.statementDate,
        )
        return cardDetailUiState(overview, entries, today, emis)
    }

    private val december = listOf(
        entry(1, EntryType.SPEND, 450, day(12, 13)),
        entry(2, EntryType.PAYMENT, 2957, day(12, 20)),
        entry(3, EntryType.SPEND, 300, day(1, 7, 2027), "Swiggy"),
        entry(4, EntryType.SPEND, 999, day(12, 2)), // inside the 8 Dec total already
    )

    @Test
    fun `the next bill adds up line by line, like the bank's statement`() {
        val bill = stateOn(day(1, 7, 2027), december).nextBill!!

        bill.amount shouldBe "₹750.00"
        bill.dates shouldBe "Statement 8 Jan · Due 28 Jan"
        bill.lines shouldContainExactly listOf(
            Line("From last bill", "₹2,957.00"),
            Line("Paid", "− ₹2,957.00"),
            Line("Spends and fees", "₹750.00"),
            Line("Refunds", "₹0.00"),
        )
        bill.total shouldBe Line("Total so far", "₹750.00")
        bill.note shouldBe "₹300.00 of it may move to the bill after this one."
    }

    @Test
    fun `entries since the last statement, newest first, without the ones already in it`() {
        val state = stateOn(day(1, 7, 2027), december)

        state.entriesTitle shouldBe "Since your 8 Dec statement"
        state.entries shouldContainExactly listOf(
            EntryRow(3, "Swiggy", "7 Jan", "₹300.00"),
            EntryRow(2, "Payment", "20 Dec", "− ₹2,957.00"),
            EntryRow(1, "Spend", "13 Dec", "₹450.00"),
        )
        state.deleteWarning shouldBe "This removes SBI Card, its statement totals and the 4 entries you added. You can't undo this."
    }

    @Test
    fun `a spend the bank billed later is listed with the bill it's on`() {
        val jan8 = StatementAnchor(day(1, 8, 2027), Paise.ofRupees(750))
        val late = entry(5, EntryType.SPEND, 120, day(1, 7, 2027), "Uber", posted = day(1, 9, 2027))

        val state = stateOn(day(1, 10, 2027), listOf(late), anchor = jan8)

        state.entries.single() shouldBe EntryRow(5, "Uber", "7 Jan · on the 8 Feb bill", "₹120.00")
    }

    @Test
    fun `the last bill says how it stands, and offers to correct its total`() {
        val state = stateOn(day(12, 22), december.take(2))

        state.lastBill shouldBe LastBill("8 Dec bill", "₹2,957.00", "Paid in full", state.lastBill!!.chip)
        state.lastBill!!.chip!!.text shouldBe "Paid"
        state.statementAction shouldBe "Change the 8 Dec statement total"
    }

    @Test
    fun `a bill we only estimated asks for its total`() {
        val state = stateOn(day(1, 10, 2027), december)

        state.lastBill!!.title shouldBe "8 Jan bill · our estimate"
        state.lastBill!!.detail shouldBe "₹750.00 left to pay · due 28 Jan"
        state.statementAction shouldBe "Add the 8 Jan statement total"
    }
    @Test
    fun `an EMI shows in the bill's lines and in the card's list, and deleting the card mentions it`() {
        val phone = EmiPlanEntity(9, 1, "Phone", day(11, 8), 12, monthlyPaise = 23_852, firstMonthPaise = 26_459)

        val state = stateOn(day(12, 20), december.take(2), emis = listOf(phone))

        state.nextBill!!.lines.last() shouldBe Line("EMI", "₹238.52")
        state.emis shouldContainExactly listOf(EmiRow(9, "Phone", "₹238.52 a month · 8 Nov 2026 to 8 Oct 2027", "10 bills left"))
        state.deleteWarning shouldBe
                "This removes SBI Card, its statement totals, the 2 entries and the 1 EMI you added. You can't undo this."
    }

    @Test
    fun `a card with nothing added says only what goes`() {
        stateOn(day(12, 20), emptyList()).deleteWarning shouldBe "This removes SBI Card and its statement totals. You can't undo this."
    }


    @Test
    fun `a spend turned into EMI is listed as one, and only its EMI line is billed`() {
        val phone = entry(6, EntryType.SPEND, 2549, day(12, 10), "Phone").copy(convertedToEmi = true)
        val emi = EmiPlanEntity(9, 1, "Phone", day(1, 8, 2027), 12, monthlyPaise = 23_852)

        val state = stateOn(day(12, 20), listOf(phone, december[0]), emis = listOf(emi))

        state.entries.last() shouldBe EntryRow(6, "Phone", "10 Dec · Turned into EMI", "₹2,549.00")
        state.nextBill!!.lines shouldContainExactly listOf(
            Line("From last bill", "₹2,957.00"),
            Line("Paid", "₹0.00"),
            Line("Spends and fees", "₹450.00"),
            Line("Refunds", "₹0.00"),
            Line("EMI", "₹238.52"),
        )
    }
}