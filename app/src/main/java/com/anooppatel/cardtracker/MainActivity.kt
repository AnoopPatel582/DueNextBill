package com.anooppatel.cardtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** @AndroidEntryPoint lets Hilt hand ViewModels (and through them, the repository) to this screen. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DueNextBillTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    WiringCheck(Modifier.padding(innerPadding))
                }
            }
        }
    }
}

// Temporary, until the real home screen in the next piece: proves the chain
// Activity → ViewModel → repository → encrypted database works on the phone.

@HiltViewModel
class WiringCheckViewModel @Inject constructor(repository: CardRepository) : ViewModel() {
    val cards: StateFlow<List<CardOverview>?> = repository.observeAllOverviews()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)
}

@Composable
private fun WiringCheck(modifier: Modifier = Modifier, viewModel: WiringCheckViewModel = hiltViewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()

    Column(modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("DueNextBill", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = when (val list = cards) {
                null -> "Opening your encrypted database…"
                else -> "Encrypted database ready · ${list.size} cards"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}