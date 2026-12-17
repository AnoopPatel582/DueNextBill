package com.anooppatel.cardtracker.engine

import java.time.LocalDate

/** The longest EMI the app accepts: 10 years. Anything longer is almost surely a typing mistake. */
const val MAX_EMI_MONTHS = 120

/**
 * An EMI entered as the same amount every month, the way it shows on your statement, GST included.
 * [firstMonth] is for a first EMI of a different amount: banks often charge extra days of interest on it.
 *
 * Only the monthly total is known, not its split, so each line carries the whole amount as principal.
 * The real amounts can differ by a few rupees a month; each statement total you enter corrects that.
 */
data class EmiPlan(
    val firstBill: LocalDate,
    val months: Int,
    val monthly: Paise,
    val firstMonth: Paise? = null,
) {
    init {
        require(months in 1..MAX_EMI_MONTHS) { "months must be 1..$MAX_EMI_MONTHS: $months" }
        require(monthly > Paise.ZERO) { "monthly amount must be positive: $monthly" }
        require(firstMonth == null || firstMonth > Paise.ZERO) { "first month's amount must be positive: $firstMonth" }
    }

    /** The statements it is billed on, one a month, oldest first. [firstBill] must be one of the card's statement dates. */
    fun billDates(config: BillingConfig): List<LocalDate> {
        require(config.isStatementDate(firstBill)) { "$firstBill is not a statement date for $config" }
        return generateSequence(firstBill) { nextStatement(it, config) }.take(months).toList()
    }

    /** One EMI line per statement, ready for [billFor]. */
    fun installments(config: BillingConfig): List<EmiInstallment> =
        billDates(config).mapIndexed { index, date ->
            val amount = if (index == 0) firstMonth ?: monthly else monthly
            EmiInstallment(date, principal = amount, interest = Paise.ZERO, tax = Paise.ZERO)
        }
}

/** The statement after [statementDate]. */
fun nextStatement(statementDate: LocalDate, config: BillingConfig): LocalDate =
    cycleFor(statementDate.plusDays(1), config).statementDate

/** The statement before [statementDate]: the day before its cycle starts. */
fun previousStatement(statementDate: LocalDate, config: BillingConfig): LocalDate =
    cycleFor(statementDate, config).start.minusDays(1)