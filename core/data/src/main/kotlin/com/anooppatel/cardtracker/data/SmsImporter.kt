package com.anooppatel.cardtracker.data

import androidx.room.withTransaction
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.sms.CARD_SMS_SENDERS
import com.anooppatel.cardtracker.sms.CardEvent
import com.anooppatel.cardtracker.sms.EmiConversionSms
import com.anooppatel.cardtracker.sms.PaymentSms
import com.anooppatel.cardtracker.sms.RefundSms
import com.anooppatel.cardtracker.sms.SmsResult
import com.anooppatel.cardtracker.sms.SpendSms
import com.anooppatel.cardtracker.sms.StatementSms
import com.anooppatel.cardtracker.sms.parseSms
import com.anooppatel.cardtracker.sms.smsSenderId
import com.anooppatel.cardtracker.sms.toLedgerEntry
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** One SMS as the phone hands it over. [sentAt] is the bank network's timestamp, the same live and in the inbox. */
data class IncomingSms(val sender: String, val body: String, val sentAt: Instant)

/** What [SmsImporter.import] did with one SMS. */
enum class ImportResult {
    /** Added a new entry. */
    SAVED,

    /** The entry was already there, so the SMS was only linked to it. */
    MATCHED,

    /** Kept for you to look at. */
    REVIEW,

    /** Already counted in the card's last statement total. */
    OLD,

    /** Not a card SMS (an OTP, an offer, an account alert, a phone number), so nothing of it was kept. */
    IGNORED,

    /** This SMS was read before. */
    ALREADY_READ,
}

/**
 * Turns card SMS into entries. The same rules apply to an SMS that just arrived and to one read back
 * from the inbox, and reading one SMS twice changes nothing.
 *
 * It saves only what it is sure of: a spend, payment or refund on a card you added, after the card's
 * last statement total, that isn't already in your entries. Everything else waits for you ([SmsStatus.REVIEW]).
 */
class SmsImporter(private val db: AppDatabase, private val clock: Clock = Clock.systemDefaultZone()) {

    private val cards = db.cardDao()
    private val ledger = db.ledgerDao()
    private val messages = db.smsDao()

    /** The sender ids worth asking the phone about. Everything else is never read. */
    val senderIds: Set<String> get() = CARD_SMS_SENDERS

    /** Whether an SMS from [sender] could be a card SMS. The rest isn't worth opening the database for. */
    fun isCardSender(sender: String): Boolean = smsSenderId(sender) in CARD_SMS_SENDERS

    /** When the newest SMS already read was sent, or null before the first. */
    suspend fun latestSentAt(): Instant? = messages.latestSentAt()?.let(Instant::ofEpochMilli)

    // One transaction, so the SMS and its entry are saved together or not at all, and an SMS arriving live
    // while the inbox is being read waits its turn instead of being saved twice.
    suspend fun import(sms: IncomingSms): ImportResult = db.withTransaction {
        val sentAt = sms.sentAt.toEpochMilli()
        val key = dedupeKey(sms)
        val near = SAME_SMS_WITHIN.toMillis()
        if (messages.exists(key) || messages.existsNear(sms.sender, sms.body, sentAt - near, sentAt + near)) {
            return@withTransaction ImportResult.ALREADY_READ
        }

        val receivedOn = sms.sentAt.atZone(clock.zone).toLocalDate()
        val decision = when (val result = parseSms(sms.sender, sms.body, receivedOn)) {
            is SmsResult.Ignored -> return@withTransaction ImportResult.IGNORED
            is SmsResult.Unrecognised -> Decision(SmsStatus.REVIEW)
            is SmsResult.Parsed -> decide(result.event, receivedOn)
        }
        messages.insert(
            SmsMessageEntity(
                sender = sms.sender,
                body = sms.body,
                sentAt = sentAt,
                receivedOn = receivedOn,
                dedupeKey = key,
                status = decision.status,
                cardId = decision.cardId,
                entryId = decision.entryId,
            ),
        )
        when (decision.status) {
            SmsStatus.SAVED -> ImportResult.SAVED
            SmsStatus.MATCHED -> ImportResult.MATCHED
            SmsStatus.REVIEW -> ImportResult.REVIEW
            SmsStatus.OLD -> ImportResult.OLD
            SmsStatus.DONE, SmsStatus.DISMISSED -> error("only you can finish with an SMS")
        }
    }

    /**
     * Forgets the text of SMS older than 180 days: what they said is already in your entries. Kept only for SMS
     * still waiting for you, which need their text to be understood. Returns how many were emptied.
     */
    suspend fun forgetOldText(): Int =
        messages.clearBodies(before = clock.instant().minus(KEEP_TEXT_FOR).toEpochMilli())

