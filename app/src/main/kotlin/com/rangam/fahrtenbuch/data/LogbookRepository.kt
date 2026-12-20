package com.rangam.fahrtenbuch.data

import android.util.Log
import com.rangam.fahrtenbuch.core.HashChain
import com.rangam.fahrtenbuch.core.IntegrityReport
import com.rangam.fahrtenbuch.core.Ledger
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.Trip
import com.rangam.fahrtenbuch.core.TripContent
import com.rangam.fahrtenbuch.core.TripRevision
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.core.TripStatus
import com.rangam.fahrtenbuch.core.TripType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single way into the logbook, shared by the UI, the AppFunction service, trip detection
 * and Android Auto. Every write goes through [Ledger] and is appended as a new revision under
 * one lock, so the hash chain stays in order.
 */
@Singleton
class LogbookRepository
    @Inject
    constructor(
        private val dao: TripRevisionDao,
        private val settings: Settings,
        private val clock: Clock,
    ) {
        private val writeLock = Mutex()

        val revisions: Flow<List<TripRevision>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }
        val trips: Flow<List<Trip>> = revisions.map { Ledger.currentTrips(it, clock.millis()) }

        private val _lastAgentTripId = MutableStateFlow<Long?>(null)

        /** Id of the trip an agent changed most recently, so the open screen can highlight it. */
        val lastAgentTripId: StateFlow<Long?> = _lastAgentTripId.asStateFlow()

        fun clearAgentHighlight() {
            _lastAgentTripId.value = null
        }

        fun today(): LocalDate = LocalDate.now(clock)

        fun thisMonth(): YearMonth = YearMonth.now(clock)

        suspend fun currentTrips(): List<Trip> = Ledger.currentTrips(load(), clock.millis())

        suspend fun trip(entryId: Long): Trip? = currentTrips().firstOrNull { it.entryId == entryId }

        suspend fun history(entryId: Long): List<TripRevision> = load().filter { it.entryId == entryId }.sortedBy { it.revision }

        suspend fun verify(): IntegrityReport = HashChain.verify(load())

        /** A complete trip from the user or an agent. Odometer readings continue from the last trip. */
        suspend fun logTrip(
            date: LocalDate,
            destination: String,
            purpose: String,
            businessPartner: String,
            type: TripType,
            distanceKm: Double,
            source: TripSource,
            startTime: String? = null,
            endTime: String? = null,
            startAddress: String? = null,
        ): Trip =
            write(source) { existing, now ->
                val previousEnd = Ledger.lastOdometer(Ledger.currentTrips(existing, now), settings.state.value.startOdometer)
                val (odoStart, odoEnd, odoSource) = Ledger.odometerFor(previousEnd, distanceKm, null, null)
                Ledger.create(
                    existing,
                    TripContent(
                        date = date,
                        startTime = startTime,
                        endTime = endTime,
                        startAddress = startAddress?.trim(),
                        destination = destination.trim(),
                        purpose = purpose.trim(),
                        businessPartner = businessPartner.trim(),
                        type = type,
                        distanceKm = Reports.round1(distanceKm),
                        odometerStart = odoStart,
                        odometerEnd = odoEnd,
                        odometerSource = odoSource,
                    ),
                    source,
                    now,
                )
            }

        /** A drive recorded by trip detection. It waits for a type and purpose. */
        suspend fun recordDetectedTrip(
            date: LocalDate,
            startTime: String,
            endTime: String,
            startAddress: String?,
            destination: String,
            distanceKm: Double,
            carOdometerStartKm: Int?,
            carOdometerEndKm: Int?,
        ): Trip =
            write(TripSource.AUTO_DETECTED) { existing, now ->
                val previousEnd = Ledger.lastOdometer(Ledger.currentTrips(existing, now), settings.state.value.startOdometer)
                val (odoStart, odoEnd, odoSource) =
                    Ledger.odometerFor(previousEnd, distanceKm, carOdometerStartKm, carOdometerEndKm)
                Ledger.create(
                    existing,
                    TripContent(
                        date = date,
                        startTime = startTime,
                        endTime = endTime,
                        startAddress = startAddress,
                        destination = destination,
                        purpose = "",
                        businessPartner = "",
                        type = null,
                        distanceKm = Reports.round1(distanceKm),
                        odometerStart = odoStart,
                        odometerEnd = odoEnd,
                        odometerSource = odoSource,
                    ),
                    TripSource.AUTO_DETECTED,
                    now,
                )
            }

        suspend fun classify(
            entryId: Long,
            type: TripType,
            purpose: String,
            businessPartner: String,
            destination: String?,
            byAgent: Boolean,
        ): Trip =
            write(if (byAgent) TripSource.AGENT else TripSource.MANUAL) { existing, now ->
                Ledger.classify(existing, entryId, type, purpose, businessPartner, destination, now)
            }

        /** Corrections and cancellations are for the user only, never for an agent. */
        suspend fun correct(
            entryId: Long,
            newContent: TripContent,
            reason: String,
        ): Trip = write(TripSource.MANUAL) { existing, now -> Ledger.correct(existing, entryId, newContent, reason, now) }

        suspend fun void(
            entryId: Long,
            reason: String,
        ): Trip = write(TripSource.MANUAL) { existing, now -> Ledger.void(existing, entryId, reason, now) }

        suspend fun pendingTrips(): List<Trip> = currentTrips().filter { it.status == TripStatus.NEEDS_CLASSIFICATION }

        private suspend fun load(): List<TripRevision> = dao.all().map { it.toModel() }

        private suspend fun write(
            actor: TripSource,
            build: (existing: List<TripRevision>, nowMillis: Long) -> TripRevision,
        ): Trip =
            writeLock.withLock {
                val existing = load()
                val now = clock.millis()
                val revision = build(existing, now)
                dao.insert(revision.toEntity())
                Log.i(TAG, "Appended seq=${revision.seq} entry=${revision.entryId} rev=${revision.revision} ${revision.kind} by $actor")
                if (actor == TripSource.AGENT) _lastAgentTripId.value = revision.entryId
                Ledger.currentTrips(existing + revision, now).first { it.entryId == revision.entryId }
            }

        private companion object {
            const val TAG = "FahrtenbuchLog"
        }
    }
