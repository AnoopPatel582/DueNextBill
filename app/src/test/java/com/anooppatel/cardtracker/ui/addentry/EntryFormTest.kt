package com.anooppatel.cardtracker.ui.addentry

import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

class EntryFormTest {

    private val sbiConfig = BillingConfig(statementDay = 8, dueOffsetDays = 20)
    private val sbi = CardOption(1, "SBI •• 1111", "SBI Card", sbiConfig, earliestDate = day(12, 9))
    private val icici = CardOption(2, "ICICI •• 2222", "ICICI Card", BillingConfig(16, 18), earliestDate = day(11, 17))
    private val today = day(12, 13)

    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)

    @Test
    fun `a spend says which bill it goes on`() {
        billHint(EntryType.SPEND, day(12, 13), sbiConfig) shouldBe BillHint("Goes on your 8 Jan bill, due 28 Jan.")
    }

    @Test
    fun `a spend near the statement date may move, and says so calmly`() {
        billHint(EntryType.SPEND, day(1, 7, 2027), sbiConfig) shouldBe BillHint(
            title = "Goes on your 8 Jan bill, due 28 Jan.",
            detail = "It's close to the statement date, so if the merchant settles late it may move to the 8 Feb bill.",
            mayMove = true,
        )
        billHint(EntryType.FEE, day(1, 7, 2027), sbiConfig).mayMove shouldBe false // the bank posts fees itself
    }

    @Test
    fun `a payment pays the last bill made before it, a refund lowers the next one`() {
        billHint(EntryType.PAYMENT, day(12, 13), sbiConfig) shouldBe BillHint("Pays your 8 Dec bill, due 28 Dec.")
        billHint(EntryType.PAYMENT, day(12, 8), sbiConfig) shouldBe BillHint("Pays your 8 Dec bill, due 28 Dec.")
        billHint(EntryType.CREDIT, day(12, 13), sbiConfig) shouldBe BillHint("Lowers your 8 Jan bill, due 28 Jan.")
    }

    @Test
    fun `with one card it is chosen for you, with two you choose`() {
        EntryForm().card(listOf(sbi)) shouldBe sbi
        EntryForm().card(listOf(sbi, icici)).shouldBeNull()
        EntryForm(cardId = 2).card(listOf(sbi, icici)) shouldBe icici
    }

    @Test
    fun `an empty form asks for the card and the amount`() {
        EntryForm().errors(listOf(sbi, icici), today).keys shouldBe setOf(EntryField.CARD, EntryField.AMOUNT)
        EntryForm(amount = "0", cardId = 1).errors(listOf(sbi), today) shouldBe
            mapOf(EntryField.AMOUNT to "Enter an amount above ₹0")
    }

    @Test
    fun `a day already inside the last entered statement is refused`() {
        EntryForm(amount = "450", date = day(12, 8)).errors(listOf(sbi), today) shouldBe mapOf(
            EntryField.DATE to "Your 8 Dec statement total already includes this day. Pick a later day.",
        )
        EntryForm(amount = "450", date = day(12, 9)).errors(listOf(sbi), today) shouldBe emptyMap()
    }

    @Test
    fun `a filled form becomes an entry, dated today unless you picked a day`() {
        EntryForm(amount = "1,200.50").toEntry(today) shouldBe
            LedgerEntry(EntryType.SPEND, Paise.ofRupees(1200, 50), today)
        EntryForm(EntryType.PAYMENT, "2957", date = day(12, 10)).toEntry(today) shouldBe
            LedgerEntry(EntryType.PAYMENT, Paise.ofRupees(2957), day(12, 10))
    }

    @Test
    fun `days read the way people say them`() {
        dayLabel(day(12, 13), today) shouldBe "Today, 13 Dec"
        dayLabel(day(12, 12), today) shouldBe "Yesterday, 12 Dec"
        dayLabel(day(12, 10), today) shouldBe "Thu, 10 Dec"
    }

    @Test
    fun `a spend turned into EMI is saved that way, and says it isn't billed as one amount`() {
        val phone = EntryForm(amount = "2549.39", date = day(12, 10), turnedIntoEmi = true)

        phone.toEntry(today) shouldBe LedgerEntry(EntryType.SPEND, Paise.ofRupees(2549, 39), day(12, 10), convertedToEmi = true)
        phone.copy(type = EntryType.PAYMENT).toEntry(today).convertedToEmi shouldBe false // only a spend can be
        billHint(EntryType.SPEND, day(12, 10), sbiConfig, turnedIntoEmi = true) shouldBe BillHint(
            title = "Not added to your bill as one amount.",
            detail = "The bank bills it in monthly EMIs instead. Add the EMI from the card's page, if you haven't yet.",
        )
        billHint(EntryType.PAYMENT, day(12, 13), sbiConfig, turnedIntoEmi = true) shouldBe BillHint("Pays your 8 Dec bill, due 28 Dec.")
    }
}
