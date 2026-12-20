package com.rangam.fahrtenbuch.core

import java.time.Duration
import java.time.LocalDate
import kotlin.math.ceil

/**
 * The rules for writing to the logbook. Pure functions: given the revisions that exist and
 * the current time, each one returns the single new revision to append, or throws
 * [LogbookException] with a message that a user or an agent can act on.
 *
 * Nothing is ever updated or deleted. A correction or a cancellation is a new revision.
 */
object Ledger {
    /** Entries can be corrected for this long after they were first written, then they lock. */
    val CORRECTION_WINDOW: Duration = Duration.ofDays(7)

    const val MAX_TRIP_KM = 2000.0

    /** Builds the current state of every trip from the revisions, newest trip first. */
    fun currentTrips(
        revisions: List<TripRevision>,
        nowMillis: Long,
    ): List<Trip> =
        revisions
            .groupBy { it.entryId }
            .map { (entryId, revs) ->
                val ordered = revs.sortedBy { it.revision }
                val first = ordered.first()
                val last = ordered.last()
                Trip(
                    entryId = entryId,
                    content = last.content,
                    source = first.source,
                    status = statusOf(last, first.createdAtMillis, nowMillis),
                    revisionCount = ordered.size,
                    firstCreatedAtMillis = first.createdAtMillis,
                    lastChangedAtMillis = last.createdAtMillis,
                )
            }.sortedWith(compareByDescending<Trip> { it.content.date }.thenByDescending { it.content.odometerStart })

    fun statusOf(
        latest: TripRevision,
        firstCreatedAtMillis: Long,
        nowMillis: Long,
    ): TripStatus =
        when {
            latest.kind == RevisionKind.VOIDED -> TripStatus.VOID
            latest.content.type == null -> TripStatus.NEEDS_CLASSIFICATION
            isLocked(firstCreatedAtMillis, nowMillis) -> TripStatus.LOCKED
            else -> TripStatus.OPEN
        }

    fun isLocked(
        firstCreatedAtMillis: Long,
        nowMillis: Long,
    ): Boolean = nowMillis - firstCreatedAtMillis > CORRECTION_WINDOW.toMillis()

    /** Parses a trip type as an agent or a form sends it. */
    fun parseType(tripType: String): TripType =
        TripType.entries.firstOrNull { it.name.equals(tripType.trim(), ignoreCase = true) }
            ?: throw LogbookException("tripType must be BUSINESS, PRIVATE or COMMUTE, got '$tripType'.")

    /**
     * Checks that a classified trip has what a German logbook needs. Business trips need a
     * purpose and the business partner visited.
     */
    fun validateClassified(
        distanceKm: Double,
        destination: String,
        purpose: String,
        businessPartner: String,
        type: TripType,
    ) {
        validateDistance(distanceKm)
        if (destination.isBlank()) {
            throw LogbookException("destination cannot be empty. Ask the user where they drove.")
        }
        if (type == TripType.BUSINESS) {
            if (purpose.isBlank()) {
                throw LogbookException("Business trips need a purpose, e.g. 'Client visit'. Ask the user for it.")
            }
            if (businessPartner.isBlank()) {
                throw LogbookException(
                    "Business trips need the business partner visited, e.g. 'Müller GmbH'. Ask the user for it.",
                )
            }
        }
    }

    fun validateDistance(distanceKm: Double) {
        if (distanceKm.isNaN() || distanceKm <= 0.0) {
            throw LogbookException("distanceKm must be greater than 0, got $distanceKm.")
        }
        if (distanceKm > MAX_TRIP_KM) {
            throw LogbookException("distanceKm must be at most ${MAX_TRIP_KM.toInt()} km, got $distanceKm.")
        }
    }

    /** Parses "YYYY-MM-DD"; null or blank means [today]. Future dates and dates outside the window are refused. */
    fun parseTripDate(
        date: String?,
        today: LocalDate,
    ): LocalDate {
        if (date.isNullOrBlank()) return today
        val parsed =
            try {
                LocalDate.parse(date.trim())
            } catch (e: Exception) {
                throw LogbookException("date must look like 2026-12-20, got '$date'.")
            }
        if (parsed.isAfter(today)) throw LogbookException("date $parsed is in the future.")
        if (parsed.isBefore(today.minusDays(CORRECTION_WINDOW.toDays()))) {
            throw LogbookException(
                "date $parsed is more than ${CORRECTION_WINDOW.toDays()} days ago. " +
                    "A logbook has to be kept promptly, so trips this old can't be added.",
            )
        }
        return parsed
    }

    /** The odometer after the last trip that isn't void, or [startOdometer] for an empty logbook. */
    fun lastOdometer(
        trips: List<Trip>,
        startOdometer: Int,
    ): Int = trips.filter { it.status != TripStatus.VOID }.maxOfOrNull { it.content.odometerEnd } ?: startOdometer

