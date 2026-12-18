package com.anooppatel.cardtracker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.anooppatel.cardtracker.data.IncomingSms
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant

/**
 * Android calls this for every SMS that arrives, even when the app is closed. The manifest lets only
 * the phone's own SMS system call it (BROADCAST_SMS), so another app can't feed it a fake bank SMS.
 */
class SmsReceiver : BroadcastReceiver() {

    /** How a receiver reaches Hilt's objects: Android creates receivers, so Hilt can't inject them. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun smsCapture(): SmsCapture

        fun deviceSetup(): DeviceSetup
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val dependencies = EntryPointAccessors.fromApplication(context, Dependencies::class.java)
        val capture = dependencies.smsCapture()

        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty()
            .filter { capture.isCardSender(it.originatingAddress.orEmpty()) }
        if (parts.isEmpty()) return // a personal SMS: nothing to do, and the database isn't even opened

        // The bank network's time: it tells whether the phone's own date can be trusted. Only a real one counts.
        parts.maxOf { it.timestampMillis }.takeIf { it > 0 }?.let(dependencies.deviceSetup()::recordNetworkTime)

        // A long SMS arrives in parts: join them back into one message per sender
        val messages = parts.groupBy { it.originatingAddress.orEmpty() }.map { (sender, pieces) ->
            val sentAt = pieces.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
            IncomingSms(sender, pieces.joinToString("") { it.messageBody.orEmpty() }, Instant.ofEpochMilli(sentAt))
        }

        // Keeps Android from stopping the app while the SMS is saved, which takes a moment
        val pending = goAsync()
        capture.receive(messages) { pending.finish() }
    }
}
