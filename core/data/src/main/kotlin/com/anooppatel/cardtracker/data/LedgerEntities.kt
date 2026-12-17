package com.anooppatel.cardtracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.anooppatel.cardtracker.engine.EmiInstallment
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import java.time.LocalDate

// Every row below belongs to one card. Deleting the card deletes its rows too (CASCADE).
// Money is stored as whole paise in a Long column, exactly like Paise itself.

/** One money movement on a card. See [LedgerEntry]. */
@Entity(
    tableName = "ledger_entries",
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["card_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("card_id")],
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "card_id") val cardId: Long,
    val type: EntryType,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    val date: LocalDate,
    @ColumnInfo(name = "converted_to_emi") val convertedToEmi: Boolean = false,
    /** Merchant or a note, for you to recognise the entry. The engine ignores it. */
    val description: String = "",
    /** Set when the bank billed it on a later statement than [date] says. See [LedgerEntry.postedDate]. */
    @ColumnInfo(name = "posted_date") val postedDate: LocalDate? = null,
) {
    fun toEngine(): LedgerEntry = LedgerEntry(type, Paise(amountPaise), date, convertedToEmi, postedDate)
}

/** One EMI line from the bank's schedule. See [EmiInstallment]. */
@Entity(
    tableName = "emi_installments",
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["card_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("card_id")],
)
data class EmiInstallmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "card_id") val cardId: Long,
    @ColumnInfo(name = "bill_date") val billDate: LocalDate,
    @ColumnInfo(name = "principal_paise") val principalPaise: Long,
    @ColumnInfo(name = "interest_paise") val interestPaise: Long,
    @ColumnInfo(name = "tax_paise") val taxPaise: Long,
) {
    fun toEngine(): EmiInstallment =
        EmiInstallment(billDate, Paise(principalPaise), Paise(interestPaise), Paise(taxPaise))
}
/**
 * An EMI you entered: the same amount every month for [months] statements from [firstBill]. See [EmiPlan].
 * Its monthly lines aren't stored: they are worked out from this row whenever the bills are counted.
 */
@Entity(
    tableName = "emi_plans",
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["card_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("card_id")],
)
data class EmiPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "card_id") val cardId: Long,
    /** What it's for, like "Phone", for you to recognise it. The engine ignores it. */
    val name: String = "",
    @ColumnInfo(name = "first_bill") val firstBill: LocalDate,
    val months: Int,
    @ColumnInfo(name = "monthly_paise") val monthlyPaise: Long,
    /** Set when the first EMI was a different amount. */
    @ColumnInfo(name = "first_month_paise") val firstMonthPaise: Long? = null,
) {
    fun toEngine(): EmiPlan = EmiPlan(firstBill, months, Paise(monthlyPaise), firstMonthPaise?.let(::Paise))
}

/**
 * An official statement total. See [StatementAnchor].
 * The key is (card, statement date): a card has at most one total per statement, and saving it again replaces it.
 */
@Entity(
    tableName = "statement_anchors",
    primaryKeys = ["card_id", "statement_date"],
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["card_id"], onDelete = ForeignKey.CASCADE)],
)
data class StatementAnchorEntity(
    @ColumnInfo(name = "card_id") val cardId: Long,
    @ColumnInfo(name = "statement_date") val statementDate: LocalDate,
    @ColumnInfo(name = "total_due_paise") val totalDuePaise: Long,
) {
    fun toEngine(): StatementAnchor = StatementAnchor(statementDate, Paise(totalDuePaise))
}

fun LedgerEntry.toEntity(cardId: Long, description: String = ""): LedgerEntryEntity =
    LedgerEntryEntity(
        cardId = cardId,
        type = type,
        amountPaise = amount.value,
        date = date,
        convertedToEmi = convertedToEmi,
        description = description,
        postedDate = postedDate,
    )

fun EmiInstallment.toEntity(cardId: Long): EmiInstallmentEntity =
    EmiInstallmentEntity(
        cardId = cardId,
        billDate = billDate,
        principalPaise = principal.value,
        interestPaise = interest.value,
        taxPaise = tax.value,
    )

fun EmiPlan.toEntity(cardId: Long, name: String = ""): EmiPlanEntity =
    EmiPlanEntity(
        cardId = cardId,
        name = name,
        firstBill = firstBill,
        months = months,
        monthlyPaise = monthly.value,
        firstMonthPaise = firstMonth?.value,
    )


fun StatementAnchor.toEntity(cardId: Long): StatementAnchorEntity =
    StatementAnchorEntity(cardId = cardId, statementDate = statementDate, totalDuePaise = totalDue.value)