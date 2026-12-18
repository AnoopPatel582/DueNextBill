package com.anooppatel.cardtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Reads and writes the cards table. Room generates the implementation at compile time. */
@Dao
interface CardDao {

    /** Adds a card and returns its new id. Fails if the same bank + last 4 already exists. */
    @Insert
    suspend fun insert(card: CardEntity): Long

    @Update
    suspend fun update(card: CardEntity)

    /** Changes only the name you see. The bank, last 4 and billing dates stay as they are. */
    @Query("UPDATE cards SET nickname = :nickname WHERE id = :id")
    suspend fun rename(id: Long, nickname: String)

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun byId(id: Long): CardEntity?

    /** Deletes the card. Its entries, EMI lines and statement totals go with it (CASCADE). */
    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Whether this card is already saved. Ignores capitals, so "hdfc" and "HDFC" are the same bank. */
    @Query("SELECT EXISTS(SELECT 1 FROM cards WHERE bank = :bank COLLATE NOCASE AND last4 = :last4)")
    suspend fun exists(bank: String, last4: String): Boolean

    /** One card, re-emitted when it changes. Null if it doesn't exist (or was deleted). */
    @Query("SELECT * FROM cards WHERE id = :id")
    fun observeById(id: Long): Flow<CardEntity?>

    /** All cards, read once. */
    @Query("SELECT * FROM cards ORDER BY id")
    suspend fun all(): List<CardEntity>

    /** All cards, re-emitted every time the table changes. The home screen will collect this. */
    @Query("SELECT * FROM cards ORDER BY id")
    fun observeAll(): Flow<List<CardEntity>>
}