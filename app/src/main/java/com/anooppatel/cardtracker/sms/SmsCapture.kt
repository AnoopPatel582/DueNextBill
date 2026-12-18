package com.anooppatel.cardtracker.sms

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.anooppatel.cardtracker.data.IncomingSms
import com.anooppatel.cardtracker.data.SmsImporter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Receiving SMS as they arrive and reading the inbox need both of these. Android asks for them together. */
val SMS_PERMISSIONS = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)

/** Whether you have allowed both. */
fun Context.hasSmsAccess(): Boolean =
    SMS_PERMISSIONS.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

/**
 * Gets card SMS into the app, in two ways that meet in [SmsImporter], so an SMS read both ways counts once:
 * - [receive]: an SMS that just arrived, from [SmsReceiver].
 * - [catchUp]: the inbox, for SMS that came while the app couldn't run (the phone may stop it to save battery)
 *   and, the first time, the last two months.
 */
@Singleton
class SmsCapture @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: SmsImporter,
) {
    // Not tied to a screen, so an SMS is finished even if you close the app. If saving one fails, nothing
    // is lost: the SMS stays in the inbox and catchUp() reads it the next time the app opens.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    private val readingInbox = Mutex()

    fun isCardSender(sender: String): Boolean = importer.isCardSender(sender)

    /** Saves SMS that just arrived, then calls [done]. */
    fun receive(messages: List<IncomingSms>, done: () -> Unit) {
        scope.launch {
            try {
                importAll(messages)
            } finally {
                done()
            }
        }
    }

    /** Reads the card SMS from the inbox that the app hasn't seen yet. Does nothing without SMS access. */
    fun catchUp() {
        if (!context.hasSmsAccess()) return
        scope.launch {
            // Already reading: that run will find everything this one would
            if (!readingInbox.tryLock()) return@launch
            try {
                val since = importer.latestSentAt()?.minus(OVERLAP) ?: Instant.now().minus(FIRST_LOOK_BACK)
                importAll(readCardSms(context.contentResolver, importer.senderIds, since))
                runCatching { importer.forgetOldText() }
            } finally {
                readingInbox.unlock()
            }
        }
    }

    // One by one, so one SMS the database refuses doesn't stop the rest
    private suspend fun importAll(messages: List<IncomingSms>) {
        for (sms in messages) runCatching { importer.import(sms) }
    }

    private companion object {
        /** Reads a little before the newest SMS already read, in case one arrived out of order. */
        val OVERLAP: Duration = Duration.ofDays(3)

        /** The first time: about two statements back. Anything older is already in the totals you entered. */
        val FIRST_LOOK_BACK: Duration = Duration.ofDays(60)
    }
}

/**
 * The inbox SMS from [senderIds] since [since], oldest first. The phone filters by sender itself,
 * so the app never reads your personal messages.
 */
private fun readCardSms(resolver: ContentResolver, senderIds: Set<String>, since: Instant): List<IncomingSms> {
    val bySender = senderIds.joinToString(" OR ") { "${Telephony.Sms.ADDRESS} LIKE ?" }
    val selection = "${Telephony.Sms.DATE} >= ? AND ($bySender)"
    val args = arrayOf(since.toEpochMilli().toString()) + senderIds.map { "%$it%" }
    val columns = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT)
    val found = mutableListOf<IncomingSms>()
    resolver.query(Telephony.Sms.Inbox.CONTENT_URI, columns, selection, args, "${Telephony.Sms.DATE} ASC")?.use { row ->
        while (row.moveToNext()) {
            val sender = row.getString(0) ?: continue
            val body = row.getString(1) ?: continue
            // The network's time, as the live SMS has it. A few phones leave it out: then the time it arrived.
            val sentAt = row.getLong(3).takeIf { it > 0 } ?: row.getLong(2)
            found += IncomingSms(sender, body, Instant.ofEpochMilli(sentAt))
        }
    }
    return found
}
