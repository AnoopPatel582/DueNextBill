package com.anooppatel.cardtracker.sms

import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import java.math.BigDecimal
import java.time.LocalDate

/** The banks whose card SMS the app understands. */
enum class Bank(val label: String) {
    SBI("SBI"),
    ICICI("ICICI"),
}

/**
 * What one card SMS says happened. Only the facts the bank wrote are kept: never the SMS itself.
 *
 * [last4] is null when the bank leaves the card out: SBI's payment and EMI messages don't say which card.
 */
sealed interface CardEvent {
    val bank: Bank
    val last4: String?
}

/**
 * A purchase. [date] is the day the bank says it was made. [autopay] marks a charge from a standing
 * instruction (an e-mandate), like a subscription.
 */
data class SpendSms(
    override val bank: Bank,
    override val last4: String,
    val amount: Paise,
    val date: LocalDate,
    val merchant: String,
    val availableLimit: Paise? = null,
    val autopay: Boolean = false,
) : CardEvent

/**
 * A bill payment that reached the card. When the SMS gives no day, [date] is the day it arrived.
 *
 * One payment can send two SMS in different words (SBI sends "successfully processed" and "via PayNet"
 * for the same payment), so whoever saves these must check for a payment already saved.
 */
data class PaymentSms(
    override val bank: Bank,
    override val last4: String?,
    val amount: Paise,
    val date: LocalDate,
    val availableLimit: Paise? = null,
) : CardEvent

/**
 * A refund, reversal or cashback. [date] is the day it arrived, which decides its bill.
 * [originalDate] is the day of the spend it reverses, when the bank says so.
 */
data class RefundSms(
    override val bank: Bank,
    override val last4: String,
    val amount: Paise,
    val date: LocalDate,
    val merchant: String,
    val originalDate: LocalDate? = null,
) : CardEvent

/** A statement is ready: its total, the minimum due and the due date. */
data class StatementSms(
    override val bank: Bank,
    override val last4: String,
    val total: Paise,
    val minimum: Paise,
    val dueDate: LocalDate,
) : CardEvent

/** A spend the bank turned into monthly EMIs. [ratePercent] is the yearly interest rate, like 17. */
data class EmiConversionSms(
    override val bank: Bank,
    override val last4: String?,
    val amount: Paise,
    val merchant: String,
    val months: Int,
    val ratePercent: BigDecimal,
    val processingFee: Paise,
    val date: LocalDate,
) : CardEvent

/**
 * The entry this event adds to the card's ledger. Null for a statement or an EMI conversion:
 * those change the card's totals and EMIs, not its list of spends and payments.
 */
fun CardEvent.toLedgerEntry(): LedgerEntry? = when (this) {
    is SpendSms -> LedgerEntry(EntryType.SPEND, amount, date)
    is PaymentSms -> LedgerEntry(EntryType.PAYMENT, amount, date)
    is RefundSms -> LedgerEntry(EntryType.CREDIT, amount, date)
    is StatementSms, is EmiConversionSms -> null
}