    /**
     * Picks the odometer readings for a new trip: the car's own reading when it is available,
     * otherwise the previous trip's end plus the distance, rounded up to whole kilometres.
     */
    fun odometerFor(
        previousEnd: Int,
        distanceKm: Double,
        carStartKm: Int?,
        carEndKm: Int?,
    ): Triple<Int, Int, OdometerSource> =
        if (carStartKm != null && carEndKm != null && carEndKm >= carStartKm) {
            Triple(carStartKm, carEndKm, OdometerSource.CAR)
        } else {
            Triple(previousEnd, previousEnd + ceil(distanceKm).toInt(), OdometerSource.CALCULATED)
        }

    /** A new trip. Classified trips are validated; an AUTO_DETECTED trip may have no type yet. */
    fun create(
        existing: List<TripRevision>,
        content: TripContent,
        source: TripSource,
        nowMillis: Long,
    ): TripRevision {
        val type = content.type
        if (type == null) {
            if (source != TripSource.AUTO_DETECTED) throw LogbookException("tripType is required.")
            validateDistance(content.distanceKm)
        } else {
            validateClassified(content.distanceKm, content.destination, content.purpose, content.businessPartner, type)
        }
        val entryId = (existing.maxOfOrNull { it.entryId } ?: 0L) + 1
        return append(existing, entryId, 1, RevisionKind.CREATED, content, source, "", nowMillis)
    }

    /** Adds type, purpose and partner to a detected trip. */
    fun classify(
        existing: List<TripRevision>,
        entryId: Long,
        type: TripType,
        purpose: String,
        businessPartner: String,
        destination: String?,
        nowMillis: Long,
    ): TripRevision {
        val (first, last) = entry(existing, entryId)
        if (last.kind == RevisionKind.VOIDED) throw LogbookException("Trip $entryId was cancelled and can't be changed.")
        if (last.content.type != null) {
            throw LogbookException("Trip $entryId is already classified. Use a correction with a reason to change it.")
        }
        if (isLocked(first.createdAtMillis, nowMillis)) throw lockedError(entryId)
        val content =
            last.content.copy(
                type = type,
                purpose = purpose.trim(),
                businessPartner = businessPartner.trim(),
                destination = destination?.takeIf { it.isNotBlank() }?.trim() ?: last.content.destination,
            )
        validateClassified(content.distanceKm, content.destination, content.purpose, content.businessPartner, type)
        return append(existing, entryId, last.revision + 1, RevisionKind.CLASSIFIED, content, first.source, "", nowMillis)
    }

    /** Corrects a trip inside the correction window. The reason is stored with the change. */
    fun correct(
        existing: List<TripRevision>,
        entryId: Long,
        newContent: TripContent,
        reason: String,
        nowMillis: Long,
    ): TripRevision {
        val (first, last) = entry(existing, entryId)
        if (last.kind == RevisionKind.VOIDED) throw LogbookException("Trip $entryId was cancelled and can't be changed.")
        if (isLocked(first.createdAtMillis, nowMillis)) throw lockedError(entryId)
        if (reason.isBlank()) throw LogbookException("A correction needs a reason, e.g. 'Typo in destination'.")
        val type = newContent.type ?: throw LogbookException("tripType is required.")
        validateClassified(newContent.distanceKm, newContent.destination, newContent.purpose, newContent.businessPartner, type)
        if (newContent == last.content) throw LogbookException("Nothing changed in trip $entryId.")
        return append(existing, entryId, last.revision + 1, RevisionKind.CORRECTED, newContent, first.source, reason.trim(), nowMillis)
    }

    /** Cancels a trip inside the correction window. It stays in the logbook, marked void. */
    fun void(
        existing: List<TripRevision>,
        entryId: Long,
        reason: String,
        nowMillis: Long,
    ): TripRevision {
        val (first, last) = entry(existing, entryId)
        if (last.kind == RevisionKind.VOIDED) throw LogbookException("Trip $entryId is already cancelled.")
        if (isLocked(first.createdAtMillis, nowMillis)) throw lockedError(entryId)
        if (reason.isBlank()) throw LogbookException("Cancelling a trip needs a reason, e.g. 'Logged twice'.")
        return append(existing, entryId, last.revision + 1, RevisionKind.VOIDED, last.content, first.source, reason.trim(), nowMillis)
    }

    private fun entry(
        existing: List<TripRevision>,
        entryId: Long,
    ): Pair<TripRevision, TripRevision> {
        val revs = existing.filter { it.entryId == entryId }.sortedBy { it.revision }
        if (revs.isEmpty()) throw TripNotFoundException(entryId)
        return revs.first() to revs.last()
    }

    private fun lockedError(entryId: Long) =
        LogbookException(
            "Trip $entryId is locked: entries can only be changed for ${CORRECTION_WINDOW.toDays()} days after they were logged.",
        )

    private fun append(
        existing: List<TripRevision>,
        entryId: Long,
        revision: Int,
        kind: RevisionKind,
        content: TripContent,
        source: TripSource,
        reason: String,
        nowMillis: Long,
    ): TripRevision {
        val last = existing.maxByOrNull { it.seq }
        val seq = (last?.seq ?: 0L) + 1
        val prev = last?.hash ?: HashChain.GENESIS
        val hash = HashChain.hashOf(seq, entryId, revision, kind, content, source, reason, nowMillis, prev)
        return TripRevision(seq, entryId, revision, kind, content, source, reason, nowMillis, prev, hash)
    }
}
