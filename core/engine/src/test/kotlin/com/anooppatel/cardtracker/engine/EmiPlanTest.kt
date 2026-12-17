package com.anooppatel.cardtracker.engine

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate

// The SBI EMI from the bank's schedule: 12 months from the 8 Nov 2026 bill, the first one ₹264.59.
class EmiPlanTest {

    private val sbi = BillingConfig(statementDay = 8, dueOffsetDays = 20)

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)

    private val phone = EmiPlan(firstBill = day(11, 8), months = 12, monthly = rs(238, 52), firstMonth = rs(264, 59))

    @Test
    fun `one line on each of the 12 statements, the first one different`() {
        val lines = phone.installments(sbi)

        lines.map { it.billDate }.first() shouldBe day(11, 8)
        lines.map { it.billDate }.last() shouldBe day(10, 8, 2027)
        lines.size shouldBe 12
        lines.first().total shouldBe rs(264, 59)
        lines.drop(1).map { it.total }.toSet() shouldBe setOf(rs(238, 52))
    }

    @Test
    fun `without a different first month, every line is the monthly amount`() {
        phone.copy(firstMonth = null).installments(sbi).first().total shouldBe rs(238, 52)
    }

    @Test
    fun `a statement day the month doesn't have follows the card's own dates`() {
        val day31 = BillingConfig(statementDay = 31, dueOffsetDays = 20)

        EmiPlan(day(1, 31, 2027), months = 3, monthly = rs(500)).billDates(day31) shouldContainExactly
                listOf(day(1, 31, 2027), day(2, 28, 2027), day(3, 31, 2027))
    }

    @Test
    fun `the next bill counts only that month's EMI line, never the ones already in a statement total`() {
        val dec8 = StatementAnchor(day(12, 8), rs(2957))

        val bills = billsSince(dec8, sbi, emptyList(), phone.installments(sbi), today = day(12, 20))

        bills.single().emi shouldBe rs(238, 52)
        bills.single().closing shouldBe rs(2957) + rs(238, 52)
    }

    @Test
    fun `nothing is billed after the last EMI`() {
        val oct8 = StatementAnchor(day(10, 8, 2027), rs(238, 52))

        billsSince(oct8, sbi, emptyList(), phone.installments(sbi), today = day(10, 20, 2027)).single().emi shouldBe Paise.ZERO
    }

    @Test
    fun `stepping between statements`() {
        nextStatement(day(12, 8), sbi) shouldBe day(1, 8, 2027)
        previousStatement(day(1, 8, 2027), sbi) shouldBe day(12, 8)
    }

    @Test
    fun `impossible plans are rejected`() {
        shouldThrow<IllegalArgumentException> { phone.copy(months = 0) }
        shouldThrow<IllegalArgumentException> { phone.copy(months = MAX_EMI_MONTHS + 1) }
        shouldThrow<IllegalArgumentException> { phone.copy(monthly = Paise.ZERO) }
        shouldThrow<IllegalArgumentException> { phone.copy(firstMonth = Paise.ZERO) }
        shouldThrow<IllegalArgumentException> { phone.copy(firstBill = day(11, 9)).billDates(sbi) }
    }
}