package com.anooppatel.cardtracker.engine

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate

// A spend made just before the statement that the bank bills a month later, and how the estimate is checked.
class LatePostingTest {

    private val sbi = BillingConfig(statementDay = 8, dueOffsetDays = 20)
    private val dec8 = StatementAnchor(day(12, 8), rs(2957))

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
    private fun spend(amount: Paise, date: LocalDate, posted: LocalDate? = null) =
        LedgerEntry(EntryType.SPEND, amount, date, postedDate = posted)

    @Test
    fun `a spend posted after the statement is on the next bill`() {
        val swiggy = spend(rs(450), day(1, 7, 2027), posted = day(1, 9, 2027))
        val jan = cycleFor(day(1, 8, 2027), sbi)
        val feb = cycleFor(day(1, 9, 2027), sbi)

        billFor(jan, Paise.ZERO, listOf(swiggy), emptyList()).charges shouldBe Paise.ZERO
        billFor(feb, Paise.ZERO, listOf(swiggy), emptyList()).charges shouldBe rs(450)
    }

    @Test
    fun `once the 8 Jan total is in, a late spend from 7 Jan is still counted on the 8 Feb bill`() {
        val jan8 = StatementAnchor(day(1, 8, 2027), rs(300))
        val onTime = spend(rs(300), day(1, 6, 2027))
        val late = spend(rs(450), day(1, 7, 2027), posted = day(1, 9, 2027))

        val bills = billsSince(jan8, sbi, listOf(onTime, late), emptyList(), today = day(1, 20, 2027))

        bills.single().closing shouldBe rs(300 + 450) // the unpaid 8 Jan bill, plus the late spend
    }

    @Test
    fun `an entry can't be posted before it was made`() {
        shouldThrow<IllegalArgumentException> { spend(rs(450), day(1, 7, 2027), posted = day(1, 6, 2027)) }
    }

    @Test
    fun `the estimate counts forward from the last statement you entered`() {
        val entries = listOf(
            LedgerEntry(EntryType.PAYMENT, rs(2957), day(12, 20)),
            spend(rs(450), day(12, 13)),
            spend(rs(300), day(1, 7, 2027)),
        )

        val bill = estimatedBill(day(1, 8, 2027), dec8, sbi, entries, emptyList())!!

        bill.cycle.statementDate shouldBe day(1, 8, 2027)
        bill.closing shouldBe rs(750)
    }

    @Test
    fun `the estimate leaves out a spend the bank billed later`() {
        val entries = listOf(spend(rs(450), day(12, 13)), spend(rs(300), day(1, 7, 2027), posted = day(1, 9, 2027)))

        estimatedBill(day(1, 8, 2027), dec8, sbi, entries, emptyList())!!.closing shouldBe rs(2957 + 450)
    }

    @Test
    fun `a statement you already entered has nothing to estimate`() {
        estimatedBill(day(12, 8), dec8, sbi, emptyList(), emptyList()).shouldBeNull()
        estimatedBill(day(11, 8), dec8, sbi, emptyList(), emptyList()).shouldBeNull()
    }

    @Test
    fun `the estimate is only for a real statement date`() {
        shouldThrow<IllegalArgumentException> { estimatedBill(day(1, 9, 2027), dec8, sbi, emptyList(), emptyList()) }
    }
}