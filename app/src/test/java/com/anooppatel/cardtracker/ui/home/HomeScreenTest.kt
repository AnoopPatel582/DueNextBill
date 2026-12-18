package com.anooppatel.cardtracker.ui.home

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.anooppatel.cardtracker.ui.JustAdded
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import io.kotest.matchers.nulls.shouldBeNull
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

    @Test
    fun `after adding an entry it says so, and Undo takes it back`() {
        var undone: Long? = null
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(
                    state = HomeUiState("Sun, 13 Dec", banner = null, cards = listOf(paidTile)),
                    onAddCard = {},
                    justAdded = JustAdded(entryId = 7, message = "Spend of ₹450.00 added to SBI Card"),
                    onUndo = { undone = it },
                )
            }
        }

        compose.onNodeWithText("Spend of ₹450.00 added to SBI Card").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()

        undone shouldBe 7
    }

    @Test
    fun `with a card, the Add entry button opens the form, and says so to TalkBack`() {
        var opened = 0
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(HomeUiState("Sun, 13 Dec", null, listOf(paidTile)), onAddCard = {}, onAddEntry = { opened++ })
            }
        }

        // The merged tree is what TalkBack reads: the button itself must say what it does
        compose.onNodeWithText("Add entry").assertHasClickAction().performClick()

        opened shouldBe 1
    }

    private fun showWithSms(access: SmsAccess, onAllow: () -> Unit = {}) = compose.setContent {
        DueNextBillTheme {
            HomeScreen(HomeUiState("Fri, 18 Dec", null, listOf(paidTile)), onAddCard = {}, smsAccess = access, onAllowSms = onAllow)
        }
    }

    @Test
    fun `without SMS access it explains what it reads, and the button asks`() {
        var asked = 0
        showWithSms(SmsAccess.ASK) { asked++ }

        compose.onNodeWithText("Add spends from bank SMS").assertIsDisplayed()
        compose.onNodeWithText("It reads only those banks' SMS", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Allow SMS access").performClick()

        asked shouldBe 1
    }

    @Test
    fun `when Android won't ask again, the button leads to Settings`() {
        showWithSms(SmsAccess.BLOCKED)

        compose.onNodeWithText("SMS access is off", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open settings").assertIsDisplayed()
    }

    @Test
    fun `SMS the app wasn't sure about are counted, and open the list`() {
        var opened = 0
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(HomeUiState("Fri, 18 Dec", null, listOf(paidTile)), onAddCard = {}, reviewCount = 2, onOpenReview = { opened++ })
            }
        }

        compose.onNodeWithText("2 bank SMS to check").performClick()

        opened shouldBe 1
    }

    @Test
    fun `with nothing to check, there is no SMS card`() {
        show(HomeUiState("Fri, 18 Dec", null, listOf(paidTile)))

        compose.onNodeWithText("bank SMS to check", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a wrong phone clock is said first, with a way to fix it`() {
        var opened = 0
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(HomeUiState("Fri, 18 Dec", null, listOf(paidTile)), onAddCard = {}, clockLooksWrong = true, onOpenDateSettings = { opened++ })
            }
        }

        compose.onNodeWithText("Your phone's date or time looks wrong").assertIsDisplayed()
        compose.onNodeWithText("Open date settings").performClick()

        opened shouldBe 1
    }

    @Test
    fun `battery tips show the phone's own step, and Done closes them`() {
        var appInfo = 0
        var done = 0
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(
                    HomeUiState("Fri, 18 Dec", null, listOf(paidTile)),
                    onAddCard = {},
                    showBatteryTips = true,
                    autostartTip = autostartTip("iQOO"),
                    onOpenAppInfo = { appInfo++ },
                    onBatteryTipsDone = { done++ },
                )
            }
        }

        compose.onNodeWithText("Keep bank SMS arriving").assertIsDisplayed()
        compose.onNodeWithText("search Settings for \"Autostart\"", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open App info").performClick()
        compose.onNodeWithText("Done").performClick()

        appInfo shouldBe 1
        done shouldBe 1
    }

    @Test
    fun `only phones known to stop apps get an extra step`() {
        autostartTip("vivo") shouldBe autostartTip("iQOO")
        autostartTip("Google").shouldBeNull()
    }

    @Test
    fun `with SMS access there is nothing to ask`() {
        showWithSms(SmsAccess.ALLOWED)

        compose.onNodeWithText("Add spends from bank SMS").assertDoesNotExist()
    }

    @Test
    fun `the statement button opens the statement screen for that card`() {
        var opened: Long? = null
        val tile = paidTile.copy(id = 7, statementAction = "Add the 8 Dec statement total")
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(HomeUiState("Fri, 11 Dec", null, listOf(tile)), onAddCard = {}, onAddStatement = { opened = it })
            }
        }

        compose.onNodeWithText("Add the 8 Dec statement total").performClick()

        opened shouldBe 7
    }

    @Test
    fun `tapping a card opens its detail`() {
        var opened: Long? = null
        compose.setContent {
            DueNextBillTheme {
                HomeScreen(HomeUiState("Sun, 13 Dec", null, listOf(paidTile.copy(id = 4))), onAddCard = {}, onOpenCard = { opened = it })
            }
        }

        compose.onNodeWithText("SBI Card").performClick()

        opened shouldBe 4
    }


    private val paidTile = CardTile(
        id = 1,
        bank = "SBI",
        name = "SBI Card",
        last4 = "1111",
        chip = Chip("Paid", Tone.GOOD),
        lastBill = null,
        nextBill = BillFigure("Next bill so far", "₹0.00", "Statement · Due", "8 Jan · 28 Jan"),
        notes = emptyList(),
    )
}
