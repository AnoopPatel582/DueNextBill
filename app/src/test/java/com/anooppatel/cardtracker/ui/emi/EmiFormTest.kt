package com.anooppatel.cardtracker.ui.emi

import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EmiPlan
import com.anooppatel.cardtracker.engine.Paise
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate

class EmiFormTest {

    private val sbi = BillingConfig(statementDay = 8, dueOffsetDays = 20)
    private fun day(month: Int, dayOfMonth: Int, year: Int = 2026) = LocalDate.of(year, month, dayOfMonth)
    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)

    private val phone = EmiForm("Phone", "238.52", "12", day(11, 8), differentFirst = true, firstMonth = "264.59")

    @Test
    fun `a filled-in form becomes the plan`() {
        phone.errors().shouldBeEmpty()
        phone.planOrNull(sbi, today = day(12, 20)) shouldBe EmiPlan(day(11, 8), 12, rs(238, 52), rs(264, 59))
    }

    @Test
    fun `each mistake is named`() {
        val errors = EmiForm(monthly = "", months = "0", differentFirst = true, firstMonth = "0").errors()

        errors[EmiField.MONTHLY] shouldBe "Enter the monthly amount, like 238.52"
        errors[EmiField.MONTHS] shouldBe "Enter 1 to 120 months"
        errors[EmiField.FIRST_MONTH] shouldBe "Enter an amount above ₹0"
        EmiForm(monthly = "0", months = "").errors()[EmiField.MONTHLY] shouldBe "Enter an amount above ₹0"
        EmiForm(monthly = "250", months = "").errors()[EmiField.MONTHS] shouldBe "Enter how many months, like 12"
        EmiForm(monthly = "250", months = "12", firstMonth = "").planOrNull(sbi, day(12, 20))!!.firstMonth.shouldBeNull()
    }

    @Test
    fun `a new EMI starts on the card's next statement, unless you pick another`() {
        EmiForm().firstBillOn(sbi, today = day(12, 20)) shouldBe day(1, 8, 2027)
        EmiForm().firstBillOn(sbi, today = day(12, 8)) shouldBe day(12, 8)
        phone.firstBillOn(sbi, today = day(12, 20)) shouldBe day(11, 8)
    }

    @Test
    fun `a saved EMI opens as you typed it`() {
        val saved = EmiPlanEntity(7, 1, "Phone", day(11, 8), 12, monthlyPaise = 23_852, firstMonthPaise = 26_459)

        saved.toForm() shouldBe phone
        saved.copy(monthlyPaise = 25_000, firstMonthPaise = null).toForm().monthly shouldBe "250"
    }

    @Test
    fun `the hint says which months the last statement total already has`() {
        val plan = EmiPlan(day(11, 8), 12, rs(238, 52))

        emiHint(plan, sbi, anchorDate = null) shouldBe "12 bills: 8 Nov 2026 to 8 Oct 2027."
        emiHint(plan, sbi, anchorDate = day(12, 8)) shouldBe
                "12 bills: 8 Nov 2026 to 8 Oct 2027. Your 8 Dec statement total already includes the first 2, " +
                "so it's added from the 8 Jan bill."
        emiHint(plan.copy(months = 2), sbi, anchorDate = day(12, 8)) shouldBe
                "2 bills: 8 Nov 2026 to 8 Dec 2026. Your 8 Dec statement total already includes all of them, so no bill changes."
        emiHint(plan.copy(firstBill = day(1, 8, 2027), months = 1), sbi, anchorDate = day(12, 8)) shouldBe "1 bill: 8 Jan 2027."
    }

    @Test
    fun `an EMI is listed with its cost and how many bills are left`() {
        val saved = EmiPlanEntity(7, 1, "", day(11, 8), 12, monthlyPaise = 23_852)

        saved.toRow(sbi, today = day(12, 20)) shouldBe EmiRow(7, "EMI", "₹238.52 a month · 8 Nov 2026 to 8 Oct 2027", "10 bills left")
        saved.toRow(sbi, today = day(9, 20, 2027)).status shouldBe "1 bill left"
        saved.toRow(sbi, today = day(10, 8, 2027)).status shouldBe "Finished"
    }
}