package com.anooppatel.cardtracker.sms

import com.anooppatel.cardtracker.engine.Paise
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Real bank SMS, word for word, with what each one must become. When a bank sends a new kind of message,
 * or changes its words, add it here first: the test then shows exactly what the parser gets wrong.
 *
 * Masked before committing: card last 4s are 1111 (SBI) and 2222 (ICICI), the bank account is X0000, and
 * reference numbers, mandate ids and the email are made up. Merchants, amounts, dates and wording are real.
 * Never add an OTP message, even masked.
 */
internal data class CorpusSms(
    val name: String,
    val sender: String,
    val receivedOn: LocalDate,
    val body: String,
    val expected: SmsResult,
)

private fun day(dayOfMonth: Int, month: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)
private fun parsed(event: CardEvent) = SmsResult.Parsed(event)

internal val GOLDEN_CORPUS = listOf(
    // ---- SBI Card (SBICRD) ----
    CorpusSms(
        name = "SBI spend",
        sender = "VM-SBICRD-S",
        receivedOn = day(1, 10),
        body = "Rs.407.90 spent on your SBI Credit Card ending 1111 at PHPIndianRailwaysCat on 01/10/26. " +
            "Trxn. not done by you? Report at https://sbicard.com/Dispute",
        expected = parsed(SpendSms(Bank.SBI, "1111", rs(407, 90), day(1, 10), "PHPIndianRailwaysCat")),
    ),
    CorpusSms(
        name = "SBI spend, with the bank's name in front",
        sender = "SBICRD",
        receivedOn = day(1, 10),
        body = "SBI CARDS AND PAYMENT SERVICES - Rs.407.90 spent on your SBI Credit Card ending 1111 at " +
            "PHPIndianRailwaysCat on 01/10/26. Trxn. not done by you? Report at https://sbicard.com/Dispute",
        expected = parsed(SpendSms(Bank.SBI, "1111", rs(407, 90), day(1, 10), "PHPIndianRailwaysCat")),
    ),
    CorpusSms(
        name = "SBI autopay (e-mandate) charge",
        sender = "VM-SBICRD-S",
        receivedOn = day(7, 10),
        body = "Transaction Successful! Rs.2,399.00 has been debited to your SBI Credit Card XX1111 against recurring " +
            "e-mandate registered by you at merchant site. Details: Merchant: ANTHROPICCLAUDESUB SiHub ID: TestSiHub1 " +
            "Trxn. Ref. No.: 000000000000001 Date: 07-Oct-2026. Time: 14:19:03 Manage E-mandate at " +
            "www.sbicard.com/emandates or call us at 18605001290, 18601801290 for any grievances. TnC apply",
        expected = parsed(SpendSms(Bank.SBI, "1111", rs(2399), day(7, 10), "ANTHROPICCLAUDESUB", autopay = true)),
    ),
    CorpusSms(
        name = "SBI payment, processed",
        sender = "VM-SBICRD-S",
        receivedOn = day(10, 10),
        body = "Dear SBI Cardholder, payment of Rs. 3595.00 for your SBI Credit Card has been successfully processed. " +
            "ref no : ESBI00TEST0001.",
        expected = parsed(PaymentSms(Bank.SBI, null, rs(3595), day(10, 10))),
    ),
    CorpusSms(
        name = "SBI payment via PayNet, the second SMS for the same payment",
        sender = "VM-SBICRD-S",
        receivedOn = day(10, 10),
        body = "We have received payment of Rs.3,595.00 via PayNet & the same has been credited to your SBI Credit Card. " +
            "Your available limit is Rs.99,899.68.",
        expected = parsed(PaymentSms(Bank.SBI, null, rs(3595), day(10, 10), availableLimit = rs(99_899, 68))),
    ),
    CorpusSms(
        name = "SBI reversal, with padded spaces in the merchant",
        sender = "VM-SBICRD-S",
        receivedOn = day(18, 10),
        body = "Rs. 265.36 has been credited to your SBI Credit Card xxxx1111, towards reversal/cashback from " +
            "PHP*Indian Railways Ca New Delhi     IN for trxn. dated 16/10/2026 ",
        expected = parsed(
            RefundSms(Bank.SBI, "1111", rs(265, 36), day(18, 10), "PHP*Indian Railways Ca New Delhi IN", originalDate = day(16, 10)),
        ),
    ),
    CorpusSms(
        name = "SBI spend converted to EMI",
        sender = "VM-SBICRD-S",
        receivedOn = day(12, 10),
        body = "Dear SBI Credit Cardholder, Your EMI Booking amount of Rs.2549.39 at AMAZONPAYINDIAP has been converted " +
            "to 12 EMIs at 17 percent reducing rate of interest and Processing Fee of Rs.0 on 12/10/2026. TnC apply.",
        expected = parsed(
            EmiConversionSms(
                bank = Bank.SBI,
                last4 = null,
                amount = rs(2549, 39),
                merchant = "AMAZONPAYINDIAP",
                months = 12,
                ratePercent = BigDecimal("17"),
                processingFee = Paise.ZERO,
                date = day(12, 10),
            ),
        ),
    ),

    // ---- ICICI Bank (ICICIT) ----
    CorpusSms(
        name = "ICICI spend, merchant with a dot",
        sender = "AX-ICICIT-S",
        receivedOn = day(28, 9),
        body = "INR 998.22 spent using ICICI Bank Card XX2222 on 28-Sep-26 on RUNPOD.IO. Avl Limit: INR 49,001.78. " +
            "If not you, call 1800 2662/SMS BLOCK 2222 to 9215676766.",
        expected = parsed(SpendSms(Bank.ICICI, "2222", rs(998, 22), day(28, 9), "RUNPOD.IO", availableLimit = rs(49_001, 78))),
    ),
    CorpusSms(
        name = "ICICI spend, merchant with spaces",
        sender = "JM-ICICIT-S",
        receivedOn = day(16, 6),
        body = "INR 299.01 spent using ICICI Bank Card XX2222 on 16-Jun-26 on NEXTGEN FAST FA. Avl Limit: INR 46,017.93. " +
            "If not you, call 1800 2662/SMS BLOCK 2222 to 9215676766.",
        expected = parsed(SpendSms(Bank.ICICI, "2222", rs(299, 1), day(16, 6), "NEXTGEN FAST FA", availableLimit = rs(46_017, 93))),
    ),
    CorpusSms(
        name = "ICICI payment",
        sender = "BT-ICICIT-S",
        receivedOn = day(23, 7),
        body = "Dear Customer, payment of INR 3,419.64 towards your ICICI Bank Credit Card XX2222 has been received " +
            "through Click to Pay on 23-JUL-26. Thank you.",
        expected = parsed(PaymentSms(Bank.ICICI, "2222", rs(3419, 64), day(23, 7))),
    ),
    CorpusSms(
        name = "ICICI statement",
        sender = "AX-ICICIT-S",
        receivedOn = day(16, 10),
        body = "ICICI Bank Credit Card XX2222 Statement is sent to us*********00@example.com. Total of Rs 3,644.95 or " +
            "minimum of Rs 190.00 is due by 03-NOV-26.",
        expected = parsed(StatementSms(Bank.ICICI, "2222", rs(3644, 95), rs(190), day(3, 11))),
    ),

    // ---- Not card events ----
    CorpusSms(
        name = "SBI net banking paying the card bill: an account debit",
        sender = "VD-SBIINB-T",
        receivedOn = day(10, 10),
        body = "Dear Customer, Thx for INB txn of Rs.3595 frm A/c X0000 to SBICARD FO. Ref IGTEST0001 on 10Oct26. " +
            "If not done, fwd this SMS to 7400165218 to block INB or call 1800111109-SBI",
        expected = SmsResult.Ignored(IgnoreReason.NOT_A_CARD),
    ),
)
