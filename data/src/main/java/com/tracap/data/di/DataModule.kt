package com.tracap.data.di

import android.content.Context
import androidx.room.Room
import com.tracap.data.dao.CookieDao
import com.tracap.data.dao.NoteDao
import com.tracap.data.dao.RuleDao
import com.tracap.data.dao.SessionDao
import com.tracap.data.dao.TrafficDao
import com.tracap.data.db.TracapDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TracapDatabase =
        Room.databaseBuilder(context, TracapDatabase::class.java, TracapDatabase.NAME)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideTrafficDao(db: TracapDatabase): TrafficDao = db.trafficDao()

    @Provides
    fun provideSessionDao(db: TracapDatabase): SessionDao = db.sessionDao()

    @Provides
    fun provideRuleDao(db: TracapDatabase): RuleDao = db.ruleDao()

    @Provides
    fun provideCookieDao(db: TracapDatabase): CookieDao = db.cookieDao()

    @Provides
    fun provideNoteDao(db: TracapDatabase): NoteDao = db.noteDao()
}
