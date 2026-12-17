package com.anooppatel.cardtracker.ui.home

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.engine.BillStatus
import com.anooppatel.cardtracker.engine.CardSummary
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.PaymentStatus
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.ui.DAY
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Everything on the home screen, already worded. The screen only draws it. */
data class HomeUiState(val today: String, val banner: Banner?, val cards: List<CardTile>)

/** The coloured box on top: "do I owe anything now?" */
data class Banner(val label: String, val amount: String, val detail: String)

data class CardTile(
    val id: Long,
    val bank: String,
    val name: String,
    val last4: String,
    val chip: Chip?,
    /** The generated bill, while some of it is still unpaid. */
    val lastBill: BillFigure?,
    /** Null until the card has its first statement total. */
    val nextBill: BillFigure?,
    val notes: List<String>,
    /** The button that asks for a statement total, when one is due to be entered. */
    val statementAction: String? = null,
)

/** An amount with its caption, and a date with its caption. */
data class BillFigure(val amountLabel: String, val amount: String, val dateLabel: String, val date: String)

data class Chip(val text: String, val tone: Tone)

enum class Tone { GOOD, NEUTRAL, ATTENTION }

/** Turns the engine's numbers into the words on screen. A pure function, so every case is easy to test. */
fun homeUiState(overviews: List<CardOverview>, today: LocalDate): HomeUiState =
    HomeUiState(
        today = today.format(DAY_WITH_WEEKDAY),
        banner = bannerOf(overviews, today),
        cards = overviews.map { tileOf(it, today) },
    )

private fun bannerOf(overviews: List<CardOverview>, today: LocalDate): Banner? {
    val known = overviews.filter { it.summary != null }
    if (known.isEmpty()) return null

    val unpaid = known.filter { it.lastBill.remaining > Paise.ZERO }.sortedBy { it.lastBill.cycle.dueDate }
    // Don't let a total look complete when a card isn't in it
    val notCounted = (overviews - known.toSet()).joinToString { it.card.displayName }
    val suffix = if (notCounted.isEmpty()) "" else "\nNot counted yet: $notCounted"

    if (unpaid.isNotEmpty()) {
        val first = unpaid.first()
        val total = unpaid.fold(Paise.ZERO) { sum, overview -> sum + overview.lastBill.remaining }
        val prefix = if (unpaid.size > 1) "First: " else ""
        return Banner(
            label = if (unpaid.any { it.lastBillIsEstimate }) "Left to pay · estimate" else "Left to pay",
            amount = total.formatInr(),
            detail = "$prefix${first.card.displayName}, due ${first.lastBill.cycle.dueDate.format(DAY)} · " +
                    daysLeft(first.lastBill.daysToDue) + suffix,
        )
    }

    val next = known.filter { it.nextBill.closing >= Paise.ONE_RUPEE }.minByOrNull { it.nextBill.cycle.dueDate }
    val detail = if (next == null) {
        "No new spends to bill yet"
    } else {
        "Next due: ${next.card.displayName}, ${next.nextBill.cycle.dueDate.format(DAY)} · " +
                "about ${next.nextBill.closing.formatRounded()} so far"
    }
    return Banner("Nothing due right now", "₹0", detail + suffix)
}

private fun tileOf(overview: CardOverview, today: LocalDate): CardTile {
    val card = overview.card
    val summary = overview.summary
    return CardTile(
        id = card.id,
        bank = card.bank,
        name = card.displayName,
        last4 = card.last4,
        chip = summary?.let { chipOf(it.lastStatement) },
        lastBill = summary?.lastStatement?.takeIf { it.remaining > Paise.ZERO }?.let {
            BillFigure(
                amountLabel = "Left to pay",
                amount = it.remaining.formatInr(),
                dateLabel = "${it.cycle.statementDate.format(DAY)} bill",
                date = "Due ${it.cycle.dueDate.format(DAY)}",
            )
        },
        nextBill = summary?.nextBillSoFar?.let {
            BillFigure(
                amountLabel = "Next bill so far",
                amount = it.closing.formatInr(),
                dateLabel = "Statement · Due",
                date = "${it.cycle.statementDate.format(DAY)} · ${it.cycle.dueDate.format(DAY)}",
            )
        },
        notes = if (summary == null) {
            listOf("Add your last statement total to see this card's bills.")
        } else {
            notesOf(summary, overview, today)
        },
        statementAction = summary?.let { statementActionOf(it, overview, today) },
    )
}

