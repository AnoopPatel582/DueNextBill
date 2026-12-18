package com.anooppatel.cardtracker.ui.addentry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.LedgerEntryEntity
import com.anooppatel.cardtracker.data.ReviewItem
import com.anooppatel.cardtracker.data.ReviewKind
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.formatInr
import com.anooppatel.cardtracker.ui.JustAdded
import com.anooppatel.cardtracker.ui.typed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The route for adding an entry. [smsId] is the bank SMS it is for, when you add one the app couldn't. */
@Serializable
data class AddEntry(val smsId: Long? = null)

/** The route for changing an entry you added. It opens the same screen as adding one. */
@Serializable
data class EditEntry(val entryId: Long)

/** Holds the entry form while you fill it in. Same pattern as AddCardViewModel. */
@HiltViewModel
class AddEntryViewModel @Inject constructor(
    private val repository: CardRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
    private val review: SmsReview,
) : ViewModel() {

    /** The bank SMS this entry is for, if any. Saving the entry takes it off the review list. */
    val smsId: Long? = if (savedState.contains(SMS_ID)) savedState.toRoute<AddEntry>().smsId else null

    /** The entry being changed, when the screen was opened as [EditEntry]. Null when adding one. */
    private val entryId: Long? = if (savedState.contains(ENTRY_ID)) savedState.toRoute<EditEntry>().entryId else null

    val isEditing: Boolean get() = entryId != null

    /** The entry as it is saved, once loaded. */
    private val original = MutableStateFlow<LedgerEntryEntity?>(null)

    /** Null while loading. When changing an entry, only its own card: an entry stays on its card. */
    val cards: StateFlow<List<CardOption>?> = combine(repository.observeAllOverviews(), original) { overviews, entry ->
        when {
            entryId == null -> overviews.map { it.toOption() }
            entry == null -> null
            else -> overviews.filter { it.card.id == entry.cardId }.map { it.toOption().allowing(entry) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    var form by mutableStateOf(savedState[FORM] ?: EntryForm())
        private set

    var errors by mutableStateOf(emptyMap<EntryField, String>())
        private set

    /** Set once the entry is saved or deleted: what Home should say about it. */
    var saved by mutableStateOf<JustAdded?>(null)
        private set

    val today: LocalDate get() = LocalDate.now(clock)

    private var showErrors = false
    private var saving = false

    init {
        if (smsId != null && !savedState.contains(FORM)) {
            viewModelScope.launch { review.item(smsId)?.let { form = it.toForm() } }
        }
        if (entryId != null) {
            viewModelScope.launch {
                val entry = repository.entry(entryId)
                if (entry == null) {
                    saved = JustAdded(entryId, "That entry was already deleted") // nothing to change: close
                    return@launch
                }
                // Typing survives Android closing the app in the background; only a fresh screen starts from the entry
                if (!savedState.contains(FORM)) form = entry.toForm()
                original.value = entry
            }
        }
    }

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
        val what = "${entry.type.label} of ${entry.amount.formatInr()}"
        val before = original.value
        viewModelScope.launch {
            if (before == null) {
                val id = repository.addEntry(card.id, entry, description = toSave.note.trim())
                if (smsId != null) review.done(smsId, entryId = id)
                saved = JustAdded(id, "$what added to ${card.name}")
            } else {
                repository.updateEntry(
                    before.copy(
                        type = entry.type,
                        amountPaise = entry.amount.value,
                        date = entry.date,
                        description = toSave.note.trim(),
                        convertedToEmi = entry.convertedToEmi,
                        // "Billed later" belongs to the day it was made; a new day is billed by itself
                        postedDate = before.postedDate.takeIf { entry.date == before.date },
                    ),
                )
                saved = JustAdded(before.id, "$what saved")
            }
        }
    }

    fun delete() {
        val entry = original.value ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            repository.deleteEntry(entry.id)
            saved = JustAdded(entry.id, "Entry deleted")
        }
    }
}

/** The form filled in with a saved entry. */
private fun LedgerEntryEntity.toForm() = EntryForm(
    type = type,
    amount = Paise(amountPaise).typed(),
    cardId = cardId,
    date = date,
    note = description,
    turnedIntoEmi = convertedToEmi,
)

/**
 * A spend the bank billed after a statement is dated before it. Its own day must stay allowed,
 * or the date check would reject the entry as it is.
 */
private fun CardOption.allowing(entry: LedgerEntryEntity): CardOption {
    val earliest = earliestDate ?: return this
    return if (entry.postedDate != null && entry.date.isBefore(earliest)) copy(earliestDate = entry.date) else this
}

/** The form filled in with what the app read from the SMS. */
private fun ReviewItem.toForm(): EntryForm = when (val kind = kind) {
    is ReviewKind.Entry -> EntryForm(kind.type, kind.amount.typed(), card?.id, kind.date, kind.description)
    else -> EntryForm(cardId = card?.id)
}

private const val FORM = "form"
private const val SMS_ID = "smsId"
private const val ENTRY_ID = "entryId"