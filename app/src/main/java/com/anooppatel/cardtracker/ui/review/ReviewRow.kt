package com.anooppatel.cardtracker.ui.review

import com.anooppatel.cardtracker.data.ReviewItem
import com.anooppatel.cardtracker.data.ReviewKind
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.ui.DAY
import com.anooppatel.cardtracker.ui.addentry.label

/** What the main button on a waiting SMS does. */
sealed interface ReviewAction {
    val label: String

    /** Opens the statement total screen, filled in from the SMS. */
    data class SaveStatement(val cardId: Long) : ReviewAction {
        override val label = "Save this total"
    }

    /** Opens the EMI form, with the name and months from the SMS. */
    data class AddEmi(val cardId: Long) : ReviewAction {
        override val label = "Add the EMI"
    }

    /** Opens the add card form with the bank and last 4 filled in. */
    data class AddCard(val bank: String, val last4: String) : ReviewAction {
        override val label = "Add this card"
    }

    /** Opens the add entry form, with whatever the app could read. */
    data object AddEntry : ReviewAction {
        override val label = "Add it myself"
    }
}

/** One waiting SMS, already worded for the screen. */
data class ReviewRow(
    val id: Long,
    val title: String,
    val detail: String,
    /** "SBI Card · arrived 16 Oct": whose SMS it is and when it came. */
    val from: String,
    val sms: String,
    val action: ReviewAction,
)

fun reviewRow(item: ReviewItem): ReviewRow {
    val card = item.card
    val cardName = card?.let { it.nickname.ifBlank { it.bank } }
    val from = listOfNotNull(cardName ?: item.bank, "arrived ${item.receivedOn.format(DAY)}").joinToString(" · ")
    val (title, detail, action) = when (val kind = item.kind) {
        is ReviewKind.Statement -> Triple(
            "Statement total ${kind.total.formatInr()}",
            "Minimum ${kind.minimum.formatInr()} · due ${kind.dueDate.format(DAY)}. " +
                "Saving it makes your next bills count from the bank's own total.",
            ReviewAction.SaveStatement(checkNotNull(card).id),
        )
        is ReviewKind.Emi -> Triple(
            "${kind.amount.formatInr()} turned into ${kind.months} EMIs",
            "${kind.merchant} · ${kind.ratePercent.stripTrailingZeros().toPlainString()}% a year · " +
                "processing fee ${kind.processingFee.formatInr()}. Add the monthly amount from your statement.",
            ReviewAction.AddEmi(checkNotNull(card).id),
        )
        is ReviewKind.NewCard -> Triple(
            "A card you haven't added: ${kind.bank} •• ${kind.last4}",
            "Add it, and its spends from SMS are added too.",
            ReviewAction.AddCard(kind.bank, kind.last4),
        )
        is ReviewKind.Entry -> Triple(
            "${kind.type.label} of ${kind.amount.formatInr()} · ${kind.date.format(DAY)}",
            if (card == null) {
                "The SMS doesn't say which card, so choose it yourself."
            } else {
                "The SMS gives a day after it arrived, so check the date."
            },
            ReviewAction.AddEntry,
        )
        ReviewKind.Unknown -> Triple(
            "An SMS the app doesn't understand yet",
            "If it's a spend, payment or refund, add it yourself. Otherwise, dismiss it.",
            ReviewAction.AddEntry,
        )
    }
    return ReviewRow(item.id, title, detail, from, item.body, action)
}
