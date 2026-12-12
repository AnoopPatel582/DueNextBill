package com.anooppatel.cardtracker.engine

import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.localDate
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalDate

class RemindersPropertyTest {

    private val octBill = cycleFor(LocalDate.of(2026, 10, 8), BillingConfig(statementDay = 8, dueOffsetDays = 20))
    private val amounts = Arb.long(1L..1_000_000L).map(::Paise)
    private val days = Arb.localDate(LocalDate.of(2026, 9, 9), LocalDate.of(2026, 12, 31))
    private val payments = Arb.list(
        Arb.localDate(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31))
            .map { LedgerEntry(EntryType.PAYMENT, Paise.ofRupees(1000), it) },
        0..4,
    )

    @Test
    fun `open and paid bills never remind`() = runTest {
        checkAll(amounts, payments, days) { due, entries, today ->
            val status = paymentStatus(octBill, due, entries, today)

            if (status.status == PaymentStatus.OPEN || status.status == PaymentStatus.PAID) {
                reminderFor(status) shouldBe null
            }
        }
    }

    @Test
    fun `an overdue bill always reminds, and only an overdue bill gets an overdue reminder`() = runTest {
        checkAll(amounts, payments, days) { due, entries, today ->
            val status = paymentStatus(octBill, due, entries, today)

            (reminderFor(status)?.kind == ReminderKind.OVERDUE) shouldBe (status.status == PaymentStatus.OVERDUE)
        }
    }
}
