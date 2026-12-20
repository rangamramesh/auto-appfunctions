package com.rangam.fahrtenbuch.core

import java.time.LocalDate

/** What a trip was for. German tax rules treat each type differently. */
enum class TripType { BUSINESS, PRIVATE, COMMUTE }

/** How the trip entered the logbook. */
enum class TripSource {
    /** Typed by the user in the app. */
    MANUAL,

    /** Logged by an AI agent through an AppFunction. */
    AGENT,

    /** Recorded automatically by trip detection; needs a type and purpose afterwards. */
    AUTO_DETECTED,
}

/** Where an odometer reading came from. */
enum class OdometerSource {
    /** Read from the car (Android Auto Car App Library). */
    CAR,

    /** Carried on from the previous trip plus the measured distance. */
    CALCULATED,
}

/** Why a revision was written. */
enum class RevisionKind {
    /** The first version of an entry. */
    CREATED,

    /** Type, purpose and partner added to an automatically detected trip. */
    CLASSIFIED,

    /** A correction of an existing entry; needs a reason. */
    CORRECTED,

    /** The entry was cancelled; it stays in the logbook, marked as void. */
    VOIDED,
}

/**
 * The content of a trip at one point in time. Every change to a trip produces a new
 * [TripRevision] with the full content, so earlier versions are never lost.
 */
data class TripContent(
    val date: LocalDate,
    val startTime: String?,
    val endTime: String?,
    val startAddress: String?,
    val destination: String,
    val purpose: String,
    val businessPartner: String,
    /** null while an automatically detected trip waits for classification. */
    val type: TripType?,
    val distanceKm: Double,
    val odometerStart: Int,
    val odometerEnd: Int,
    val odometerSource: OdometerSource,
)

/**
 * One immutable row of the logbook. Revisions form a single hash chain across the whole
 * logbook: each one stores the hash of the revision before it, so a changed or deleted
 * row breaks the chain and [HashChain.verify] reports it.
 */
data class TripRevision(
    /** Position in the logbook, starting at 1, without gaps. */
    val seq: Long,
    /** The trip this revision belongs to. */
    val entryId: Long,
    /** 1 for the first version of a trip, then 2, 3, ... */
    val revision: Int,
    val kind: RevisionKind,
    val content: TripContent,
    val source: TripSource,
    /** Why the trip was corrected or voided; empty for CREATED and CLASSIFIED. */
    val reason: String,
    val createdAtMillis: Long,
    val prevHash: String,
    val hash: String,
)

/** Where a trip stands now. */
enum class TripStatus {
    /** Automatically detected; waits for type and purpose. */
    NEEDS_CLASSIFICATION,

    /** Complete and still within the correction window. */
    OPEN,

    /** Complete and past the correction window: read-only. */
    LOCKED,

    /** Cancelled; kept for the record, left out of totals. */
    VOID,
}

/** The current state of one trip: its latest revision plus history facts. */
data class Trip(
    val entryId: Long,
    val content: TripContent,
    val source: TripSource,
    val status: TripStatus,
    val revisionCount: Int,
    val firstCreatedAtMillis: Long,
    val lastChangedAtMillis: Long,
) {
    val isCountable: Boolean get() = status != TripStatus.VOID && content.type != null
}

/** Thrown when input from the user or an agent can't be written to the logbook. */
open class LogbookException(message: String) : IllegalArgumentException(message)

/** Thrown when a trip id doesn't exist. */
class TripNotFoundException(entryId: Long) : LogbookException("No trip with id $entryId.")
