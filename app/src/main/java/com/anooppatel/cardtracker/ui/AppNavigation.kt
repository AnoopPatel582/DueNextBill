package com.anooppatel.cardtracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.ui.addcard.AddCard
import com.anooppatel.cardtracker.ui.addcard.AddCardScreen
import com.anooppatel.cardtracker.ui.addentry.AddEntry
import com.anooppatel.cardtracker.ui.addentry.AddEntryScreen
import com.anooppatel.cardtracker.ui.addentry.EditEntry
import com.anooppatel.cardtracker.ui.detail.CardDetail
import com.anooppatel.cardtracker.ui.detail.CardDetailScreen
import com.anooppatel.cardtracker.ui.emi.AddEmi
import com.anooppatel.cardtracker.ui.emi.EditEmi
import com.anooppatel.cardtracker.ui.emi.EmiScreen
import com.anooppatel.cardtracker.ui.home.HomeScreen
import com.anooppatel.cardtracker.ui.review.ReviewAction
import com.anooppatel.cardtracker.ui.review.ReviewScreen
import com.anooppatel.cardtracker.ui.review.ReviewSms
import com.anooppatel.cardtracker.ui.statement.StatementTotal
import com.anooppatel.cardtracker.ui.statement.StatementTotalScreen
import kotlinx.serialization.Serializable

// The app's screens, like routes in a web app. A screen that needs an id is a data class, like CardDetail.
@Serializable
private data object Home

/** Which screen leads where. The screens only say "add card" or "done"; they don't know about each other. */
@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Home) {
        composable<Home> { entry ->
            // A form hands its result back by leaving it here, in Home's own saved state
            val results = entry.savedStateHandle
            val justAdded by results.getStateFlow<JustAdded?>(JUST_ADDED, null).collectAsStateWithLifecycle()
            HomeScreen(
                // launchSingleTop: a quick double tap opens a form once, not twice
                onAddCard = { nav.navigate(AddCard()) { launchSingleTop = true } },
                onAddEntry = { nav.navigate(AddEntry()) { launchSingleTop = true } },
                onOpenReview = { nav.navigate(ReviewSms) { launchSingleTop = true } },
                onAddStatement = { cardId -> nav.navigate(StatementTotal(cardId)) { launchSingleTop = true } },
                onOpenCard = { cardId -> nav.navigate(CardDetail(cardId)) { launchSingleTop = true } },
                justAdded = justAdded,
                onJustAddedShown = { results[JUST_ADDED] = null },
            )
        }
        composable<AddCard> { entry ->
            val fromSms = entry.toRoute<AddCard>().last4 != null
            AddCardScreen(onDone = {
                // From the SMS list, back to it. Otherwise "back to Home", not "back one step": safe even if called twice.
                if (fromSms) nav.leave<AddCard>() else nav.popBackStack<Home>(inclusive = false)
            })
        }
        composable<AddEntry> { entry ->
            val fromSms = entry.toRoute<AddEntry>().smsId != null
            AddEntryScreen(onDone = { added ->
                if (fromSms) {
                    nav.leave<AddEntry>()
                } else {
                    if (added != null) nav.getBackStackEntry<Home>().savedStateHandle[JUST_ADDED] = added
                    nav.popBackStack<Home>(inclusive = false)
                }
            })
        }
        composable<ReviewSms> {
            ReviewScreen(
                onBack = { nav.leave<ReviewSms>() },
                // Each SMS opens the form that deals with it, filled in from the SMS. Saving it takes the SMS off the list.
                onAction = { smsId, action ->
                    when (action) {
                        is ReviewAction.SaveStatement -> nav.navigate(StatementTotal(action.cardId, smsId)) { launchSingleTop = true }
                        is ReviewAction.AddEmi -> nav.navigate(AddEmi(action.cardId, smsId)) { launchSingleTop = true }
                        is ReviewAction.AddCard -> nav.navigate(AddCard(action.bank, action.last4)) { launchSingleTop = true }
                        ReviewAction.AddEntry -> nav.navigate(AddEntry(smsId)) { launchSingleTop = true }
                    }
                },
            )
        }
        composable<CardDetail> {
            CardDetailScreen(
                onBack = { nav.popBackStack<Home>(inclusive = false) },
                onAddStatement = { cardId -> nav.navigate(StatementTotal(cardId)) { launchSingleTop = true } },
                onEditEntry = { entryId -> nav.navigate(EditEntry(entryId)) { launchSingleTop = true } },
                onAddEmi = { cardId -> nav.navigate(AddEmi(cardId)) { launchSingleTop = true } },
                onEditEmi = { emiId -> nav.navigate(EditEmi(emiId)) { launchSingleTop = true } },
            )
        }
        composable<AddEmi> {
            EmiScreen(onDone = { nav.leave<AddEmi>() })
        }
        composable<EditEmi> {
            EmiScreen(onDone = { nav.leave<EditEmi>() })
        }
        composable<EditEntry> {
            AddEntryScreen(onDone = { nav.leave<EditEntry>() })
        }
        composable<StatementTotal> {
            // Back to where you came from: Home or the card's detail
            StatementTotalScreen(onDone = { nav.leave<StatementTotal>() })
        }
    }
}

/** Goes back one screen, but only from [T]: if it's called twice, the second time does nothing. */
private inline fun <reified T : Any> NavController.leave() {
    if (currentBackStackEntry?.destination?.hasRoute<T>() == true) popBackStack()
}

private const val JUST_ADDED = "justAdded"