package com.rangam.fahrtenbuch.di

import android.content.Context
import androidx.room.Room
import com.rangam.fahrtenbuch.data.LogbookDatabase
import com.rangam.fahrtenbuch.data.TripRevisionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): LogbookDatabase =
        Room
            .databaseBuilder(context, LogbookDatabase::class.java, LogbookDatabase.NAME)
            .addCallback(LogbookDatabase.AppendOnlyCallback)
            .build()

    @Provides
    fun tripRevisionDao(db: LogbookDatabase): TripRevisionDao = db.tripRevisions()

    @Provides
    @Singleton
    fun clock(): Clock = Clock.systemDefaultZone()
}
