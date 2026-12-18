package com.anooppatel.cardtracker.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.sms.DeviceSetup
import com.anooppatel.cardtracker.sms.SmsCapture
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: CardRepository,
    private val smsCapture: SmsCapture,
    smsReview: SmsReview,
    private val deviceSetup: DeviceSetup,
    clock: Clock,
) : ViewModel() {

    /**
     * Null while the database is opening. Watching stops 5 seconds after the app leaves the screen and
     * starts again when you come back, which also recalculates everything for the new "today".
     */
    val state: StateFlow<HomeUiState?> = repository.observeAllOverviews()
        .map { homeUiState(it, LocalDate.now(clock)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** How many bank SMS wait for you to look at them. */
    val reviewCount: StateFlow<Int> = smsReview.observeCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = 0)

    private val device = MutableStateFlow(DeviceChecks())

    /** What the phone itself needs. Checked again every time Home comes to the front: you may have just fixed it. */
    val deviceChecks: StateFlow<DeviceChecks> = device.asStateFlow()

    fun checkDevice() {
        device.value = DeviceChecks(clockLooksWrong = deviceSetup.clockLooksWrong(), batteryTipsSeen = deviceSetup.batteryTipsSeen)
    }

    fun batteryTipsDone() {
        deviceSetup.batteryTipsSeen = true
        checkDevice()
    }

    /** Takes back an entry you just added. The home screen updates by itself. */
    fun undo(entryId: Long) {
        viewModelScope.launch { repository.deleteEntry(entryId) }
    }

    /** Right after you allow SMS access: reads the card SMS already in the inbox. */
    fun readSmsInbox() = smsCapture.catchUp()
}

/** The phone's own state. Until the first check, nothing is shown. */
data class DeviceChecks(val clockLooksWrong: Boolean = false, val batteryTipsSeen: Boolean = true)
