package com.anooppatel.cardtracker.ui.addcard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.SmsImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The route to this screen. [bank] and [last4] fill the form in, for a card a bank SMS was about. */
@Serializable
data class AddCard(val bank: String? = null, val last4: String? = null)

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
    private val smsImporter: SmsImporter,
) : ViewModel() {

    var form by mutableStateOf(savedState[FORM] ?: prefilled())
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
                // SMS about this card waited for it: now they can be saved like any other
                smsImporter.reconsider()
                saved = true
            }
        }
    }

    /** From a bank SMS: its bank and last 4, and that bank's usual due days. */
    private fun prefilled(): AddCardForm {
        if (!savedState.contains(LAST4)) return AddCardForm()
        val route = savedState.toRoute<AddCard>()
        if (route.last4 == null) return AddCardForm()
        val bank = BankChoice.entries.firstOrNull { it != BankChoice.OTHER && it.label.equals(route.bank, ignoreCase = true) }
        return AddCardForm(
            bank = bank ?: BankChoice.OTHER,
            otherBank = if (bank == null) route.bank.orEmpty() else "",
            last4 = route.last4.orEmpty(),
            dueDays = bank?.usualDueDays?.toString().orEmpty(),
        )
    }
}

private const val FORM = "form"
private const val LAST4 = "last4"
