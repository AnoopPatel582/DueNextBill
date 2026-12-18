package com.anooppatel.cardtracker.di

import android.content.Context
import com.anooppatel.cardtracker.data.AppDatabase
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.SmsImporter
import com.anooppatel.cardtracker.data.SmsReview
import com.anooppatel.cardtracker.data.openEncryptedDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import java.time.Clock

/**
 * Tells Hilt how to make the things :core:data can't annotate itself.
 * @Singleton: one database and one repository for the whole app, made the first time something asks.
 */
@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase = openEncryptedDatabase(context)

    @Provides
    @Singleton
    fun cardRepository(database: AppDatabase, clock: Clock): CardRepository = CardRepository(database, clock)

    @Provides
    @Singleton
    fun smsImporter(database: AppDatabase, clock: Clock): SmsImporter = SmsImporter(database, clock)

    @Provides
    @Singleton
    fun smsReview(database: AppDatabase): SmsReview = SmsReview(database)

    /** The one source of "today", so the repository and the screens always agree on the date. */
    @Provides
    fun clock(): Clock = Clock.systemDefaultZone()
}