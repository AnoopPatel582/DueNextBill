package com.anooppatel.cardtracker.engine

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate

class RemindersTest {

    private val sbi = BillingConfig(statementDay = 8, dueOffsetDays = 20)
    private val octBill = cycleFor(LocalDate.of(2026, 10, 8), sbi) // statement 8 Oct, due 28 Oct 2026

    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
    private fun payment(amount: Paise, date: LocalDate) = LedgerEntry(EntryType.PAYMENT, amount, date)

    /** The reminder for the 8 Oct bill of ₹3,595 on [today]. */
    private fun reminderOn(
        today: LocalDate,
        entries: List<LedgerEntry> = emptyList(),
        config: ReminderConfig = ReminderConfig(),
    ): Reminder? = reminderFor(paymentStatus(octBill, rs(3595), entries, today), config)

    @Test
    fun `the day after the statement, the bill is ready`() {
        val reminder = reminderOn(day(10, 9))!!

        reminder.kind shouldBe ReminderKind.STATEMENT_READY
        reminder.remaining shouldBe rs(3595)
        reminder.daysToDue shouldBe 19
    }

    @Test
    fun `it is due soon 3 days, 48 hours and 24 hours before the due date`() {
        reminderOn(day(10, 25))!!.kind shouldBe ReminderKind.DUE_SOON
        reminderOn(day(10, 26))!!.kind shouldBe ReminderKind.DUE_SOON
        reminderOn(day(10, 27))!!.kind shouldBe ReminderKind.DUE_SOON
    }

    @Test
    fun `on the due date, it is due today`() {
        reminderOn(day(10, 28))!!.kind shouldBe ReminderKind.DUE_TODAY
    }

    @Test
    fun `after the due date, it nags every day`() {
        reminderOn(day(10, 29))!!.kind shouldBe ReminderKind.OVERDUE
        reminderOn(day(11, 5))!!.kind shouldBe ReminderKind.OVERDUE
    }

    @Test
    fun `quiet days have no reminder`() {
        reminderOn(day(10, 15)).shouldBeNull()
        reminderOn(day(10, 24)).shouldBeNull()
    }

    @Test
    fun `an open bill has no reminder`() {
        reminderOn(day(10, 8)).shouldBeNull()
    }

    @Test
    fun `a paid bill has no reminder, even on its due date`() {
        val paid = listOf(payment(rs(3595), day(10, 10)))

        reminderOn(day(10, 28), paid).shouldBeNull()
    }

    @Test
    fun `a partly paid bill reminds you of what is left`() {
        val partly = listOf(payment(rs(1000), day(10, 10)))

        reminderOn(day(10, 25), partly)!!.remaining shouldBe rs(2595)
    }

    @Test
    fun `you can choose more days before the due date`() {
        val config = ReminderConfig(daysBeforeDue = setOf(7, 3, 1))

        reminderOn(day(10, 21), config = config)!!.kind shouldBe ReminderKind.DUE_SOON
        reminderOn(day(10, 27), config = config)!!.kind shouldBe ReminderKind.DUE_SOON
    }

    @Test
    fun `when two reminders fall on the same day, the more urgent one wins`() {
        // Statement ready (9 Oct) is also 19 days before the due date
        val config = ReminderConfig(daysBeforeDue = setOf(19))

        reminderOn(day(10, 9), config = config)!!.kind shouldBe ReminderKind.DUE_SOON
    }

    @Test
    fun `rejects zero or negative days before due`() {
        shouldThrow<IllegalArgumentException> { ReminderConfig(daysBeforeDue = setOf(0)) }
        shouldThrow<IllegalArgumentException> { ReminderConfig(daysBeforeDue = setOf(3, -1)) }
    }
}
