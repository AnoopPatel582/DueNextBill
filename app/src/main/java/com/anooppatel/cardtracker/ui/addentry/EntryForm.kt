package com.anooppatel.cardtracker.ui.addentry

import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.cycleFor
import com.anooppatel.cardtracker.engine.lastBilledCycle
import com.anooppatel.cardtracker.engine.parseInr
import com.anooppatel.cardtracker.engine.spendsThatMayMove
import com.anooppatel.cardtracker.ui.DAY
import java.io.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The kinds of entry, most common first: the order of the buttons. */
val entryTypes = listOf(EntryType.SPEND, EntryType.PAYMENT, EntryType.CREDIT, EntryType.FEE)

/** The words for each kind of entry. */
val EntryType.label: String
    get() = when (this) {
        EntryType.SPEND -> "Spend"
        EntryType.PAYMENT -> "Payment"
        EntryType.CREDIT -> "Refund"
        EntryType.FEE -> "Fee"
    }

/** A card you can put the entry on. [earliestDate] is the day after its last entered statement. */
data class CardOption(val id: Long, val label: String, val name: String, val config: BillingConfig, val earliestDate: LocalDate?)

fun CardOverview.toOption() = CardOption(
    id = card.id,
    label = "${card.bank} •• ${card.last4}",
    name = card.nickname.ifBlank { card.bank },
    config = card.billingConfig(),
    earliestDate = anchorDate?.plusDays(1),
)

enum class EntryField { CARD, AMOUNT, DATE }

/**
 * What is typed in the form. [date] null means today, so a form left open past midnight still means today.
 * Serializable, so Android can keep it while you are in another app.
 */
data class EntryForm(
    val type: EntryType = EntryType.SPEND,
    val amount: String = "",
    val cardId: Long? = null,
    val date: LocalDate? = null,
    val note: String = "",
    /** The bank turned this spend into monthly EMIs. Only used while [type] is a spend. */
    val turnedIntoEmi: Boolean = false,
) : Serializable {

    /** Whether the switch is on and means something: only a spend can be turned into EMIs. */
    val isEmi: Boolean get() = turnedIntoEmi && type == EntryType.SPEND

    fun dateOn(today: LocalDate): LocalDate = date ?: today

    /** The chosen card. With only one card, that one, without asking. */
    fun card(cards: List<CardOption>): CardOption? =
        cards.firstOrNull { it.id == cardId } ?: cards.singleOrNull()

    fun errors(cards: List<CardOption>, today: LocalDate): Map<EntryField, String> = buildMap {
        val card = card(cards)
        if (card == null) put(EntryField.CARD, "Choose a card")
        val amount = parseInr(amount)
        when {
            amount == null -> put(EntryField.AMOUNT, "Enter an amount, like 450")
            amount == Paise.ZERO -> put(EntryField.AMOUNT, "Enter an amount above ₹0")
        }
        val day = dateOn(today)
        val earliest = card?.earliestDate
        when {
            day.isAfter(today) -> put(EntryField.DATE, "That day hasn't come yet")
            earliest != null && day.isBefore(earliest) -> put(
                EntryField.DATE,
                "Your ${earliest.minusDays(1).format(DAY)} statement total already includes this day. " +
                    "Pick a later day.",
            )
        }
    }

    /** Only when [errors] is empty. */
    fun toEntry(today: LocalDate): LedgerEntry =
        LedgerEntry(type, checkNotNull(parseInr(amount)) { "the form still has errors" }, dateOn(today), convertedToEmi = isEmi)
}

/** Which bill an entry lands on, said before you save it. [mayMove] asks for the calm amber look. */
data class BillHint(val title: String, val detail: String? = null, val mayMove: Boolean = false)

fun billHint(type: EntryType, date: LocalDate, config: BillingConfig, turnedIntoEmi: Boolean = false): BillHint {
    if (turnedIntoEmi && type == EntryType.SPEND) {
        return BillHint(
            title = "Not added to your bill as one amount.",
            detail = "The bank bills it in monthly EMIs instead. Add the EMI from the card's page, if you haven't yet.",
        )
    }
    val cycle = cycleFor(date, config)
    val bill = "${cycle.statementDate.format(DAY)} bill, due ${cycle.dueDate.format(DAY)}"
    return when (type) {
        EntryType.SPEND -> {
            val mayMove = spendsThatMayMove(cycle, listOf(LedgerEntry(type, Paise(1), date))).isNotEmpty()
            if (!mayMove) {
                BillHint("Goes on your $bill.")
            } else {
                val next = cycleFor(cycle.statementDate.plusDays(1), config).statementDate.format(DAY)
                BillHint(
                    title = "Goes on your $bill.",
                    detail = "It's close to the statement date, so if the merchant settles late it may move to the $next bill.",
                    mayMove = true,
                )
            }
        }
        EntryType.FEE -> BillHint("Goes on your $bill.")
        EntryType.CREDIT -> BillHint("Lowers your $bill.")
        EntryType.PAYMENT -> {
            // A payment counts towards the latest bill already made on that day
            val paid = lastBilledCycle(date.plusDays(1), config)
            BillHint("Pays your ${paid.statementDate.format(DAY)} bill, due ${paid.dueDate.format(DAY)}.")
        }
    }
}

/** "Today, 13 Dec", "Yesterday, 12 Dec" or "Thu, 10 Dec". */
fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today, ${day.format(DAY)}"
    today.minusDays(1) -> "Yesterday, ${day.format(DAY)}"
    else -> day.format(WEEKDAY_DAY)
}

private val WEEKDAY_DAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
