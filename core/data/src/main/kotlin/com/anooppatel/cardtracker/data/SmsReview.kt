package com.anooppatel.cardtracker.data

import androidx.room.withTransaction
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.sms.EmiConversionSms
import com.anooppatel.cardtracker.sms.PaymentSms
import com.anooppatel.cardtracker.sms.RefundSms
import com.anooppatel.cardtracker.sms.SmsResult
import com.anooppatel.cardtracker.sms.SpendSms
import com.anooppatel.cardtracker.sms.StatementSms
import com.anooppatel.cardtracker.sms.parseSms
import com.anooppatel.cardtracker.sms.toLedgerEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What a waiting SMS is about, and so what you can do with it. */
sealed interface ReviewKind {
    /** A statement is out. [statementDate] is its date on the card, or null if the due date doesn't fit the card. */
    data class Statement(val total: Paise, val minimum: Paise, val dueDate: LocalDate, val statementDate: LocalDate?) : ReviewKind

    /** The bank turned a spend into [months] monthly EMIs. */
    data class Emi(val amount: Paise, val merchant: String, val months: Int, val ratePercent: BigDecimal, val processingFee: Paise) :
        ReviewKind

    /** An SMS about a card you haven't added. */
    data class NewCard(val bank: String, val last4: String) : ReviewKind

    /** A spend, payment or refund the app couldn't place: no single card to pick, or a date that can't be right. */
    data class Entry(val type: EntryType, val amount: Paise, val date: LocalDate, val description: String) : ReviewKind

    /** Wording the app doesn't know yet. */
    data object Unknown : ReviewKind
}

/** One SMS waiting for you. [card] is null when the app couldn't tell which card it is about. */
data class ReviewItem(
    val id: Long,
    val body: String,
    val receivedOn: LocalDate,
    val bank: String?,
    val card: CardEntity?,
    val kind: ReviewKind,
)

/**
 * The SMS the app wasn't sure about, and what you do with them. What each one is about is read again from
 * its text every time: nothing but the SMS is stored, so a better parser later also improves the old ones.
 */
class SmsReview(private val db: AppDatabase) {

    private val messages = db.smsDao()
    private val cards = db.cardDao()
    private val ledger = db.ledgerDao()

    /** The waiting SMS, newest first, kept up to date. */
    fun observeItems(): Flow<List<ReviewItem>> =
        combine(messages.observeByStatus(SmsStatus.REVIEW), cards.observeAll()) { rows, all ->
            val byId = all.associateBy { it.id }
            rows.map { itemOf(it, it.cardId?.let(byId::get)) }
        }

    /** How many SMS wait for you. */
    fun observeCount(): Flow<Int> = messages.observeCount(SmsStatus.REVIEW)

    /** One SMS, or null if it's gone or no longer waiting. */
    suspend fun item(id: Long): ReviewItem? {
        val row = messages.byId(id)?.takeIf { it.status == SmsStatus.REVIEW } ?: return null
        return itemOf(row, row.cardId?.let { cards.byId(it) })
    }

    /** The SMS needs nothing. It stays in your phone's inbox; the app just stops asking. */
    suspend fun dismiss(id: Long) = finish(id, SmsStatus.DISMISSED)

    /** You dealt with the SMS. [entryId] is the entry you added for it, if any. */
    suspend fun done(id: Long, entryId: Long? = null) = finish(id, SmsStatus.DONE, entryId)

    /**
     * You added the EMI an SMS told you about. The spend it came from no longer counts on your bills as one
     * amount: it is marked as turned into EMI, if it's there (same card and amount, within 60 days before).
     */
    suspend fun emiAdded(id: Long) = db.withTransaction {
        val row = messages.byId(id) ?: return@withTransaction
        val cardId = row.cardId
        val emi = (parseSms(row.sender, row.body, row.receivedOn) as? SmsResult.Parsed)?.event as? EmiConversionSms
        if (cardId != null && emi != null) {
            val spend = ledger.entries(cardId)
                .filter { it.type == EntryType.SPEND && !it.convertedToEmi && it.amountPaise == emi.amount.value }
                .filter { !it.date.isAfter(emi.date) && ChronoUnit.DAYS.between(it.date, emi.date) <= EMI_SPEND_DAYS }
                .maxByOrNull { it.date }
            if (spend != null) ledger.updateEntries(listOf(spend.copy(convertedToEmi = true)))
        }
        finish(id, SmsStatus.DONE)
    }

    private suspend fun finish(id: Long, status: SmsStatus, entryId: Long? = null) {
        val row = messages.byId(id) ?: return
        messages.update(row.copy(status = status, entryId = entryId ?: row.entryId))
    }

    private fun itemOf(row: SmsMessageEntity, card: CardEntity?): ReviewItem {
        val result = parseSms(row.sender, row.body, row.receivedOn)
        val event = (result as? SmsResult.Parsed)?.event
        val bank = event?.bank?.label ?: (result as? SmsResult.Unrecognised)?.bank?.label
        val newCard = event?.last4?.let { ReviewKind.NewCard(event.bank.label, it) }
        val kind = when (event) {
            null -> ReviewKind.Unknown
            is StatementSms -> if (card == null) newCard!! else {
                ReviewKind.Statement(event.total, event.minimum, event.dueDate, card.statementDateFor(event.dueDate))
            }
            is EmiConversionSms -> when {
                card != null -> ReviewKind.Emi(event.amount, event.merchant, event.months, event.ratePercent, event.processingFee)
                else -> newCard ?: ReviewKind.Unknown
            }
            is SpendSms, is PaymentSms, is RefundSms -> if (card == null && newCard != null) newCard else {
                val entry = checkNotNull(event.toLedgerEntry())
                val description = when (event) {
                    is SpendSms -> event.merchant
                    is RefundSms -> event.merchant
                    else -> ""
                }
                ReviewKind.Entry(entry.type, entry.amount, entry.date, description)
            }
        }
        return ReviewItem(row.id, row.body, row.receivedOn, bank, card, kind)
    }

    private companion object {
        /** SBI converts a spend within a few weeks of it; two months leaves room. */
        const val EMI_SPEND_DAYS = 60L
    }
}
