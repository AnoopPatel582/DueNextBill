package com.anooppatel.cardtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** The card SMS the app has read. See [SmsMessageEntity]. */
@Dao
interface SmsDao {

    @Insert
    suspend fun insert(sms: SmsMessageEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM sms_messages WHERE dedupe_key = :key)")
    suspend fun exists(key: String): Boolean

    /**
     * Whether the same text from the same sender was read within [from]..[to]. Catches one SMS whose
     * timestamp differs a little between the live broadcast and the inbox, as a long SMS in parts can.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM sms_messages WHERE sender = :sender AND body = :body AND sent_at BETWEEN :from AND :to)")
    suspend fun existsNear(sender: String, body: String, from: Long, to: Long): Boolean

    /** When the newest SMS read was sent, or null before the first. Reading the inbox starts from here. */
    @Query("SELECT MAX(sent_at) FROM sms_messages")
    suspend fun latestSentAt(): Long?

    /** The entries that came from an SMS. */
    @Query("SELECT DISTINCT entry_id FROM sms_messages WHERE entry_id IS NOT NULL")
    suspend fun linkedEntryIds(): List<Long>

    @Update
    suspend fun update(sms: SmsMessageEntity)

    @Query("SELECT * FROM sms_messages WHERE id = :id")
    suspend fun byId(id: Long): SmsMessageEntity?

    /** Newest first. */
    @Query("SELECT * FROM sms_messages WHERE status = :status ORDER BY sent_at DESC")
    fun observeByStatus(status: SmsStatus): Flow<List<SmsMessageEntity>>

    /** The same, read once, oldest first. */
    @Query("SELECT * FROM sms_messages WHERE status = :status ORDER BY sent_at")
    suspend fun byStatus(status: SmsStatus): List<SmsMessageEntity>

    @Query("SELECT COUNT(*) FROM sms_messages WHERE status = :status")
    fun observeCount(status: SmsStatus): Flow<Int>

    @Query("SELECT * FROM sms_messages ORDER BY sent_at")
    suspend fun all(): List<SmsMessageEntity>
}
