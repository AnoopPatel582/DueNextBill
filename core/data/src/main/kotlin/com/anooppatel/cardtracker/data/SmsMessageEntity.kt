package com.anooppatel.cardtracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

/** What the app did with a card SMS it read. */
enum class SmsStatus {
    /** It added a new entry, [SmsMessageEntity.entryId]. */
    SAVED,

    /** The entry was already there: you added it by hand, or another SMS about the same payment did. */
    MATCHED,

    /** The app wasn't sure, so it waits for you: new wording, a card you haven't added, a statement or an EMI. */
    REVIEW,

    /** It happened on or before the card's last statement total, so that total already counts it. */
    OLD,

    /** It waited for you, and you dealt with it: saved the statement total, added the EMI, card or entry. */
    DONE,

    /** It waited for you, and you said it needs nothing. */
    DISMISSED,
}

/**
 * One card SMS the app has read, kept so that it is read only once and so that you can see why an entry exists.
 *
 * Only SMS from the card senders are kept: OTPs, offers and account alerts never get here.
 * [dedupeKey] is the same for the same SMS however it arrives (live, or read back from the inbox), so the
 * unique index makes reading an SMS twice harmless.
 *
 * Deleting the entry or the card leaves the SMS here, with the link cleared (SET_NULL): then reading the
 * inbox again won't bring back an entry you deleted.
 */
@Entity(
    tableName = "sms_messages",
    foreignKeys = [
        ForeignKey(CardEntity::class, ["id"], ["card_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(LedgerEntryEntity::class, ["id"], ["entry_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("dedupe_key", unique = true), Index("card_id"), Index("entry_id"), Index("status")],
)
data class SmsMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The address as the phone shows it, like "VM-SBICRD-S". */
    val sender: String,
    val body: String,
    /** When the bank's network sent it, in milliseconds since 1970. */
    @ColumnInfo(name = "sent_at") val sentAt: Long,
    @ColumnInfo(name = "received_on") val receivedOn: LocalDate,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String,
    val status: SmsStatus,
    @ColumnInfo(name = "card_id") val cardId: Long? = null,
    @ColumnInfo(name = "entry_id") val entryId: Long? = null,
)
