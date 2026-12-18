package com.anooppatel.cardtracker.ui.review

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.ReviewItem
import com.anooppatel.cardtracker.data.ReviewKind
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.Paise
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class ReviewRowTest {

    private val icici = CardEntity(id = 2, bank = "ICICI", last4 = "2222", nickname = "Amazon Pay", statementDay = 16, dueOffsetDays = 18)
    private val sbi = CardEntity(id = 1, bank = "SBI", last4 = "1111", nickname = "", statementDay = 8, dueOffsetDays = 20)
    private fun day(month: Int, dayOfMonth: Int) = LocalDate.of(2026, month, dayOfMonth)
    private fun item(kind: ReviewKind, card: CardEntity?, bank: String? = card?.bank) =
        ReviewItem(id = 7, body = "the SMS", receivedOn = day(10, 16), bank = bank, card = card, kind = kind)

    @Test
    fun `a statement offers to save its total on its card`() {
        val row = reviewRow(item(ReviewKind.Statement(Paise.ofRupees(3644, 95), Paise.ofRupees(190), day(11, 3), day(10, 16)), icici))

        row.title shouldBe "Statement total ₹3,644.95"
        row.detail shouldContain "Minimum ₹190.00 · due 3 Nov."
        row.from shouldBe "Amazon Pay · arrived 16 Oct"
        row.sms shouldBe "the SMS"
        row.action shouldBe ReviewAction.SaveStatement(cardId = 2)
    }

    @Test
    fun `an EMI says what was converted, and asks for the monthly amount`() {
        val kind = ReviewKind.Emi(Paise.ofRupees(2549, 39), "AMAZONPAYINDIAP", 12, BigDecimal("17.00"), Paise.ZERO)
        val row = reviewRow(item(kind, sbi))

        row.title shouldBe "₹2,549.39 turned into 12 EMIs"
        row.detail shouldBe "AMAZONPAYINDIAP · 17% a year · processing fee ₹0.00. Add the monthly amount from your statement."
        row.from shouldBe "SBI · arrived 16 Oct" // no nickname: the bank's name
        row.action shouldBe ReviewAction.AddEmi(cardId = 1)
    }

    @Test
    fun `a card you haven't added offers to add it`() {
        val row = reviewRow(item(ReviewKind.NewCard("SBI", "9999"), card = null, bank = "SBI"))

        row.title shouldBe "A card you haven't added: SBI •• 9999"
        row.action shouldBe ReviewAction.AddCard("SBI", "9999")
    }

    @Test
    fun `an entry the app couldn't place says why`() {
        val payment = ReviewKind.Entry(EntryType.PAYMENT, Paise.ofRupees(3595), day(10, 10), "")
        reviewRow(item(payment, card = null, bank = "SBI")).let {
            it.title shouldBe "Payment of ₹3,595.00 · 10 Oct"
            it.detail shouldBe "The SMS doesn't say which card, so choose it yourself."
            it.action shouldBe ReviewAction.AddEntry
        }
        val spend = ReviewKind.Entry(EntryType.SPEND, Paise.ofRupees(407, 90), day(10, 20), "IRCTC")
        reviewRow(item(spend, sbi)).detail shouldBe "The SMS gives a day after it arrived, so check the date."
    }

    @Test
    fun `new wording asks you to add it yourself or dismiss it`() {
        val row = reviewRow(item(ReviewKind.Unknown, card = null, bank = "ICICI"))

        row.title shouldBe "An SMS the app doesn't understand yet"
        row.from shouldBe "ICICI · arrived 16 Oct"
        row.action shouldBe ReviewAction.AddEntry
    }
}
