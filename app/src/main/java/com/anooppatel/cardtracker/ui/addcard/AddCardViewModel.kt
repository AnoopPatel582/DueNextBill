package com.anooppatel.cardtracker.ui.addcard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anooppatel.cardtracker.data.CardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * Holds the form while you fill it in. Compose state rather than a StateFlow: a text field needs each
 * keystroke back at once, or fast typing can lose letters.
 *
 * [savedState] survives Android closing the app in the background, which can happen while you look up
 * the total in your bank's SMS.
 */
@HiltViewModel
class AddCardViewModel @Inject constructor(
    private val repository: CardRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    var form by mutableStateOf(savedState[FORM] ?: AddCardForm())
        private set

    /** Empty until the first tap on Save, so the form doesn't complain before you've typed anything. */
    var errors by mutableStateOf(emptyMap<Field, String>())
        private set

    var saved by mutableStateOf(false)
        private set

    val today: LocalDate get() = LocalDate.now(clock)

    private var showErrors = false
    private var saving = false

    fun edit(changed: AddCardForm) {
        form = changed
        savedState[FORM] = changed
        if (showErrors) errors = changed.errors()
    }

    fun save() {
        if (saving) return // a double tap must not add the card twice
        showErrors = true
        errors = form.errors()
        if (errors.isNotEmpty()) return

        saving = true
        val toSave = form
        viewModelScope.launch {
            if (repository.hasCard(toSave.bankName, toSave.last4)) {
                errors = mapOf(Field.LAST4 to "You've already added this card")
                saving = false
            } else {
                repository.addCard(toSave.toCard(), toSave.toStatement(today))
                saved = true
            }
        }
    }
}

private const val FORM = "form"
