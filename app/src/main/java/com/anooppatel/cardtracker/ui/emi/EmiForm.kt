package com.anooppatel.cardtracker.ui.emi

import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.MAX_EMI_MONTHS
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.cycleFor
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.engine.parseInr
import com.anooppatel.cardtracker.ui.DAY
import java.io.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class EmiField { MONTHLY, MONTHS, FIRST_MONTH }

/**
 * What is typed in the EMI form. [firstBill] null means the card's next statement, where a new EMI usually starts.
 * Serializable, so Android can keep it while you are in another app.
 */
data class EmiForm(
    val name: String = "",
    val monthly: String = "",
    val months: String = "",
    val firstBill: LocalDate? = null,
    val differentFirst: Boolean = false,
    val firstMonth: String = "",
) : Serializable {

    fun firstBillOn(config: BillingConfig, today: LocalDate): LocalDate = firstBill ?: cycleFor(today, config).statementDate

    fun errors(): Map<EmiField, String> = buildMap {
        when (parseInr(monthly)) {
            null -> put(EmiField.MONTHLY, "Enter the monthly amount, like 238.52")
            Paise.ZERO -> put(EmiField.MONTHLY, "Enter an amount above ₹0")
            else -> Unit
        }
        val count = months.toIntOrNull()
        when {
            count == null -> put(EmiField.MONTHS, "Enter how many months, like 12")
            count !in 1..MAX_EMI_MONTHS -> put(EmiField.MONTHS, "Enter 1 to $MAX_EMI_MONTHS months")
        }
        if (differentFirst) {
            when (parseInr(firstMonth)) {
                null -> put(EmiField.FIRST_MONTH, "Enter the first month's amount, like 264.59")
                Paise.ZERO -> put(EmiField.FIRST_MONTH, "Enter an amount above ₹0")
                else -> Unit
            }
        }
    }

    /** The plan, or null while the form has errors. */
    fun planOrNull(config: BillingConfig, today: LocalDate): EmiPlan? {
        if (errors().isNotEmpty()) return null
        return EmiPlan(
            firstBill = firstBillOn(config, today),
            months = months.toInt(),
            monthly = checkNotNull(parseInr(monthly)),
            firstMonth = if (differentFirst) parseInr(firstMonth) else null,
        )
    }
}

/** The form filled in with a saved EMI. */
fun EmiPlanEntity.toForm() = EmiForm(
    name = name,
    monthly = typed(monthlyPaise),
    months = "$months",
    firstBill = firstBill,
    differentFirst = firstMonthPaise != null,
    firstMonth = firstMonthPaise?.let(::typed).orEmpty(),
)

/** 23852 paise as you'd type it: "238.52". Whole rupees without ".00". */
private fun typed(paise: Long): String =
    "${paise / 100}" + if (paise % 100 == 0L) "" else "." + "${paise % 100}".padStart(2, '0')

/**
 * Says what the EMI adds to your bills before you save it, and which months your last statement total
 * already includes, so you aren't surprised when an early month changes nothing.
 */
fun emiHint(plan: EmiPlan, config: BillingConfig, anchorDate: LocalDate?): String {
    val dates = plan.billDates(config)
    val span = if (dates.size == 1) {
        "1 bill: ${dates.first().format(DAY_YEAR)}."
    } else {
        "${dates.size} bills: ${dates.first().format(DAY_YEAR)} to ${dates.last().format(DAY_YEAR)}."
    }
    val included = anchorDate?.let { anchor -> dates.count { !it.isAfter(anchor) } } ?: 0
    val statement = anchorDate?.format(DAY)
    return when (included) {
        0 -> span
        dates.size -> "$span Your $statement statement total already includes all of them, so no bill changes."
        else -> "$span Your $statement statement total already includes the first $included, so it's added from the " +
                "${dates[included].format(DAY)} bill."
    }
}

/** How an EMI is listed on the card: what it's called, what it costs and how many bills are still to come. */
data class EmiRow(val id: Long, val title: String, val detail: String, val status: String)

fun EmiPlanEntity.toRow(config: BillingConfig, today: LocalDate): EmiRow {
    val (detail, status) = emiSummary(toEngine(), config, today)
    return EmiRow(id, name.ifBlank { "EMI" }, detail, status)
}

/** "₹238.52 a month · 8 Nov 2026 to 8 Oct 2027", and "10 bills left" (the ones after [today]). */
private fun emiSummary(plan: EmiPlan, config: BillingConfig, today: LocalDate): Pair<String, String> {
    val dates = plan.billDates(config)
    val left = dates.count { it.isAfter(today) }
    val detail = "${plan.monthly.formatInr()} a month · ${dates.first().format(DAY_YEAR)} to ${dates.last().format(DAY_YEAR)}"
    val status = when (left) {
        0 -> "Finished"
        1 -> "1 bill left"
        else -> "$left bills left"
    }
    return detail to status
}

/** "8 Nov 2026": an EMI can run past the end of the year, so its dates show the year. */
internal val DAY_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)