/** Asks for a statement total once a bill we only estimated is out, and on the statement day itself. */
private fun statementActionOf(summary: CardSummary, overview: CardOverview, today: LocalDate): String? = when {
    overview.lastBillIsEstimate -> "Add the ${summary.lastStatement.cycle.statementDate.format(DAY)} statement total"
    summary.nextBillSoFar.cycle.statementDate == today -> "Add today's statement total"
    else -> null
}

internal fun chipOf(bill: BillStatus): Chip? = when (bill.status) {
    PaymentStatus.OPEN -> null
    PaymentStatus.PAID -> Chip(if (bill.amountDue >= Paise.ONE_RUPEE) "Paid" else "Nothing due", Tone.GOOD)
    PaymentStatus.OVERDUE -> Chip("Past due date", Tone.ATTENTION)
    PaymentStatus.UNPAID, PaymentStatus.PARTIALLY_PAID -> Chip(
        text = when (bill.daysToDue) {
            0L -> "Due today"
            1L -> "Due tomorrow"
            else -> "Due in ${bill.daysToDue} days"
        },
        tone = if (bill.daysToDue <= SOON_DAYS) Tone.ATTENTION else Tone.NEUTRAL,
    )
}

private fun notesOf(summary: CardSummary, overview: CardOverview, today: LocalDate): List<String> = buildList {
    val last = summary.lastStatement
    val next = summary.nextBillSoFar

    if (overview.lastBillIsEstimate) {
        add("The ${last.cycle.statementDate.format(DAY)} bill is our estimate until you add its statement total.")
    }
    // The bank carries an unpaid bill into the next one, so the two amounts overlap. Say so.
    if (last.remaining > Paise.ZERO) add("Next bill includes ${last.remaining.formatInr()} still unpaid.")
    if (next.emi > Paise.ZERO) add("Includes EMI ${next.emi.formatInr()}.")
    if (next.closing <= -Paise.ONE_RUPEE) add("You've paid more than you owe. The bank will adjust it.")

    val mayMove = overview.amountThatMayMove ?: Paise.ZERO
    if (mayMove > Paise.ZERO) add("${mayMove.formatInr()} may move to the bill after this one.")

    val statement = next.cycle.statementDate
    when (val days = ChronoUnit.DAYS.between(today, statement)) {
        0L -> add("Closes today.")
        1L -> add("Closes tomorrow, ${statement.format(DAY)}.")
        in 2L..SOON_DAYS -> add("Closes on ${statement.format(DAY)}, in $days days.")
    }
}

private fun daysLeft(days: Long): String = when {
    days < -1 -> "${-days} days ago"
    days == -1L -> "yesterday"
    days == 0L -> "today"
    days == 1L -> "tomorrow"
    else -> "$days days left"
}

/** ₹2,957.20 -> "₹2,957": for rough figures, where paise would be false precision. */
private fun Paise.formatRounded(): String = Paise((value + 50) / 100 * 100).formatInr().removeSuffix(".00")

private val CardEntity.displayName: String get() = nickname.ifBlank { bank }

// Only for overviews that have a summary
private val CardOverview.lastBill get() = summary!!.lastStatement
private val CardOverview.nextBill get() = summary!!.nextBillSoFar

private const val SOON_DAYS = 3L
private val DAY_WITH_WEEKDAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)