package com.anooppatel.cardtracker.sms

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Two things about the phone itself: whether you have seen the battery tips, and whether the phone's
 * clock agrees with the bank's network. Kept in plain settings, not the database: neither is about your money.
 */
@Singleton
class DeviceSetup @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs = context.getSharedPreferences("device_setup", Context.MODE_PRIVATE)

    /** Whether you closed the "Keep bank SMS arriving" tips. */
    var batteryTipsSeen: Boolean
        get() = prefs.getBoolean(BATTERY_TIPS_SEEN, false)
        set(value) = prefs.edit { putBoolean(BATTERY_TIPS_SEEN, value) }

    /**
     * Remembers the network's time from a bank SMS that just arrived ([sentAt], in milliseconds), with the phone's
     * time since it was switched on. That one ticks on whatever you set the date to, so the app can tell later
     * what the network's time is now.
     */
    fun recordNetworkTime(sentAt: Long) {
        val reading = NetworkTime(sentAt, SystemClock.elapsedRealtime(), bootCount())
        val last = savedReading()
        // A newer SMS is a fresher reading. After a restart the old one can't be used anyway.
        if (last != null && last.bootCount == reading.bootCount && last.sentAt >= sentAt) return
        prefs.edit {
            putLong(SENT_AT, reading.sentAt)
            putLong(ELAPSED_AT, reading.elapsedAt)
            putInt(BOOT_COUNT, reading.bootCount)
        }
    }

    /** True when the bank's network says the phone's date or time is clearly wrong. */
    fun clockLooksWrong(): Boolean {
        val skew = savedReading()?.let { clockSkew(it, SystemClock.elapsedRealtime(), bootCount(), System.currentTimeMillis()) }
        val automatic = Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 1) == 1
        return clockLooksWrong(skew, automatic)
    }

    private fun savedReading(): NetworkTime? {
        if (!prefs.contains(SENT_AT)) return null
        return NetworkTime(prefs.getLong(SENT_AT, 0), prefs.getLong(ELAPSED_AT, 0), prefs.getInt(BOOT_COUNT, -1))
    }

    private fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private companion object {
        const val BATTERY_TIPS_SEEN = "battery_tips_seen"
        const val SENT_AT = "network_sent_at"
        const val ELAPSED_AT = "network_elapsed_at"
        const val BOOT_COUNT = "network_boot_count"
    }
}

/** The network's time from a bank SMS, and the phone's time since switching on ([elapsedAt]) when it arrived. */
internal data class NetworkTime(val sentAt: Long, val elapsedAt: Long, val bootCount: Int)

/**
 * How far the phone's clock ([phoneNow]) is ahead of the network's time now, in milliseconds (behind is negative).
 * Null when the reading is from before the phone last restarted: the time since switching on started again.
 */
internal fun clockSkew(reading: NetworkTime, elapsedNow: Long, bootCount: Int, phoneNow: Long): Long? {
    if (bootCount != reading.bootCount || elapsedNow < reading.elapsedAt) return null
    val networkNow = reading.sentAt + (elapsedNow - reading.elapsedAt)
    return phoneNow - networkNow
}

/**
 * Whether to warn about the phone's clock.
 *
 * Behind the network can't be explained by anything else, so an hour is enough to say so. Ahead can: an SMS
 * that waited while the phone was off looks old. So ahead counts only past a day, and only when automatic
 * date and time is off.
 */
internal fun clockLooksWrong(skewMillis: Long?, automaticTime: Boolean): Boolean {
    if (skewMillis == null) return false
    return skewMillis < -BEHIND.toMillis() || (!automaticTime && skewMillis > AHEAD.toMillis())
}

private val BEHIND: Duration = Duration.ofHours(1)
private val AHEAD: Duration = Duration.ofDays(1)
