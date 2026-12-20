package com.rangam.fahrtenbuch.appfunctions

import androidx.appfunctions.AppFunctionSerializable
import com.rangam.fahrtenbuch.core.IntegrityReport
import com.rangam.fahrtenbuch.core.MonthTotals
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.Trip

/** A trip in the logbook, as returned to an agent. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LoggedTrip(
    /** Id of the trip; pass it to classifyTrip. */
    val id: Long,
    /** Date of the trip, formatted YYYY-MM-DD. */
    val date: String,
    /** Where the drive started, if known. */
    val startAddress: String,
    /** Where the user drove to. */
    val destination: String,
    /** Why the user drove there. */
    val purpose: String,
    /** The business partner visited, for business trips. */
    val businessPartner: String,
    /** BUSINESS, PRIVATE or COMMUTE, or an empty string while the trip waits for classification. */
    val tripType: String,
    /** Distance driven in kilometres. */
    val distanceKm: Double,
    /** Odometer reading at the start of the trip. */
    val odometerStart: Int,
    /** Odometer reading at the end of the trip. */
    val odometerEnd: Int,
    /** NEEDS_CLASSIFICATION, OPEN, LOCKED or VOID. */
    val status: String,
    /** A short sentence the agent can read out to confirm what happened. */
    val confirmation: String,
)

/** A drive recorded automatically that still needs a type and purpose. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class PendingTrip(
    /** Id of the trip; pass it to classifyTrip. */
    val id: Long,
    /** Date of the drive, formatted YYYY-MM-DD. */
    val date: String,
    /** Start time, formatted HH:mm. */
    val startTime: String,
    /** End time, formatted HH:mm. */
    val endTime: String,
    /** Where the drive started, as an address. */
    val startAddress: String,
    /** Where the drive ended, as an address. */
    val destination: String,
    /** Distance driven in kilometres. */
    val distanceKm: Double,
    /** A sentence the agent can use to ask the user about this drive. */
    val question: String,
)

/** Kilometre totals for one month of the logbook. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class MonthSummary(
    /** The month, formatted YYYY-MM. */
    val month: String,
    /** Number of complete trips counted in the month. */
    val tripCount: Int,
    /** Drives that still need a type and purpose; they are not counted yet. */
    val pendingCount: Int,
    /** All kilometres of counted trips. */
    val totalKm: Double,
    /** Kilometres driven for business. */
    val businessKm: Double,
    /** Kilometres driven privately. */
    val privateKm: Double,
    /** Kilometres driven between home and work. */
    val commuteKm: Double,
    /** Business share of all kilometres, from 0 to 100. */
    val businessSharePercent: Int,
)

/** A month or year of the logbook exported for payroll, an accountant or the tax office. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LogbookExport(
    /** The period that was exported: YYYY-MM for a month, YYYY for a year. */
    val period: String,
    /** CSV or PDF. */
    val format: String,
    /** Name of the exported file. */
    val fileName: String,
    /** Where the user can find the file on the phone, for example "Download/Fahrtenbuch/fahrtenbuch-2026.pdf". Empty if it couldn't be saved there. */
    val savedTo: String,
    /** Number of trips in the file, including cancelled ones, which are marked. */
    val tripCount: Int,
    /** Drives in the period that still need a purpose; they are marked as incomplete in the file. */
    val pendingCount: Int,
    /** The kilometre totals as one German sentence, as printed in the file. */
    val totals: String,
    /** Whether the logbook's hash chain was intact when exporting. */
    val integrityOk: Boolean,
    /** The checksum printed at the end of the file. */
    val checksum: String,
)

/** Result of checking that no logbook entry was changed or deleted. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class IntegrityResult(
    /** True when every entry is unchanged and in order. */
    val intact: Boolean,
    /** Number of stored entries checked. */
    val entriesChecked: Int,
    /** A sentence describing the result. */
    val message: String,
)

internal fun Trip.toLoggedTrip(confirmation: String): LoggedTrip =
    LoggedTrip(
        id = entryId,
        date = content.date.toString(),
        startAddress = content.startAddress.orEmpty(),
        destination = content.destination,
        purpose = content.purpose,
        businessPartner = content.businessPartner,
        tripType = content.type?.name.orEmpty(),
        distanceKm = content.distanceKm,
        odometerStart = content.odometerStart,
        odometerEnd = content.odometerEnd,
        status = status.name,
        confirmation = confirmation,
    )

internal fun Trip.toPendingTrip(): PendingTrip =
    PendingTrip(
        id = entryId,
        date = content.date.toString(),
        startTime = content.startTime.orEmpty(),
        endTime = content.endTime.orEmpty(),
        startAddress = content.startAddress.orEmpty(),
        destination = content.destination,
        distanceKm = content.distanceKm,
        question =
            "On ${content.date} at ${content.startTime.orEmpty()} you drove ${Reports.formatKm(content.distanceKm)} km " +
                "to ${content.destination}. Was it business, private or your commute, and what was it for?",
    )

internal fun MonthTotals.toMonthSummary(): MonthSummary =
    MonthSummary(
        month = month.toString(),
        tripCount = tripCount,
        pendingCount = pendingCount,
        totalKm = totalKm,
        businessKm = businessKm,
        privateKm = privateKm,
        commuteKm = commuteKm,
        businessSharePercent = businessSharePercent,
    )

internal fun IntegrityReport.toResult(): IntegrityResult = IntegrityResult(isIntact, revisionsChecked, message)
