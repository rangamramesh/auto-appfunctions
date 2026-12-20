package com.rangam.fahrtenbuch.appfunctions

import androidx.appfunctions.AppFunctionSerializable
import com.rangam.fahrtenbuch.data.MonthTotals
import com.rangam.fahrtenbuch.data.Trip

/** A trip in the logbook, as returned to an agent. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LoggedTrip(
    /** Unique id of the trip in the logbook. */
    val id: Long,
    /** Date of the trip, formatted YYYY-MM-DD. */
    val date: String,
    /** Where the user drove to. */
    val destination: String,
    /** Why the user drove there. */
    val purpose: String,
    /** BUSINESS, PRIVATE or COMMUTE. */
    val tripType: String,
    /** Distance driven in kilometres. */
    val distanceKm: Double,
    /** Odometer reading at the start of the trip. */
    val odometerStart: Int,
    /** Odometer reading at the end of the trip. */
    val odometerEnd: Int,
    /** A short sentence the agent can read out to confirm the entry. */
    val confirmation: String,
)

/** Kilometre totals for one month of the logbook. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class MonthSummary(
    /** The month, formatted YYYY-MM. */
    val month: String,
    /** Number of trips logged in the month. */
    val tripCount: Int,
    /** All kilometres driven in the month. */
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

/** A month of the logbook exported as CSV for the tax office or an accountant. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LogbookExport(
    /** The month that was exported, formatted YYYY-MM. */
    val month: String,
    /** Name of the CSV file saved in the app. */
    val fileName: String,
    /** Number of trips in the file. */
    val tripCount: Int,
    /** The CSV content, separated by semicolons, with German column names. */
    val csv: String,
)

internal fun Trip.toLoggedTrip(): LoggedTrip =
    LoggedTrip(
        id = id,
        date = date.toString(),
        destination = destination,
        purpose = purpose,
        tripType = type.name,
        distanceKm = distanceKm,
        odometerStart = odometerStart,
        odometerEnd = odometerEnd,
        confirmation = "Logged ${com.rangam.fahrtenbuch.data.Logbook.formatKm(distanceKm)} km to $destination " +
            "(${type.name.lowercase()}) on $date.",
    )

internal fun MonthTotals.toMonthSummary(): MonthSummary =
    MonthSummary(
        month = month.toString(),
        tripCount = tripCount,
        totalKm = totalKm,
        businessKm = businessKm,
        privateKm = privateKm,
        commuteKm = commuteKm,
        businessSharePercent = businessSharePercent,
    )
