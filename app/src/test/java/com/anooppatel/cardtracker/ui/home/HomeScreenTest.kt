package com.anooppatel.cardtracker.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp") // a normal phone; Robolectric's default screen is tiny
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var addCardTaps = 0

    private fun show(state: HomeUiState?) = compose.setContent { DueNextBillTheme { HomeScreen(state, onAddCard = { addCardTaps++ }) } }

    @Test
    fun `shows nothing while the database is opening`() {
        show(null)

        compose.onNodeWithText("Your cards").assertDoesNotExist()
    }

    @Test
    fun `without cards it welcomes you and offers to add one`() {
        show(HomeUiState("Sun, 25 Oct", banner = null, cards = emptyList()))

        compose.onNodeWithText("Know every card bill before it arrives").assertIsDisplayed()
        compose.onNodeWithText("Add your first card").performClick()
        addCardTaps shouldBe 1
    }

    @Test
    fun `an unpaid card shows its bill, its next bill and its notes`() {
        show(
            HomeUiState(
                today = "Sun, 25 Oct",
                banner = Banner("Left to pay", "₹3,595.00", "SBI Card, due 28 Oct · 3 days left"),
                cards = listOf(
                    CardTile(
                        id = 1,
                        bank = "SBI",
                        name = "SBI Card",
                        last4 = "1111",
                        chip = Chip("Due in 3 days", Tone.ATTENTION),
                        lastBill = BillFigure("Left to pay", "₹3,595.00", "8 Oct bill", "Due 28 Oct"),
                        nextBill = BillFigure("Next bill so far", "₹4,045.00", "Statement · Due", "8 Nov · 28 Nov"),
                        notes = listOf("Next bill includes ₹3,595.00 still unpaid."),
                    ),
                ),
            ),
        )

        listOf(
            "SBI Card, due 28 Oct · 3 days left",
            "•• 1111",
            "Due in 3 days",
            "Due 28 Oct",
            "₹4,045.00",
            "Next bill includes ₹3,595.00 still unpaid.",
            "Add another card",
        ).forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }
}