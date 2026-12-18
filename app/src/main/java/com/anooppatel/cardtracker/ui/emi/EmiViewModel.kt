package com.anooppatel.cardtracker.ui.emi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.anooppatel.cardtracker.data.CardOverview
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.EmiPlanEntity
import com.anooppatel.cardtracker.data.ReviewKind
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.data.toEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The route for adding an EMI to a card. [smsId] is the bank's SMS about it, which fills in the name and months. */
@Serializable
data class AddEmi(val cardId: Long, val smsId: Long? = null)

/** The route for changing an EMI. It opens the same screen. */
@Serializable
data class EditEmi(val emiId: Long)

@HiltViewModel
class EmiViewModel @Inject constructor(
    private val repository: CardRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
    private val review: SmsReview,
) : ViewModel() {

    private val smsId: Long? = if (savedState.contains(SMS_ID)) savedState.toRoute<AddEmi>().smsId else null

    /** The EMI being changed, when opened as [EditEmi]. Null when adding one. */
    private val emiId: Long? = if (savedState.contains(EMI_ID)) savedState.toRoute<EditEmi>().emiId else null

    val isEditing: Boolean get() = emiId != null

    private val original = MutableStateFlow<EmiPlanEntity?>(null)

    /** Known at once when adding; when changing, once the EMI is loaded. */
    private val cardId = MutableStateFlow(if (emiId == null) savedState.toRoute<AddEmi>().cardId else null)

    /** The card the EMI is on. Null while loading. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val card: StateFlow<CardOverview?> = cardId.filterNotNull()
        .flatMapLatest { repository.observeOverview(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    var form by mutableStateOf(savedState[FORM] ?: EmiForm())
        private set

    var errors by mutableStateOf(emptyMap<EmiField, String>())
        private set

    /** Set once the EMI is saved or deleted, so the screen can close. */
    var done by mutableStateOf(false)
        private set

    val today: LocalDate get() = LocalDate.now(clock)

    private var showErrors = false
    private var saving = false

    init {
        if (smsId != null && !savedState.contains(FORM)) {
            viewModelScope.launch {
                val emi = review.item(smsId)?.kind as? ReviewKind.Emi ?: return@launch
                edit(form.copy(name = emi.merchant, months = emi.months.toString()))
            }
        }
        if (emiId != null) {
            viewModelScope.launch {
                val emi = repository.emi(emiId)
                if (emi == null) {
                    done = true // already deleted: nothing to change
                    return@launch
                }
                if (!savedState.contains(FORM)) form = emi.toForm()
                original.value = emi
                cardId.value = emi.cardId
            }
        }
    }

    fun edit(changed: EmiForm) {
        form = changed
        savedState[FORM] = changed
        if (showErrors) errors = changed.errors()
    }

    fun save() {
        val card = card.value ?: return
        if (saving) return // a double tap must not add the EMI twice
        showErrors = true
        errors = form.errors()
        val plan = form.planOrNull(card.card.billingConfig(), today) ?: return

        saving = true
        val name = form.name.trim()
        val before = original.value
        viewModelScope.launch {
            if (before == null) {
                repository.addEmi(card.card.id, plan, name)
                // The spend it came from stops counting as one amount, and the SMS leaves the review list
                if (smsId != null) review.emiAdded(smsId)
            } else {
                repository.updateEmi(plan.toEntity(before.cardId, name).copy(id = before.id))
            }
            done = true
        }
    }

    fun delete() {
        val emi = original.value ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            repository.deleteEmi(emi.id)
            done = true
        }
    }
}

private const val FORM = "form"
private const val EMI_ID = "emiId"
private const val SMS_ID = "smsId"