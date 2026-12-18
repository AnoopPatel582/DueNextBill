package com.anooppatel.cardtracker.data

import androidx.room.withTransaction
import com.anooppatel.cardtracker.engine.CardSummary
import com.anooppatel.cardtracker.engine.EmiInstallment
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.Reminder
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.amountThatMayMove
import com.anooppatel.cardtracker.engine.cardSummary
import com.anooppatel.cardtracker.engine.cycleFor
import com.anooppatel.cardtracker.engine.estimatedBill
import com.anooppatel.cardtracker.engine.isStatementDate
import com.anooppatel.cardtracker.engine.reminderFor
import com.anooppatel.cardtracker.engine.spendsThatMayMove
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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

/** Everything stored for one card, with the latest statement total you entered ([anchor], null before the first). */
data class CardLedger(
    val card: CardEntity,
    val anchor: StatementAnchor?,
    val entries: List<LedgerEntryEntity>,
    val installments: List<EmiInstallment>,
) {
    /** Spends from the last days before [statementDate] that the bank may have billed on the next statement instead. */
    fun spendsNear(statementDate: LocalDate): List<LedgerEntryEntity> = spendsNear(card, entries, statementDate)

    /**
     * Our estimate of the total on [statementDate], if the spends in [billedLater] aren't on it.
     * Null when there is nothing to estimate: that statement's total is already entered.
     */
    fun estimate(statementDate: LocalDate, billedLater: Set<Long>): Paise? {
        val anchor = anchor ?: return null
        val near = spendsNear(statementDate).map { it.id }.toSet()
        val asTicked = entries.map {
            when (it.id) {
                in billedLater -> it.copy(postedDate = statementDate.plusDays(1))
                in near -> it.copy(postedDate = null)
                else -> it
            }.toEngine()
        }
        return estimatedBill(statementDate, anchor, card.billingConfig(), asTicked, installments)?.closing
    }
}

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

    /** One entry, or null if it's gone. */
    suspend fun entry(id: Long): LedgerEntryEntity? = ledger.entryById(id)

    /** Saves changes to an entry. [toEngine] checks it first, so an impossible entry is never stored. */
    suspend fun updateEntry(entry: LedgerEntryEntity) {
        entry.toEngine()
        ledger.updateEntries(listOf(entry))
    }

    /** Renames a card. Spaces at the ends are dropped; an empty name shows the bank's name instead. */
    suspend fun renameCard(id: Long, nickname: String) = cards.rename(id, nickname.trim().take(MAX_NICKNAME_LENGTH))

    /** Deletes a card with everything stored for it. This can't be undone. */
    suspend fun deleteCard(id: Long) = cards.deleteById(id)

    suspend fun addInstallments(cardId: Long, installments: List<EmiInstallment>) =
        ledger.insertInstallments(installments.map { it.toEntity(cardId) })


    /** Adds an EMI. Rejects a first bill that isn't one of the card's statement dates. */
    suspend fun addEmi(cardId: Long, plan: EmiPlan, name: String = ""): Long {
        check(cardId, plan)
        return ledger.insertPlan(plan.toEntity(cardId, name))
    }

    /** One EMI, or null if it's gone. */
    suspend fun emi(id: Long): EmiPlanEntity? = ledger.planById(id)

    /** Saves changes to an EMI, checked the same way as a new one. */
    suspend fun updateEmi(emi: EmiPlanEntity) {
        check(emi.cardId, emi.toEngine())
        ledger.updatePlan(emi)
    }

    suspend fun deleteEmi(id: Long) = ledger.deletePlanById(id)

    fun observeEmis(cardId: Long): Flow<List<EmiPlanEntity>> = ledger.observePlans(cardId)

    private suspend fun check(cardId: Long, plan: EmiPlan) {
        val card = requireNotNull(cards.byId(cardId)) { "no card with id $cardId" }
        plan.billDates(card.billingConfig())
    }

    /**
     * Records an official statement total. It becomes the new starting point if it is the latest.
     * Rejects a date this card has no statement on: once saved, it would break every calculation after it.
     *
     * [billedLater] are spends from the last days before the statement that aren't on it, because the merchant
     * settled them late: they're counted on the next bill. Every other spend from those days is on this statement.
     * All of it is one transaction, so the total and the spends never disagree.
     */
    suspend fun saveStatement(cardId: Long, anchor: StatementAnchor, billedLater: Set<Long> = emptySet()) = db.withTransaction {
        val card = requireNotNull(cards.byId(cardId)) { "no card with id $cardId" }
        val date = anchor.statementDate
        require(card.billingConfig().isStatementDate(date)) { "${card.bank} has no statement on $date" }
        require(!date.isAfter(LocalDate.now(clock))) { "the statement of $date doesn't exist yet" }
        val near = spendsNear(card, ledger.entries(cardId), date)
        require(near.map { it.id }.containsAll(billedLater)) { "only a spend from just before $date can be billed later" }

        ledger.upsertAnchor(anchor.toEntity(cardId))
        ledger.updateEntries(near.map { it.copy(postedDate = if (it.id in billedLater) date.plusDays(1) else null) })
    }

    fun observeEntries(cardId: Long): Flow<List<LedgerEntryEntity>> = ledger.observeEntries(cardId)

    /** Everything stored for one card, kept up to date. Emits null if the card doesn't exist. */
    fun observeLedger(cardId: Long): Flow<CardLedger?> =
        combine(
            cards.observeById(cardId),
            ledger.observeEntries(cardId),
            ledger.observeInstallments(cardId),
            ledger.observePlans(cardId),
            ledger.observeLatestAnchor(cardId),
        ) { card, entries, installments, plans, anchor ->
            card?.let {
                // Each EMI you entered becomes one line per statement, counted like a line from the bank's schedule
                val emiLines = plans.flatMap { plan -> plan.toEngine().installments(it.billingConfig()) }
                CardLedger(it, anchor?.toEngine(), entries, installments.map { line -> line.toEngine() } + emiLines)
            }
        }

    /** One card's overview, kept up to date. Emits null if the card doesn't exist. */
    fun observeOverview(cardId: Long): Flow<CardOverview?> = observeLedger(cardId).map { it?.let(::overviewOf) }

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

    private fun overviewOf(stored: CardLedger): CardOverview {
        val (card, anchor, entries, installments) = stored
        val today = LocalDate.now(clock)
        // A statement from the future is only possible if the phone's date was moved back after saving it
        if (anchor == null) return CardOverview(card, null, null, null)
        if (today.isBefore(anchor.statementDate)) return CardOverview(card, null, null, null, anchorDate = anchor.statementDate)

        val engineEntries = entries.map { it.toEngine() }
        val summary = cardSummary(
            anchor = anchor,
            config = card.billingConfig(),
            entries = engineEntries,
            installments = installments,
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

/** The spends a bank may bill on the statement after [statementDate]: those from its last days, by the day you paid. */
private fun spendsNear(card: CardEntity, entries: List<LedgerEntryEntity>, statementDate: LocalDate): List<LedgerEntryEntity> {
    val cycle = cycleFor(statementDate, card.billingConfig())
    return entries.filter { spendsThatMayMove(cycle, listOf(it.toEngine())).isNotEmpty() }
}