    /**
     * Looks again at the SMS that waited for a card you hadn't added, oldest first. Call it after adding a card:
     * its spends are then saved like any other, and its statements wait for you on the right card.
     */
    suspend fun reconsider() = db.withTransaction {
        for (row in messages.byStatus(SmsStatus.REVIEW).filter { it.cardId == null }) {
            val event = (parseSms(row.sender, row.body, row.receivedOn) as? SmsResult.Parsed)?.event ?: continue
            val decision = decide(event, row.receivedOn)
            if (decision.cardId != null) {
                messages.update(row.copy(status = decision.status, cardId = decision.cardId, entryId = decision.entryId))
            }
        }
    }

    private data class Decision(val status: SmsStatus, val cardId: Long? = null, val entryId: Long? = null)

    private suspend fun decide(event: CardEvent, receivedOn: LocalDate): Decision {
        val card = cardFor(event) ?: return Decision(SmsStatus.REVIEW)
        val anchor = ledger.latestAnchor(card.id)
        // A statement you already entered needs nothing. A newer one waits for you to save it.
        if (event is StatementSms) {
            val statementDate = card.statementDateFor(event.dueDate)
            val entered = anchor != null && statementDate != null && !statementDate.isAfter(anchor.statementDate)
            return Decision(if (entered) SmsStatus.OLD else SmsStatus.REVIEW, card.id)
        }
        // An EMI changes totals you have checked, so you confirm it yourself
        val entry = event.toLedgerEntry() ?: return Decision(SmsStatus.REVIEW, card.id)
        // A day after the SMS arrived can't be right: the SMS or the phone's date is wrong
        if (entry.date.isAfter(receivedOn.plusDays(1))) return Decision(SmsStatus.REVIEW, card.id)

        if (anchor != null && !entry.date.isAfter(anchor.statementDate)) return Decision(SmsStatus.OLD, card.id)

        sameEntry(card.id, entry)?.let { return Decision(SmsStatus.MATCHED, card.id, it.id) }
        val id = ledger.insertEntry(entry.toEntity(card.id, description(event)))
        return Decision(SmsStatus.SAVED, card.id, id)
    }

    /**
     * The card an SMS is about. SBI leaves the card out of payment and EMI messages: then it is your only
     * card from that bank, and with two of them the SMS waits for you.
     */
    private suspend fun cardFor(event: CardEvent): CardEntity? {
        val ofBank = cards.all().filter { it.bank.equals(event.bank.label, ignoreCase = true) }
        val last4 = event.last4 ?: return ofBank.singleOrNull()
        return ofBank.find { it.last4 == last4 }
    }

    /**
     * An entry already standing for this one: same card, kind and amount, within a few days.
     *
     * A spend or refund matches only one you typed in yourself: two SMS for the same amount are two spends.
     * A payment also matches one saved from another SMS, because SBI words one payment in two SMS.
     */
    private suspend fun sameEntry(cardId: Long, entry: LedgerEntry): LedgerEntryEntity? {
        val fromSms = messages.linkedEntryIds().toSet()
        fun daysApart(other: LedgerEntryEntity) = abs(ChronoUnit.DAYS.between(other.date, entry.date))
        return ledger.entries(cardId)
            .filter { it.type == entry.type && it.amountPaise == entry.amount.value && daysApart(it) <= SAME_ENTRY_DAYS }
            .filter { entry.type == EntryType.PAYMENT || it.id !in fromSms }
            .minByOrNull(::daysApart)
    }

    private fun description(event: CardEvent): String = when (event) {
        is SpendSms -> event.merchant
        is RefundSms -> event.merchant
        is PaymentSms, is StatementSms, is EmiConversionSms -> ""
    }

    private companion object {
        /** A bank may date an SMS a day or two off from the day you typed in, and SBI's second payment SMS can lag. */
        const val SAME_ENTRY_DAYS = 3L
        val SAME_SMS_WITHIN: Duration = Duration.ofMinutes(2)

        /** How long the text of an SMS is kept: about six statements, enough to check an entry against it. */
        val KEEP_TEXT_FOR: Duration = Duration.ofDays(180)

        /** The same for one SMS however it arrives. Hashed so the index stays small. */
        fun dedupeKey(sms: IncomingSms): String {
            val id = smsSenderId(sms.sender) ?: sms.sender
            val bytes = MessageDigest.getInstance("SHA-256").digest("$id|${sms.sentAt.toEpochMilli()}|${sms.body}".toByteArray())
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
