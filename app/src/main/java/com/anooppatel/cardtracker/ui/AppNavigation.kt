package com.anooppatel.cardtracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.anooppatel.cardtracker.ui.addcard.AddCardScreen
import com.anooppatel.cardtracker.ui.addentry.AddEntryScreen
import com.anooppatel.cardtracker.ui.addentry.EditEntry
import com.anooppatel.cardtracker.ui.detail.CardDetail
import com.anooppatel.cardtracker.ui.detail.CardDetailScreen
import com.anooppatel.cardtracker.ui.emi.AddEmi
import com.anooppatel.cardtracker.ui.emi.EditEmi
import com.anooppatel.cardtracker.ui.emi.EmiScreen
import com.anooppatel.cardtracker.ui.home.HomeScreen
import com.anooppatel.cardtracker.ui.statement.StatementTotal
import com.anooppatel.cardtracker.ui.statement.StatementTotalScreen
import kotlinx.serialization.Serializable

// The app's screens, like routes in a web app. A screen that needs an id is a data class, like CardDetail.
@Serializable
private data object Home

@Serializable
private data object AddCard

@Serializable
private data object AddEntry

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
                onAddCard = { nav.navigate(AddCard) { launchSingleTop = true } },
                onAddEntry = { nav.navigate(AddEntry) { launchSingleTop = true } },
                onAddStatement = { cardId -> nav.navigate(StatementTotal(cardId)) { launchSingleTop = true } },
                onOpenCard = { cardId -> nav.navigate(CardDetail(cardId)) { launchSingleTop = true } },
                justAdded = justAdded,
                onJustAddedShown = { results[JUST_ADDED] = null },
            )
        }
        composable<AddCard> {
            // "Back to Home", not "back one step": safe even if it is called twice
            AddCardScreen(onDone = { nav.popBackStack<Home>(inclusive = false) })
        }
        composable<AddEntry> {
            AddEntryScreen(onDone = { added ->
                if (added != null) nav.getBackStackEntry<Home>().savedStateHandle[JUST_ADDED] = added
                nav.popBackStack<Home>(inclusive = false)
            })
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