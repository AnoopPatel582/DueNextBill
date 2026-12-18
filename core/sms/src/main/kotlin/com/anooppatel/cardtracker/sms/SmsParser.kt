package com.anooppatel.cardtracker.sms

import com.anooppatel.cardtracker.engine.Paise
import java.time.LocalDate

/**
 * Reads one SMS. [sender] is the address the phone shows, like "VM-SBICRD-S". [receivedOn] is the day it
 * arrived, used when the bank doesn't say the day itself.
 *
 * Only known bank headers are read: an SMS from a phone number can't use one, so it can't fake a spend.
 * An OTP is ignored before anything else, so it is never parsed or kept.
 */
fun parseSms(sender: String, body: String, receivedOn: LocalDate): SmsResult {
    if (body.length > MAX_LENGTH) return SmsResult.Ignored(IgnoreReason.TOO_LONG)
    if (OTP.containsMatchIn(body)) return SmsResult.Ignored(IgnoreReason.OTP)
    val header = header(sender) ?: return SmsResult.Ignored(IgnoreReason.UNKNOWN_SENDER)
    if (header.id in ACCOUNT_SENDERS) return SmsResult.Ignored(IgnoreReason.NOT_A_CARD)
    val bank = CARD_SENDERS[header.id] ?: return SmsResult.Ignored(IgnoreReason.UNKNOWN_SENDER)
    if (header.kind == 'P') return SmsResult.Ignored(IgnoreReason.PROMOTION)

    val text = body.replace(SPACES, " ").trim() // banks pad some fields with runs of spaces
    for (template in TEMPLATES.getValue(bank)) {
        val match = template.regex.find(text) ?: continue
        template.read(match.groupValues, receivedOn)?.let { return SmsResult.Parsed(it) }
    }
    // A bank sender also sends account alerts. Only a message about a card is worth asking you about.
    return if (CARD.containsMatchIn(text)) SmsResult.Unrecognised(bank) else SmsResult.Ignored(IgnoreReason.NOT_A_CARD)
}

/**
 * The sender ids whose SMS the app reads, like "SBICRD". The app asks the phone only for SMS from these,
 * so your personal messages are never read at all.
 */
val CARD_SMS_SENDERS: Set<String> get() = CARD_SENDERS.keys

/** The 6-character sender id inside [sender] ("VM-SBICRD-S" gives "SBICRD"), or null for a phone number. */
fun smsSenderId(sender: String): String? = header(sender)?.id

/** Bank alerts are a few hundred characters; this leaves plenty of room. */
private const val MAX_LENGTH = 1_000

private val OTP = Regex("""\bOTP\b|one[ -]?time password""", RegexOption.IGNORE_CASE)
private val SPACES = Regex("""\s+""")
private val CARD = Regex("""\bcard\b""", RegexOption.IGNORE_CASE)

/** Headers that send card alerts. ICICIT sends account alerts too, told apart by their words. */
private val CARD_SENDERS = mapOf("SBICRD" to Bank.SBI, "ICICIT" to Bank.ICICI)

/** SBI net banking: an account debit. Paying the card from it also brings the card's own payment SMS. */
private val ACCOUNT_SENDERS = setOf("SBIINB")

/**
 * One way a bank words a message. [read] gets the regex groups (index 1 is the first) and returns
 * null if a value doesn't make sense, like a date that doesn't exist; then the next template is tried.
 */
private class Template(pattern: String, val read: (groups: List<String>, receivedOn: LocalDate) -> CardEvent?) {
    val regex = Regex(pattern, RegexOption.IGNORE_CASE)
}

/** An amount that must be above zero: a spend or payment of ₹0 is not a real one. */
private fun positive(text: String): Paise? = smsAmount(text)?.takeIf { it > Paise.ZERO }

