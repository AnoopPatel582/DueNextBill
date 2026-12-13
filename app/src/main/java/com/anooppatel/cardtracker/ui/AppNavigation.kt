package com.anooppatel.cardtracker.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.anooppatel.cardtracker.ui.addcard.AddCardScreen
import com.anooppatel.cardtracker.ui.home.HomeScreen
import kotlinx.serialization.Serializable

// The app's screens, like routes in a web app. A screen that needs an id later becomes a data class.
@Serializable
private data object Home

@Serializable
private data object AddCard

/** Which screen leads where. The screens only say "add card" or "done"; they don't know about each other. */
@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Home) {
        composable<Home> {
            // launchSingleTop: a quick double tap opens the form once, not twice
            HomeScreen(onAddCard = { nav.navigate(AddCard) { launchSingleTop = true } })
        }
        composable<AddCard> {
            // "Back to Home", not "back one step": safe even if it is called twice
            AddCardScreen(onDone = { nav.popBackStack<Home>(inclusive = false) })
        }
    }
}
