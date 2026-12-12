package com.anooppatel.cardtracker.di

import android.content.Context
import com.anooppatel.cardtracker.data.AppDatabase
import com.anooppatel.cardtracker.data.CardRepository
import com.anooppatel.cardtracker.data.openEncryptedDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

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
    fun cardRepository(database: AppDatabase): CardRepository = CardRepository(database)
}