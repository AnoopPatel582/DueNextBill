package com.anooppatel.cardtracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.anooppatel.cardtracker.ui.addcard.AddCardScreen
import com.anooppatel.cardtracker.ui.addentry.AddEntryScreen
import com.anooppatel.cardtracker.ui.home.HomeScreen
import com.anooppatel.cardtracker.ui.statement.StatementTotal
import com.anooppatel.cardtracker.ui.statement.StatementTotalScreen
import kotlinx.serialization.Serializable

// The app's screens, like routes in a web app. A screen that needs an id is a data class, like StatementTotal.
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
        composable<StatementTotal> {
            StatementTotalScreen(onDone = { nav.popBackStack<Home>(inclusive = false) })
        }
    }
}

private const val JUST_ADDED = "justAdded"