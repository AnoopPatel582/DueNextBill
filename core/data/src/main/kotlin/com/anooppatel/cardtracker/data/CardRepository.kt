package com.anooppatel.cardtracker.data

import androidx.room.withTransaction
import com.anooppatel.cardtracker.engine.CardSummary
import com.anooppatel.cardtracker.engine.EmiInstallment
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.Reminder
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.amountThatMayMove
import com.anooppatel.cardtracker.engine.cardSummary
import com.anooppatel.cardtracker.engine.isStatementDate
import com.anooppatel.cardtracker.engine.reminderFor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.time.Clock
import java.time.LocalDate

/**
 * Everything the home screen shows for one card.
 *
 * [summary], [amountThatMayMove] and [reminder] are null until you enter the card's first
 * statement total: without an anchor the engine has nowhere to start counting from.
 */
data class CardOverview(
    val card: CardEntity,
    val summary: CardSummary?,
    /** The part of the next bill so far that may still slip to the bill after it. */
    val amountThatMayMove: Paise?,
    /** The reminder for the last statement today, if any. */
    val reminder: Reminder?,
    /** True when the last bill is our own calculation, because you haven't entered that statement's total yet. */
    val lastBillIsEstimate: Boolean = false,
    /** The date of the last statement total you entered. Entries on or before it are already in that total. */
    val anchorDate: LocalDate? = null,
)

/**
 * The only door the UI uses to the data: it writes through here, and reads [CardOverview]s that
 * the engine recomputes every time a card, entry, EMI line or statement changes.
 *
 * [clock] says what "today" is. Tests pass a fixed one.
 */
class CardRepository(private val db: AppDatabase, private val clock: Clock = Clock.systemDefaultZone()) {

    private val cards = db.cardDao()
    private val ledger = db.ledgerDao()

    /**
     * Adds a card, with its first statement total if you have it. It's one transaction: if the statement
     * is rejected, the card isn't saved either, so you never get half a card.
     */
    suspend fun addCard(card: CardEntity, firstStatement: StatementAnchor? = null): Long = db.withTransaction {
        val id = cards.insert(card)
        if (firstStatement != null) saveStatement(id, firstStatement)
        id
    }

    suspend fun hasCard(bank: String, last4: String): Boolean = cards.exists(bank, last4)

    suspend fun addEntry(cardId: Long, entry: LedgerEntry, description: String = ""): Long =
        ledger.insertEntry(entry.toEntity(cardId, description))

    suspend fun deleteEntry(entry: LedgerEntryEntity) = ledger.deleteEntry(entry)

    /** Removes an entry by the id [addEntry] returned. Does nothing if it's already gone. */
    suspend fun deleteEntry(id: Long) = ledger.deleteEntryById(id)

    suspend fun addInstallments(cardId: Long, installments: List<EmiInstallment>) =
        ledger.insertInstallments(installments.map { it.toEntity(cardId) })

    /**
     * Records an official statement total. It becomes the new starting point if it is the latest.
     * Rejects a date this card has no statement on: once saved, it would break every calculation after it.
     */
    suspend fun saveStatement(cardId: Long, anchor: StatementAnchor) {
        val card = requireNotNull(cards.byId(cardId)) { "no card with id $cardId" }
        val date = anchor.statementDate
        require(card.billingConfig().isStatementDate(date)) { "${card.bank} has no statement on $date" }
        require(!date.isAfter(LocalDate.now(clock))) { "the statement of $date doesn't exist yet" }
        ledger.upsertAnchor(anchor.toEntity(cardId))
    }

    fun observeEntries(cardId: Long): Flow<List<LedgerEntryEntity>> = ledger.observeEntries(cardId)

    /** One card's overview, kept up to date. Emits null if the card doesn't exist. */
    fun observeOverview(cardId: Long): Flow<CardOverview?> =
        combine(
            cards.observeById(cardId),
            ledger.observeEntries(cardId),
            ledger.observeInstallments(cardId),
            ledger.observeLatestAnchor(cardId),
        ) { card, entries, installments, anchor ->
            card?.let { overviewOf(it, entries, installments, anchor) }
        }

    /** Every card's overview, in the order the cards were added. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAllOverviews(): Flow<List<CardOverview>> =
        cards.observeAll().flatMapLatest { all ->
            if (all.isEmpty()) {
                flowOf(emptyList())
            } else {
                // A card deleted mid-way emits null for a moment before the card list catches up
                combine(all.map { observeOverview(it.id) }) { overviews -> overviews.filterNotNull() }
            }
        }

    private fun overviewOf(
        card: CardEntity,
        entries: List<LedgerEntryEntity>,
        installments: List<EmiInstallmentEntity>,
        anchor: StatementAnchorEntity?,
    ): CardOverview {
        val today = LocalDate.now(clock)
        // A statement from the future is only possible if the phone's date was moved back after saving it
        if (anchor == null) return CardOverview(card, null, null, null)
        if (today.isBefore(anchor.statementDate)) return CardOverview(card, null, null, null, anchorDate = anchor.statementDate)

        val engineEntries = entries.map { it.toEngine() }
        val summary = cardSummary(
            anchor = anchor.toEngine(),
            config = card.billingConfig(),
            entries = engineEntries,
            installments = installments.map { it.toEngine() },
            today = today,
        )
        return CardOverview(
            card = card,
            summary = summary,
            amountThatMayMove = amountThatMayMove(summary.nextBillSoFar.cycle, engineEntries),
            reminder = reminderFor(summary.lastStatement),
            lastBillIsEstimate = summary.lastStatement.cycle.statementDate != anchor.statementDate,
            anchorDate = anchor.statementDate,
        )
    }
}