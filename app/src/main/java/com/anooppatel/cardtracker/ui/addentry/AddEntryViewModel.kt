package com.anooppatel.cardtracker.ui.addentry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.ui.JustAdded
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** Holds the entry form while you fill it in. Same pattern as AddCardViewModel. */
@HiltViewModel
class AddEntryViewModel @Inject constructor(
    private val repository: CardRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** Null while loading. */
    val cards: StateFlow<List<CardOption>?> = repository.observeAllOverviews()
        .map { overviews -> overviews.map { it.toOption() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    var form by mutableStateOf(savedState[FORM] ?: EntryForm())
        private set

    var errors by mutableStateOf(emptyMap<EntryField, String>())
        private set

    /** Set once the entry is saved: what Home should say about it. */
    var saved by mutableStateOf<JustAdded?>(null)
        private set

    val today: LocalDate get() = LocalDate.now(clock)

    private var showErrors = false
    private var saving = false

    fun edit(changed: EntryForm) {
        form = changed
        savedState[FORM] = changed
        if (showErrors) errors = changed.errors(cards.value.orEmpty(), today)
    }

    fun save() {
        val cards = cards.value ?: return
        if (saving) return // a double tap must not add the entry twice
        showErrors = true
        errors = form.errors(cards, today)
        if (errors.isNotEmpty()) return

        saving = true
        val toSave = form
        val card = checkNotNull(toSave.card(cards))
        val entry = toSave.toEntry(today)
        viewModelScope.launch {
            val id = repository.addEntry(card.id, entry, description = toSave.note.trim())
            saved = JustAdded(id, "${entry.type.label} of ${entry.amount.formatInr()} added to ${card.name}")
        }
    }
}

private const val FORM = "form"
