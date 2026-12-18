package com.anooppatel.cardtracker.sms

import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate

// The rules around the templates: who is trusted, what is never read, and what happens to a message nobody expected.
class SmsParserTest {

    private val today = LocalDate.of(2026, 10, 1)
    private val sbiSpend = GOLDEN_CORPUS.first { it.name == "SBI spend" }.body

    private fun ignored(reason: IgnoreReason) = SmsResult.Ignored(reason)

    @Test
    fun `a spend from a phone number is not believed, even word for word`() {
        parseSms("+919876543210", sbiSpend, today) shouldBe ignored(IgnoreReason.UNKNOWN_SENDER)
        parseSms("VM-SBIXYZ-S", sbiSpend, today) shouldBe ignored(IgnoreReason.UNKNOWN_SENDER)
    }

    @Test
    fun `an OTP is dropped first, even from the card's own sender`() {
        val otp = "123456 is the OTP for your SBI Credit Card ending 1111 transaction of Rs.407.90. Do not share it."

        parseSms("VM-SBICRD-S", otp, today) shouldBe ignored(IgnoreReason.OTP)
        parseSms("VM-SBICRD-S", "Your One Time Password is 123456", today) shouldBe ignored(IgnoreReason.OTP)
    }

    @Test
    fun `a promotional message is never a transaction`() {
        parseSms("VM-SBICRD-P", sbiSpend, today) shouldBe ignored(IgnoreReason.PROMOTION)
    }

    @Test
    fun `a card message in new words is kept for you to check, an account alert is not`() {
        parseSms("VM-SBICRD-S", "Your SBI Credit Card ending 1111 has been blocked as requested.", today) shouldBe
            SmsResult.Unrecognised(Bank.SBI)
        parseSms("AX-ICICIT-S", "ICICI Bank Acct XX000 debited for Rs 500.00 on 01-Oct-26; UPI:123.", today) shouldBe
            ignored(IgnoreReason.NOT_A_CARD)
    }

    @Test
    fun `a template with an impossible value isn't believed either`() {
        val badDate = sbiSpend.replace("01/10/26", "31/02/26")
        val zero = sbiSpend.replace("Rs.407.90", "Rs.0.00")

        parseSms("VM-SBICRD-S", badDate, today) shouldBe SmsResult.Unrecognised(Bank.SBI)
        parseSms("VM-SBICRD-S", zero, today) shouldBe SmsResult.Unrecognised(Bank.SBI)
    }

    @Test
    fun `capitals don't matter`() {
        val shouting = sbiSpend.uppercase()

        (parseSms("vm-sbicrd-s", shouting, today) as SmsResult.Parsed).event shouldBe
            SpendSms(Bank.SBI, "1111", Paise.ofRupees(407, 90), today, "PHPINDIANRAILWAYSCAT")
    }

    @Test
    fun `an absurdly long or crafted message is refused quickly`() {
        parseSms("VM-SBICRD-S", "Rs.1 ".repeat(300), today) shouldBe ignored(IgnoreReason.TOO_LONG)

        // Nearly matches every template over and over, within the length limit
        val crafted = ("Rs.1 spent on your SBI Credit Card ending 1111 at " + "a on ".repeat(15)).repeat(5)
        val started = System.nanoTime()
        parseSms("VM-SBICRD-S", crafted.take(990), today)
        (System.nanoTime() - started) / 1_000_000 shouldBeLessThan 500L
    }

    @Test
    fun `days in every way the banks write them`() {
        smsDate("01/10/26") shouldBe LocalDate.of(2026, 10, 1)
        smsDate("12/10/2026") shouldBe LocalDate.of(2026, 10, 12)
        smsDate("28-Sep-26") shouldBe LocalDate.of(2026, 9, 28)
        smsDate("03-NOV-26") shouldBe LocalDate.of(2026, 11, 3)
        smsDate("07-Oct-2026") shouldBe LocalDate.of(2026, 10, 7)
        smsDate("31/02/26").shouldBeNull()
        smsDate("10Oct26").shouldBeNull()
    }

    @Test
    fun `sender headers with or without their parts`() {
        header("VM-SBICRD-S") shouldBe Header("SBICRD", 'S')
        header("JD-ICICIT") shouldBe Header("ICICIT", null)
        header("SBICRD") shouldBe Header("SBICRD", null)
        header("+919876543210").shouldBeNull()
    }

    @Test
    fun `the app asks the phone only for the card senders`() {
        CARD_SMS_SENDERS shouldBe setOf("SBICRD", "ICICIT")
        smsSenderId("vm-sbicrd-s") shouldBe "SBICRD"
        smsSenderId("+919876543210").shouldBeNull()
    }

    @Test
    fun `spends, payments and refunds become ledger entries, the rest don't`() {
        val day = LocalDate.of(2026, 10, 12)
        val amount = Paise.ofRupees(100)

        SpendSms(Bank.SBI, "1111", amount, day, "X").toLedgerEntry() shouldBe LedgerEntry(EntryType.SPEND, amount, day)
        PaymentSms(Bank.SBI, null, amount, day).toLedgerEntry() shouldBe LedgerEntry(EntryType.PAYMENT, amount, day)
        RefundSms(Bank.SBI, "1111", amount, day, "X").toLedgerEntry() shouldBe LedgerEntry(EntryType.CREDIT, amount, day)
        StatementSms(Bank.ICICI, "2222", amount, amount, day).toLedgerEntry().shouldBeNull()
        EmiConversionSms(Bank.SBI, null, amount, "X", 12, BigDecimal("17"), Paise.ZERO, day).toLedgerEntry().shouldBeNull()
    }
}
