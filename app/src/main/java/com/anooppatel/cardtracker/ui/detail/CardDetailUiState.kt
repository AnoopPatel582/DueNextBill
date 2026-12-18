package com.anooppatel.cardtracker.ui.detail

import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.data.LedgerEntryEntity
import com.anooppatel.cardtracker.engine.Bill
import com.anooppatel.cardtracker.engine.BillStatus
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.PaymentStatus
import com.anooppatel.cardtracker.engine.cycleFor
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.ui.DAY
import com.anooppatel.cardtracker.ui.addentry.label
import com.anooppatel.cardtracker.ui.emi.EmiRow
import com.anooppatel.cardtracker.ui.emi.toRow
import com.anooppatel.cardtracker.ui.home.Chip
import com.anooppatel.cardtracker.ui.home.chipOf
import java.time.LocalDate

/** Everything on the card detail screen, already worded. The screen only draws it. */
data class CardDetailUiState(
    val id: Long,
    val name: String,
    /** The name as saved, to fill in the rename box. Empty when the card shows its bank's name. */
    val nickname: String,
    val bank: String,
    val last4: String,
    /** How the next bill adds up. Null until the card has a statement total. */
    val nextBill: Breakdown?,
    val lastBill: LastBill?,
    /** The button that adds or corrects a statement total. */
    val statementAction: String?,
    val entriesTitle: String,
    /** The entries counted after your last statement total, newest first. Older ones are inside that total. */
    val entries: List<EntryRow>,
    /** Every EMI on the card, finished ones too. */
    val emis: List<EmiRow>,
    val deleteWarning: String,
)

/** The next bill, line by line, the way a bank statement adds it up. */
data class Breakdown(val amount: String, val dates: String, val lines: List<Line>, val total: Line, val note: String?)

data class Line(val label: String, val amount: String)

data class LastBill(val title: String, val amount: String, val detail: String, val chip: Chip?)

data class EntryRow(val id: Long, val title: String, val detail: String, val amount: String)

fun cardDetailUiState(overview: CardOverview, entries: List<LedgerEntryEntity>, today: LocalDate, emis: List<EmiPlanEntity> = emptyList(),): CardDetailUiState {
    val card = overview.card
    val summary = overview.summary
    val anchorDate = overview.anchorDate
    val counted = entries
        .filter { anchorDate == null || it.toEngine().billedOn.isAfter(anchorDate) }
        .sortedWith(compareByDescending<LedgerEntryEntity> { it.date }.thenByDescending { it.id })
    val name = card.nickname.ifBlank { card.bank }
    val added = listOfNotNull(
        count(entries.size, "entry", "entries"),
        count(emis.size, "EMI", "EMIs"),
    )
    return CardDetailUiState(
        id = card.id,
        name = name,
        nickname = card.nickname,
        bank = card.bank,
        last4 = card.last4,
        nextBill = summary?.let { breakdownOf(it.nextBillSoFar, overview.amountThatMayMove) },
        lastBill = summary?.let { lastBillOf(it.lastStatement, overview.lastBillIsEstimate) },
        statementAction = when {
            summary == null || anchorDate == null -> null
            overview.lastBillIsEstimate -> "Add the ${summary.lastStatement.cycle.statementDate.format(DAY)} statement total"
            summary.nextBillSoFar.cycle.statementDate == today -> "Add today's statement total"
            else -> "Change the ${anchorDate.format(DAY)} statement total"
        },
        entriesTitle = anchorDate?.let { "Since your ${it.format(DAY)} statement" } ?: "Entries",
        entries = counted.map { rowOf(it, card.billingConfig()) },
        emis = emis.map { it.toRow(card.billingConfig(), today) },
        deleteWarning = when (added.size) {
            0 -> "This removes $name and its statement totals."
            1 -> "This removes $name, its statement totals and ${added[0]} you added."
            else -> "This removes $name, its statement totals, ${added[0]} and ${added[1]} you added."
        } + " You can't undo this.",
    )
}

private fun breakdownOf(bill: Bill, mayMove: Paise?): Breakdown = Breakdown(
    amount = bill.closing.formatInr(),
    dates = "Statement ${bill.cycle.statementDate.format(DAY)} · Due ${bill.cycle.dueDate.format(DAY)}",
    lines = buildList {
        add(Line("From last bill", bill.opening.formatInr()))
        add(Line("Paid", less(bill.payments)))
        add(Line("Spends and fees", bill.charges.formatInr()))
        add(Line("Refunds", less(bill.credits)))
        if (bill.emi > Paise.ZERO) add(Line("EMI", bill.emi.formatInr()))
    },
    total = Line("Total so far", bill.closing.formatInr()),
    note = mayMove?.takeIf { it > Paise.ZERO }?.let { "${it.formatInr()} of it may move to the bill after this one." },
)

private fun lastBillOf(bill: BillStatus, isEstimate: Boolean): LastBill = LastBill(
    title = "${bill.cycle.statementDate.format(DAY)} bill" + if (isEstimate) " · our estimate" else "",
    amount = bill.amountDue.formatInr(),
    detail = when {
        bill.status == PaymentStatus.PAID && bill.amountDue < Paise.ONE_RUPEE -> "Nothing to pay"
        bill.status == PaymentStatus.PAID -> "Paid in full"
        else -> "${bill.remaining.formatInr()} left to pay · due ${bill.cycle.dueDate.format(DAY)}"
    },
    chip = chipOf(bill),
)

private fun rowOf(entry: LedgerEntryEntity, config: BillingConfig): EntryRow {
    val amount = Paise(entry.amountPaise).formatInr()
    val detail = buildList {
        add(entry.date.format(DAY))
        if (entry.description.isNotBlank() && entry.type != EntryType.SPEND) add(entry.type.label)
        if (entry.convertedToEmi) {
            add("Turned into EMI") // its amount is billed as the EMI lines, not as one spend
        } else {
            entry.postedDate?.let { add("on the ${cycleFor(it, config).statementDate.format(DAY)} bill") }
        }
    }
    return EntryRow(
        id = entry.id,
        title = entry.description.ifBlank { entry.type.label },
        detail = detail.joinToString(" · "),
        amount = if (entry.type == EntryType.PAYMENT || entry.type == EntryType.CREDIT) "− $amount" else amount,
    )
}

/** "the 1 entry", "the 3 entries", or null for none. */
private fun count(n: Int, one: String, many: String): String? = when (n) {
    0 -> null
    1 -> "the 1 $one"
    else -> "the $n $many"
}


/** "− ₹450.00", or "₹0.00": an amount that lowers the bill. */
private fun less(amount: Paise): String = if (amount == Paise.ZERO) amount.formatInr() else "− ${amount.formatInr()}"