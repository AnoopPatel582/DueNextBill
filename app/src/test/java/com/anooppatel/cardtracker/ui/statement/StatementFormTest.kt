package com.anooppatel.cardtracker.ui.statement

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardLedger
import com.anooppatel.cardtracker.data.LedgerEntryEntity
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

class StatementFormTest {

    private val sbi = BillingConfig(statementDay = 8, dueOffsetDays = 20)
    private val card = CardEntity(1, "SBI", "1111", "SBI Card", statementDay = 8, dueOffsetDays = 20)

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2027) = LocalDate.of(year, month, dayOfMonth)
    private fun spend(id: Long, rupees: Long, date: LocalDate, note: String = "", posted: LocalDate? = null) =
        LedgerEntryEntity(id, 1, EntryType.SPEND, rupees * 100, date, description = note, postedDate = posted)

    /** SBI with the 8 Dec total of ₹2,957 entered, a ₹450 spend on 13 Dec and a ₹300 Swiggy order on 7 Jan. */
    private fun ledger(swiggyPosted: LocalDate? = null) = CardLedger(
        card = card,
        anchor = StatementAnchor(day(12, 8, 2026), rs(2957)),
        entries = listOf(spend(1, 450, day(12, 13, 2026)), spend(2, 300, day(1, 7), "Swiggy", swiggyPosted)),
        installments = emptyList(),
    )

    @Test
    fun `on a normal day, you enter the latest statement`() {
        statementDates(sbi, anchorDate = day(12, 8, 2026), today = day(1, 15)) shouldContainExactly listOf(day(1, 8))
    }

    @Test
    fun `on a statement day, today's statement is offered too, after the last one`() {
        statementDates(sbi, anchorDate = day(11, 8, 2026), today = day(1, 8)) shouldContainExactly listOf(day(12, 8, 2026), day(1, 8))
    }

    @Test
    fun `a statement older than the one you entered isn't offered`() {
        statementDates(sbi, anchorDate = day(1, 8), today = day(1, 8)) shouldContainExactly listOf(day(1, 8))
    }

    @Test
    fun `the bank's total is compared with ours, calmly`() {
        comparison(rs(2957, 20), rs(2957, 20), null)!!.title shouldBe "Matches our estimate exactly."
        comparison(rs(2957), rs(2957, 20), null)!!.title shouldBe "Matches our estimate, to the rupee."
        comparison(rs(3222), rs(2957), null)!!.let {
            it.title shouldBe "₹265.00 more than our estimate."
            it.matches shouldBe false
        }
        comparison(rs(2507), rs(2957), null)!!.title shouldBe "₹450.00 less than our estimate."
    }

    @Test
    fun `entering a statement again says what it replaces`() {
        comparison(rs(3000), estimate = null, entered = rs(2957))!!.title shouldBe "You entered ₹2,957.00 for this statement before."
        comparison(rs(3000), estimate = null, entered = null).shouldBeNull()
    }

    @Test
    fun `the screen lists the spends from just before the statement, and the estimate follows the ticks`() {
        val state = statementUiState(ledger(), StatementForm(total = "3407"), today = day(1, 9))

        state.card shouldBe "SBI •• 1111"
        state.dates shouldContainExactly listOf(DateChoice(day(1, 8), "8 Jan"))
        state.spends shouldContainExactly listOf(NearSpend(2, "₹300.00 · Swiggy", "7 Jan", ticked = false))
        state.nextStatement shouldBe "8 Feb"
        state.comparison!!.title shouldBe "₹300.00 less than our estimate."

        val ticked = statementUiState(ledger(), StatementForm(total = "3407", billedLater = setOf(2)), today = day(1, 9))
        ticked.comparison!!.title shouldBe "Matches our estimate exactly."
    }

    @Test
    fun `a spend you marked before stays ticked until you change it`() {
        val state = statementUiState(ledger(swiggyPosted = day(1, 9)), StatementForm(), today = day(1, 9))

        state.spends.single().ticked shouldBe true
    }

    @Test
    fun `the total must be a number`() {
        StatementForm(total = "").error() shouldBe "Enter the total amount due, like 2957.20"
        StatementForm(total = "2,957.20").error().shouldBeNull()
    }

    @Test
    fun `on a statement day with the last total entered, today's statement is chosen`() {
        val jan8 = ledger().copy(anchor = StatementAnchor(day(12, 8, 2026), rs(2957)))

        statementUiState(jan8, StatementForm(), today = day(1, 8)).date shouldBe day(1, 8)
        statementUiState(jan8, StatementForm(), today = day(12, 20, 2026)).date shouldBe day(12, 8, 2026) // to correct it
    }
}