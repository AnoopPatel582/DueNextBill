package com.anooppatel.cardtracker.ui.addcard

import com.anooppatel.cardtracker.data.CardEntity
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

class AddCardFormTest {

    private val today = LocalDate.of(2026, 11, 13)
    private val filled =
        AddCardForm(BankChoice.SBI, last4 = "1111", statementDay = "8", dueDays = "20", total = "2,957.00")

    @Test
    fun `an empty form asks for every field`() {
        AddCardForm().errors().keys shouldBe Field.entries.toSet()
    }

    @Test
    fun `a filled form becomes a card and its last statement`() {
        filled.errors() shouldBe emptyMap()

        filled.toCard() shouldBe
            CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI Card", statementDay = 8, dueOffsetDays = 20)
        filled.toStatement(today) shouldBe StatementAnchor(LocalDate.of(2026, 11, 8), Paise.ofRupees(2957))
    }

    @Test
    fun `dates that can't exist are caught`() {
        filled.copy(statementDay = "0").errors().keys shouldBe setOf(Field.STATEMENT_DAY)
        filled.copy(statementDay = "32").errors().keys shouldBe setOf(Field.STATEMENT_DAY)
        filled.copy(dueDays = "0").errors().keys shouldBe setOf(Field.DUE_DAYS)
        filled.copy(dueDays = "61").errors().keys shouldBe setOf(Field.DUE_DAYS)
        filled.copy(dueDays = "0").lastBill(today).shouldBeNull()
    }

    @Test
    fun `another bank needs a name`() {
        val other = filled.copy(bank = BankChoice.OTHER, otherBank = "  ")

        other.errors().keys shouldBe setOf(Field.BANK)
        other.copy(otherBank = " HDFC ").toCard().bank shouldBe "HDFC"
    }

    @Test
    fun `fields keep only what belongs in them`() {
        "1111-2222".digits(4) shouldBe "1111"
        "८a8".digits(2) shouldBe "8" // only the digits 0 to 9, not those of other scripts
        "₹ 2,957.20/-".amount() shouldBe "2,957.20"
    }
}
