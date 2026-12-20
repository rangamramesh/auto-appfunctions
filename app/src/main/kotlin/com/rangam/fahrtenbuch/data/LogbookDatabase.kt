package com.rangam.fahrtenbuch.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rangam.fahrtenbuch.core.OdometerSource
import com.rangam.fahrtenbuch.core.RevisionKind
import com.rangam.fahrtenbuch.core.TripContent
import com.rangam.fahrtenbuch.core.TripRevision
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.core.TripType
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** One immutable revision row. The table is append-only: see [LogbookDatabase.APPEND_ONLY_TRIGGERS]. */
@Entity(
    tableName = "trip_revisions",
    indices = [Index(value = ["entryId", "revision"], unique = true)],
)
data class TripRevisionEntity(
    @PrimaryKey val seq: Long,
    val entryId: Long,
    val revision: Int,
    val kind: String,
    val date: String,
    val startTime: String?,
    val endTime: String?,
    val startAddress: String?,
    val destination: String,
    val purpose: String,
    val businessPartner: String,
    val type: String?,
    val distanceKm: Double,
    val odometerStart: Int,
    val odometerEnd: Int,
    val odometerSource: String,
    val source: String,
    val reason: String,
    val createdAtMillis: Long,
    val prevHash: String,
    val hash: String,
)

fun TripRevisionEntity.toModel(): TripRevision =
    TripRevision(
        seq = seq,
        entryId = entryId,
        revision = revision,
        kind = RevisionKind.valueOf(kind),
        content =
            TripContent(
                date = LocalDate.parse(date),
                startTime = startTime,
                endTime = endTime,
                startAddress = startAddress,
                destination = destination,
                purpose = purpose,
                businessPartner = businessPartner,
                type = type?.let { TripType.valueOf(it) },
                distanceKm = distanceKm,
                odometerStart = odometerStart,
                odometerEnd = odometerEnd,
                odometerSource = OdometerSource.valueOf(odometerSource),
            ),
        source = TripSource.valueOf(source),
        reason = reason,
        createdAtMillis = createdAtMillis,
        prevHash = prevHash,
        hash = hash,
    )

fun TripRevision.toEntity(): TripRevisionEntity =
    TripRevisionEntity(
        seq = seq,
        entryId = entryId,
        revision = revision,
        kind = kind.name,
        date = content.date.toString(),
        startTime = content.startTime,
        endTime = content.endTime,
        startAddress = content.startAddress,
        destination = content.destination,
        purpose = content.purpose,
        businessPartner = content.businessPartner,
        type = content.type?.name,
        distanceKm = content.distanceKm,
        odometerStart = content.odometerStart,
        odometerEnd = content.odometerEnd,
        odometerSource = content.odometerSource.name,
        source = source.name,
        reason = reason,
        createdAtMillis = createdAtMillis,
        prevHash = prevHash,
        hash = hash,
    )

/** Only inserts and reads: there is deliberately no update or delete. */
@Dao
interface TripRevisionDao {
    @Query("SELECT * FROM trip_revisions ORDER BY seq")
    fun observeAll(): Flow<List<TripRevisionEntity>>

    @Query("SELECT * FROM trip_revisions ORDER BY seq")
    suspend fun all(): List<TripRevisionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(revision: TripRevisionEntity)
}

@Database(entities = [TripRevisionEntity::class], version = 1, exportSchema = true)
abstract class LogbookDatabase : RoomDatabase() {
    abstract fun tripRevisions(): TripRevisionDao

    /** SQLite refuses any UPDATE or DELETE on the revisions table, whoever sends it. */
    object AppendOnlyCallback : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            APPEND_ONLY_TRIGGERS.forEach { db.execSQL(it) }
        }
    }

    companion object {
        const val NAME = "logbook.db"

        val APPEND_ONLY_TRIGGERS =
            listOf(
                """
                CREATE TRIGGER IF NOT EXISTS trip_revisions_no_update
                BEFORE UPDATE ON trip_revisions
                BEGIN SELECT RAISE(ABORT, 'The logbook is append-only: rows cannot be changed.'); END
                """.trimIndent(),
                """
                CREATE TRIGGER IF NOT EXISTS trip_revisions_no_delete
                BEFORE DELETE ON trip_revisions
                BEGIN SELECT RAISE(ABORT, 'The logbook is append-only: rows cannot be deleted.'); END
                """.trimIndent(),
            )
    }
}
