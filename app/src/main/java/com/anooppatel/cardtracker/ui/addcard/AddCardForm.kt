package com.anooppatel.cardtracker.ui.addcard

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.Cycle
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.lastBilledCycle
import com.anooppatel.cardtracker.engine.parseInr
import java.io.Serializable
import java.time.LocalDate

/** The banks with a button, and how many days after the statement their bill is usually due. */
enum class BankChoice(val label: String, val usualDueDays: Int?) {
    SBI("SBI", 20),
    ICICI("ICICI", 18),
    OTHER("Other", null),
}

enum class Field { BANK, LAST4, STATEMENT_DAY, DUE_DAYS, TOTAL }

/**
 * Exactly what is typed in the form, as text. Text can be half finished ("2,95"), so it only becomes
 * a card in [toCard], once [errors] is empty. Serializable, so Android can keep it while you are in another app.
 */
data class AddCardForm(
    val bank: BankChoice? = null,
    val otherBank: String = "",
    val last4: String = "",
    val statementDay: String = "",
    val dueDays: String = "",
    val total: String = "",
) : Serializable {

    val bankName: String
        get() = if (bank == BankChoice.OTHER) otherBank.trim() else bank?.label.orEmpty()

    /** Null until both billing dates make sense. */
    private val config: BillingConfig?
        get() {
            val day = statementDay.toIntOrNull()?.takeIf { it in STATEMENT_DAYS } ?: return null
            val offset = dueDays.toIntOrNull()?.takeIf { it in DUE_OFFSETS } ?: return null
            return BillingConfig(day, offset)
        }

    /** The bill that [total] is for, or null until the billing dates are filled in. */
    fun lastBill(today: LocalDate): Cycle? = config?.let { lastBilledCycle(today, it) }

    /** What to fix, per field. Empty when the form can be saved. */
    fun errors(): Map<Field, String> = buildMap {
        if (bank == null) put(Field.BANK, "Choose your bank")
        if (bank == BankChoice.OTHER && bankName.isEmpty()) put(Field.BANK, "Enter the bank's name")
        if (last4.length != 4) put(Field.LAST4, "Enter the last 4 digits")
        if (statementDay.toIntOrNull() !in STATEMENT_DAYS) put(Field.STATEMENT_DAY, "Enter a day from 1 to 31")
        if (dueDays.toIntOrNull() !in DUE_OFFSETS) put(Field.DUE_DAYS, "Enter 1 to 60 days")
        if (parseInr(total) == null) put(Field.TOTAL, "Enter an amount, like 2957.20")
    }

    // Call the next two only when errors() is empty

    fun toCard(): CardEntity {
        val billing = checkNotNull(config) { "the form still has errors" }
        return CardEntity(
            bank = bankName,
            last4 = last4,
            nickname = "$bankName Card",
            statementDay = billing.statementDay,
            dueOffsetDays = billing.dueOffsetDays,
        )
    }

    fun toStatement(today: LocalDate): StatementAnchor = StatementAnchor(
        statementDate = checkNotNull(lastBill(today)) { "the form still has errors" }.statementDate,
        totalDue = checkNotNull(parseInr(total)) { "the form still has errors" },
    )
}

private val STATEMENT_DAYS = 1..31
private val DUE_OFFSETS = 1..60

// A phone keyboard can paste or suggest anything, so each field keeps only what belongs in it.
internal fun String.digits(max: Int): String = filter { it in '0'..'9' }.take(max)
internal fun String.amount(): String = filter { it in '0'..'9' || it == '.' || it == ',' }.take(15)
