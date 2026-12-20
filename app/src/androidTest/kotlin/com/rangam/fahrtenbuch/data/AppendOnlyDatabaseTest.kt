package com.rangam.fahrtenbuch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.rangam.fahrtenbuch.core.HashChain
import com.rangam.fahrtenbuch.core.Ledger
import com.rangam.fahrtenbuch.core.OdometerSource
import com.rangam.fahrtenbuch.core.TripContent
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.core.TripType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The database itself must refuse to change or delete logbook rows, whoever asks. */
@RunWith(AndroidJUnit4::class)
class AppendOnlyDatabaseTest {
    private lateinit var db: LogbookDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, LogbookDatabase::class.java)
                .addCallback(LogbookDatabase.AppendOnlyCallback)
                .build()
    }

    @After
    fun tearDown() = db.close()

    private fun content() =
        TripContent(
            date = LocalDate.now(),
            startTime = null,
            endTime = null,
            startAddress = null,
            destination = "Potsdam",
            purpose = "Client visit",
            businessPartner = "Müller GmbH",
            type = TripType.BUSINESS,
            distanceKm = 42.0,
            odometerStart = 1000,
            odometerEnd = 1042,
            odometerSource = OdometerSource.CALCULATED,
        )

    @Test
    fun insertsAndReadsBackAnIntactChain() =
        runBlocking {
            val dao = db.tripRevisions()
            val first = Ledger.create(emptyList(), content(), TripSource.AGENT, System.currentTimeMillis())
            dao.insert(first.toEntity())
            val second = Ledger.void(listOf(first), first.entryId, "Logged twice", System.currentTimeMillis())
            dao.insert(second.toEntity())

            val stored = dao.all().map { it.toModel() }
            assertThat(stored).containsExactly(first, second).inOrder()
            assertThat(HashChain.verify(stored).isIntact).isTrue()
        }

    @Test
    fun updatesAndDeletesAreRefused() =
        runBlocking {
            val first = Ledger.create(emptyList(), content(), TripSource.AGENT, System.currentTimeMillis())
            db.tripRevisions().insert(first.toEntity())
            val sql = db.openHelper.writableDatabase

            assertThrows(Exception::class.java) { sql.execSQL("UPDATE trip_revisions SET distanceKm = 2 WHERE seq = 1") }
            assertThrows(Exception::class.java) { sql.execSQL("DELETE FROM trip_revisions WHERE seq = 1") }
            assertThat(db.tripRevisions().all().single().distanceKm).isEqualTo(42.0)
        }
}
