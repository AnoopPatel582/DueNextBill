package com.anooppatel.cardtracker.ui.review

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
@Config(qualifiers = "w393dp-h851dp")
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val statement = ReviewRow(
        id = 7,
        title = "Statement total ₹3,644.95",
        detail = "Minimum ₹190.00 · due 3 Nov.",
        from = "ICICI · arrived 16 Oct",
        sms = "ICICI Bank Credit Card XX2222 Statement is sent to you.",
        action = ReviewAction.SaveStatement(cardId = 2),
    )

    @Test
    fun `each SMS shows what the app read, the bank's own words, and what you can do`() {
        var acted: Pair<Long, ReviewAction>? = null
        var dismissed: Long? = null
        compose.setContent {
            DueNextBillTheme {
                ReviewScreen(listOf(statement), onBack = {}, onAction = { id, action -> acted = id to action }, onDismiss = { dismissed = it })
            }
        }

        listOf("Bank SMS to check", "ICICI · arrived 16 Oct", "Statement total ₹3,644.95", "ICICI Bank Credit Card XX2222 Statement is sent to you.")
            .forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("Save this total").performClick()
        compose.onNodeWithText("Dismiss").performClick()

        acted shouldBe (7L to ReviewAction.SaveStatement(cardId = 2))
        dismissed shouldBe 7L
    }

    @Test
    fun `with nothing waiting, it says the app handles the rest by itself`() {
        compose.setContent { DueNextBillTheme { ReviewScreen(emptyList(), onBack = {}) } }

        compose.onNodeWithText("Nothing to check", substring = true).assertIsDisplayed()
    }
}