private val SBI_TEMPLATES = listOf(
    // Rs.407.90 spent on your SBI Credit Card ending 1111 at PHPIndianRailwaysCat on 01/10/26. Trxn. not done by you? ...
    Template("""$RS$AMOUNT spent on your SBI Credit Card ending $LAST4 at $NAME on $DAY_SLASH\.""") { g, _ ->
        SpendSms(Bank.SBI, g[2], positive(g[1]) ?: return@Template null, smsDate(g[4]) ?: return@Template null, g[3].trim())
    },
    // Rs.2,399.00 has been debited to your SBI Credit Card XX1111 against recurring e-mandate ...
    // Merchant: ANTHROPICCLAUDESUB SiHub ID: ... Date: 07-Oct-2026. ...
    Template(
        """$RS$AMOUNT has been debited to your SBI Credit Card X{0,12}$LAST4 against recurring e-mandate""" +
            """.{0,120}?Merchant: $NAME (?:SiHub ID|Trxn).{0,120}?Date: $DAY_NAMED""",
    ) { g, _ ->
        SpendSms(Bank.SBI, g[2], positive(g[1]) ?: return@Template null, smsDate(g[4]) ?: return@Template null, g[3].trim(), autopay = true)
    },
    // Dear SBI Cardholder, payment of Rs. 3595.00 for your SBI Credit Card has been successfully processed. ref no : ...
    Template("""payment of $RS$AMOUNT for your SBI Credit Card has been successfully processed""") { g, receivedOn ->
        PaymentSms(Bank.SBI, last4 = null, positive(g[1]) ?: return@Template null, receivedOn)
    },
    // We have received payment of Rs.3,595.00 via PayNet & the same has been credited to your SBI Credit Card.
    // Your available limit is Rs.99,899.68.
    Template(
        """received payment of $RS$AMOUNT via .{1,40}? (?:&|and) the same has been credited to your SBI Credit Card\.""" +
            """ Your available limit is $RS$AMOUNT""",
    ) { g, receivedOn ->
        PaymentSms(Bank.SBI, last4 = null, positive(g[1]) ?: return@Template null, receivedOn, availableLimit = smsAmount(g[2]))
    },
    // Rs. 265.36 has been credited to your SBI Credit Card xxxx1111, towards reversal/cashback from
    // PHP*Indian Railways Ca New Delhi IN for trxn. dated 16/10/2026
    Template(
        """$RS$AMOUNT has been credited to your SBI Credit Card X{0,12}$LAST4,? towards [a-z/ ]{1,30}? from $NAME""" +
            """ for trxn\.? dated $DAY_SLASH""",
    ) { g, receivedOn ->
        RefundSms(Bank.SBI, g[2], positive(g[1]) ?: return@Template null, receivedOn, g[3].trim(), originalDate = smsDate(g[4]))
    },
    // Dear SBI Credit Cardholder, Your EMI Booking amount of Rs.2549.39 at AMAZONPAYINDIAP has been converted to
    // 12 EMIs at 17 percent reducing rate of interest and Processing Fee of Rs.0 on 12/10/2026. TnC apply.
    Template(
        """EMI Booking amount of $RS$AMOUNT at $NAME has been converted to ([0-9]{1,3}) EMIs at""" +
            """ ([0-9]{1,2}(?:\.[0-9]{1,2})?) percent .{0,80}?Processing Fee of $RS$AMOUNT on $DAY_SLASH""",
    ) { g, _ ->
        EmiConversionSms(
            bank = Bank.SBI,
            last4 = null,
            amount = positive(g[1]) ?: return@Template null,
            merchant = g[2].trim(),
            months = g[3].toInt().takeIf { it > 0 } ?: return@Template null,
            ratePercent = g[4].toBigDecimal(),
            processingFee = smsAmount(g[5]) ?: return@Template null,
            date = smsDate(g[6]) ?: return@Template null,
        )
    },
)

private val ICICI_TEMPLATES = listOf(
    // INR 998.22 spent using ICICI Bank Card XX2222 on 28-Sep-26 on RUNPOD.IO. Avl Limit: INR 49,001.78. If not you, ...
    Template("""$RS$AMOUNT spent using ICICI Bank Card X{0,12}$LAST4 on $DAY_NAMED on $NAME\. Avl Limit: $RS$AMOUNT""") { g, _ ->
        SpendSms(
            bank = Bank.ICICI,
            last4 = g[2],
            amount = positive(g[1]) ?: return@Template null,
            date = smsDate(g[3]) ?: return@Template null,
            merchant = g[4].trim(),
            availableLimit = smsAmount(g[5]),
        )
    },
    // Dear Customer, payment of INR 3,419.64 towards your ICICI Bank Credit Card XX2222 has been received through
    // Click to Pay on 23-JUL-26. Thank you.
    Template(
        """payment of $RS$AMOUNT towards your ICICI Bank Credit Card X{0,12}$LAST4 has been received""" +
            """ (?:through|via) .{1,40}? on $DAY_NAMED""",
    ) { g, _ ->
        PaymentSms(Bank.ICICI, g[2], positive(g[1]) ?: return@Template null, smsDate(g[3]) ?: return@Template null)
    },
    // ICICI Bank Credit Card XX2222 Statement is sent to us*****00@example.com. Total of Rs 3,644.95 or minimum of
    // Rs 190.00 is due by 03-NOV-26.
    Template(
        """ICICI Bank Credit Card X{0,12}$LAST4 Statement is sent to .{1,80}?\. Total of $RS$AMOUNT""" +
            """ or minimum of $RS$AMOUNT is due by $DAY_NAMED""",
    ) { g, _ ->
        StatementSms(
            bank = Bank.ICICI,
            last4 = g[1],
            total = smsAmount(g[2]) ?: return@Template null,
            minimum = smsAmount(g[3]) ?: return@Template null,
            dueDate = smsDate(g[4]) ?: return@Template null,
        )
    },
)

private val TEMPLATES = mapOf(Bank.SBI to SBI_TEMPLATES, Bank.ICICI to ICICI_TEMPLATES)
