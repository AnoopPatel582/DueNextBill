package com.anooppatel.cardtracker.ui.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.data.CardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The route to this screen: which card. */
@Serializable
data class CardDetail(val cardId: Long)

@HiltViewModel
class CardDetailViewModel @Inject constructor(
    private val repository: CardRepository,
    clock: Clock,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val cardId = savedState.toRoute<CardDetail>().cardId

    /** Null while loading, and once the card is deleted. */
    val state: StateFlow<CardDetailUiState?> =
        combine(
            repository.observeOverview(cardId),
            repository.observeEntries(cardId),
            repository.observeEmis(cardId),
        ) { overview, entries, emis ->
            overview?.let { cardDetailUiState(it, entries, LocalDate.now(clock), emis) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** Set once the card is deleted, so the screen can close. */
    var deleted by mutableStateOf(false)
        private set

    private var deleting = false
    fun rename(nickname: String) {
        viewModelScope.launch { repository.renameCard(cardId, nickname) }
    }

    fun deleteCard() {
        if (deleting) return // a double tap must not try twice
        deleting = true
        viewModelScope.launch {
            repository.deleteCard(cardId)
            deleted = true
        }
    }
}