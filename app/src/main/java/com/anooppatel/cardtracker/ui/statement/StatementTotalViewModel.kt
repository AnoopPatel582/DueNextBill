package com.anooppatel.cardtracker.ui.statement

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.data.CardLedger
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.engine.StatementAnchor
import com.anooppatel.cardtracker.engine.parseInr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The route to this screen: which card's statement. Navigation puts [cardId] into the SavedStateHandle. */
@Serializable
data class StatementTotal(val cardId: Long)

/** Holds the statement form while you fill it in. Same pattern as AddEntryViewModel. */
@HiltViewModel
class StatementTotalViewModel @Inject constructor(
    private val repository: CardRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val cardId = savedState.toRoute<StatementTotal>().cardId

    /** Null while loading. */
    val ledger: StateFlow<CardLedger?> = repository.observeLedger(cardId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    var form by mutableStateOf(savedState[FORM] ?: StatementForm())
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var saved by mutableStateOf(false)
        private set

    val today: LocalDate get() = LocalDate.now(clock)

    private var showErrors = false
    private var saving = false

    fun edit(changed: StatementForm) {
        form = changed
        savedState[FORM] = changed
        if (showErrors) error = changed.error()
    }

    fun save() {
        val ledger = ledger.value ?: return
        if (saving) return // a double tap must not save twice
        showErrors = true
        error = form.error()
        val state = statementUiState(ledger, form, today)
        val date = state.date ?: return
        if (error != null) return

        saving = true
        val anchor = StatementAnchor(date, checkNotNull(parseInr(form.total)))
        val billedLater = state.spends.filter { it.ticked }.map { it.id }.toSet()
        viewModelScope.launch {
            repository.saveStatement(cardId, anchor, billedLater)
            saved = true
        }
    }
}

private const val FORM = "form"