package com.anooppatel.cardtracker.ui.statement

import com.anooppatel.cardtracker.data.CardLedger
import com.anooppatel.cardtracker.data.LedgerEntryEntity
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.cycleFor
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.engine.isStatementDate
import com.anooppatel.cardtracker.engine.lastBilledCycle
import com.anooppatel.cardtracker.engine.parseInr
import com.anooppatel.cardtracker.ui.DAY
import java.io.Serializable
import java.time.LocalDate

/**
 * What is typed on the statement total screen. [date] null means the first statement on offer.
 * [billedLater] null means "as saved": the spends already marked as billed later.
 * Serializable, so Android can keep it while you are in another app.
 */
data class StatementForm(
    val date: LocalDate? = null,
    val total: String = "",
    val billedLater: Set<Long>? = null,
) : Serializable {

    /** The chosen date. By default the first statement newer than your last total, or else that total, to correct it. */
    fun dateIn(dates: List<LocalDate>, anchorDate: LocalDate?): LocalDate? =
        date?.takeIf { it in dates }
            ?: dates.firstOrNull { anchorDate == null || it.isAfter(anchorDate) }
            ?: dates.firstOrNull()

    /** The ticked spends among [near]. */
    fun ticked(near: List<LedgerEntryEntity>): Set<Long> {
        val ids = near.map { it.id }.toSet()
        return billedLater?.intersect(ids) ?: near.filter { it.postedDate != null }.map { it.id }.toSet()
    }

    fun error(): String? = if (parseInr(total) == null) "Enter the total amount due, like 2957.20" else null
}

/**
 * The statements you can enter on [today]: the latest one that's surely out, and on a statement day, today's too.
 * Never one older than the last total you entered ([anchorDate]): bills count from the latest.
 */
fun statementDates(config: BillingConfig, anchorDate: LocalDate?, today: LocalDate): List<LocalDate> =
    listOfNotNull(lastBilledCycle(today, config).statementDate, today.takeIf { config.isStatementDate(it) })
        .filter { anchorDate == null || !it.isBefore(anchorDate) }

/** How the bank's total compares with ours. [matches] asks for the green look. */
data class Comparison(val title: String, val detail: String, val matches: Boolean)

/** [entered] is the total you saved for this same statement before, if any. */
fun comparison(total: Paise, estimate: Paise?, entered: Paise?): Comparison? {
    if (estimate == null) {
        return entered?.let { Comparison("You entered ${it.formatInr()} for this statement before.", "Saving replaces it.", false) }
    }
    val difference = total - estimate
    val predicted = "We predicted ${estimate.formatInr()} for this bill."
    return when {
        difference == Paise.ZERO -> Comparison("Matches our estimate exactly.", predicted, true)
        difference > -Paise.ONE_RUPEE && difference < Paise.ONE_RUPEE ->
            Comparison("Matches our estimate, to the rupee.", predicted, true)
        difference > Paise.ZERO -> Comparison(
            "${difference.formatInr()} more than our estimate.",
            "$predicted Usually that's interest, a fee, an EMI line or a spend you haven't added.",
            false,
        )
        else -> Comparison(
            "${(-difference).formatInr()} less than our estimate.",
            "$predicted Usually that's a refund you haven't added, or a spend the bank will bill next time.",
            false,
        )
    }
}

/** Everything on the screen, already worded. */
data class StatementUiState(
    val card: String,
    val dates: List<DateChoice>,
    val date: LocalDate?,
    val comparison: Comparison?,
    /** Spends from just before the statement, which you can mark as not on it. */
    val spends: List<NearSpend>,
    /** "8 Feb": the bill a ticked spend moves to. */
    val nextStatement: String,
)

data class DateChoice(val date: LocalDate, val label: String)

data class NearSpend(val id: Long, val text: String, val date: String, val ticked: Boolean)

fun statementUiState(ledger: CardLedger, form: StatementForm, today: LocalDate): StatementUiState {
    val config = ledger.card.billingConfig()
    val dates = statementDates(config, ledger.anchor?.statementDate, today)
    val date = form.dateIn(dates, ledger.anchor?.statementDate)
    val near = date?.let(ledger::spendsNear).orEmpty()
    val ticked = form.ticked(near)
    val total = parseInr(form.total)
    return StatementUiState(
        card = "${ledger.card.bank} •• ${ledger.card.last4}",
        dates = dates.map { DateChoice(it, if (it == today) "Today, ${it.format(DAY)}" else it.format(DAY)) },
        date = date,
        comparison = if (date == null || total == null) null else comparison(
            total = total,
            estimate = ledger.estimate(date, ticked),
            entered = ledger.anchor?.takeIf { it.statementDate == date }?.totalDue,
        ),
        spends = near.map {
            NearSpend(
                id = it.id,
                text = listOf(Paise(it.amountPaise).formatInr(), it.description).filter(String::isNotBlank).joinToString(" · "),
                date = it.date.format(DAY),
                ticked = it.id in ticked,
            )
        },
        nextStatement = date?.let { cycleFor(it.plusDays(1), config).statementDate.format(DAY) }.orEmpty(),
    )
}