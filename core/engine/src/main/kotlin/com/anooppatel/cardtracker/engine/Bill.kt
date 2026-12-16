package com.anooppatel.cardtracker.engine

import java.time.LocalDate

/**
 * A bill for one cycle, computed the way a bank statement does it:
 *
 *   closing = opening - payments - credits + charges + emi
 *
 * [opening] is the previous statement's closing balance. A negative [closing]
 * means you overpaid and the card is in credit. For the cycle that is still
 * running, the amounts are "so far".
 */
data class Bill(
    val cycle: Cycle,
    val opening: Paise,
    val charges: Paise,
    val credits: Paise,
    val payments: Paise,
    val emi: Paise,
) {
    val closing: Paise get() = opening - payments - credits + charges + emi
}

/** An official statement total we trust. Bills are computed forward from it ("observed beats computed"). */
data class StatementAnchor(val statementDate: LocalDate, val totalDue: Paise)

/** The bill for [cycle]: sums the entries billed inside it, and the EMI lines dated inside it. */
fun billFor(
    cycle: Cycle,
    opening: Paise,
    entries: List<LedgerEntry>,
    installments: List<EmiInstallment>,
): Bill {
    val dates = cycle.start..cycle.statementDate
    val inCycle = entries.filter { it.billedOn in dates }

    fun sumOf(vararg types: EntryType): Paise =
        inCycle
            .filter { it.type in types && !it.convertedToEmi }
            .fold(Paise.ZERO) { total, entry -> total + entry.amount }

    return Bill(
        cycle = cycle,
        opening = opening,
        charges = sumOf(EntryType.SPEND, EntryType.FEE),
        credits = sumOf(EntryType.CREDIT),
        payments = sumOf(EntryType.PAYMENT),
        emi = installments
            .filter { it.billDate in dates } // a schedule can be a day off, and no line may go missing
            .fold(Paise.ZERO) { total, line -> total + line.total },
    )
}

/**
 * Every bill after [anchor], up to and including the cycle that contains [today]. The last one is always the
 * bill still building up: on the anchor's own statement day, that is the cycle starting tomorrow.
 * Each bill's closing balance becomes the next bill's opening balance.
 * Entries billed on or before the anchor's statement date are already inside its total, so they are ignored.
 */
fun billsSince(
    anchor: StatementAnchor,
    config: BillingConfig,
    entries: List<LedgerEntry>,
    installments: List<EmiInstallment>,
    today: LocalDate,
): List<Bill> {
    require(config.isStatementDate(anchor.statementDate)) {
        "${anchor.statementDate} is not a statement date for $config"
    }

    val bills = mutableListOf<Bill>()
    var opening = anchor.totalDue
    var cycle = cycleFor(anchor.statementDate.plusDays(1), config)

    do {
        val bill = billFor(cycle, opening, entries, installments)
        bills += bill
        opening = bill.closing
        cycle = cycleFor(cycle.statementDate.plusDays(1), config)
    } while (!cycle.start.isAfter(today))
    return bills
}

/**
 * Our own calculation of the bill on [statementDate], counted forward from [anchor]. It's what we compare
 * the bank's total with. Null when [anchor] is that statement or a later one: there is nothing to estimate.
 */
fun estimatedBill(
    statementDate: LocalDate,
    anchor: StatementAnchor,
    config: BillingConfig,
    entries: List<LedgerEntry>,
    installments: List<EmiInstallment>,
): Bill? {
    if (!statementDate.isAfter(anchor.statementDate)) return null
    require(config.isStatementDate(statementDate)) { "$statementDate is not a statement date for $config" }
    // Counting up to the statement day itself makes its bill the last one
    return billsSince(anchor, config, entries, installments, today = statementDate).last()
}
