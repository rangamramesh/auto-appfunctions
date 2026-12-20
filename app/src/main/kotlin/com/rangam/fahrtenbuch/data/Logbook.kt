package com.rangam.fahrtenbuch.data

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

/** What a trip was for. German tax rules treat each type differently. */
enum class TripType { BUSINESS, PRIVATE, COMMUTE }

/** Who created the trip: the user in the app, or an AI agent through an AppFunction. */
enum class TripSource { MANUAL, AGENT }

/** One row of the vehicle logbook (Fahrtenbuch). */
data class Trip(
    val id: Long,
    val date: LocalDate,
    val destination: String,
    val purpose: String,
    val type: TripType,
    val distanceKm: Double,
    val odometerStart: Int,
    val odometerEnd: Int,
    val source: TripSource,
    val createdAtMillis: Long,
)

/** Totals for one month. */
data class MonthTotals(
    val month: YearMonth,
    val tripCount: Int,
    val totalKm: Double,
    val businessKm: Double,
    val privateKm: Double,
    val commuteKm: Double,
) {
    /** Share of business kilometres, 0–100. */
    val businessSharePercent: Int
        get() = if (totalKm == 0.0) 0 else (businessKm / totalKm * 100).roundToInt()
}

/** Thrown when input from the user or an agent can't be logged. */
class InvalidTripException(message: String) : IllegalArgumentException(message)

/** Pure logbook rules, kept free of Android types so they can be unit tested on the JVM. */
object Logbook {
    const val MAX_TRIP_KM = 2000.0

    /** Checks input and returns the trip type, or throws [InvalidTripException] explaining why. */
    fun validate(
        distanceKm: Double,
        destination: String,
        purpose: String,
        tripType: String,
    ): TripType {
        if (distanceKm.isNaN() || distanceKm <= 0.0) {
            throw InvalidTripException("distanceKm must be greater than 0, got $distanceKm.")
        }
        if (distanceKm > MAX_TRIP_KM) {
            throw InvalidTripException("distanceKm must be at most ${MAX_TRIP_KM.toInt()} km, got $distanceKm.")
        }
        if (destination.isBlank()) {
            throw InvalidTripException("destination cannot be empty. Ask the user where they drove.")
        }
        val type =
            TripType.entries.firstOrNull { it.name.equals(tripType.trim(), ignoreCase = true) }
                ?: throw InvalidTripException("tripType must be BUSINESS, PRIVATE or COMMUTE, got '$tripType'.")
        if (type == TripType.BUSINESS && purpose.isBlank()) {
            throw InvalidTripException("Business trips need a purpose, e.g. 'Client visit'. Ask the user for it.")
        }
        return type
    }

    /** Parses "YYYY-MM"; null or blank means the month of [today]. */
    fun parseMonth(
        month: String?,
        today: LocalDate,
    ): YearMonth {
        if (month.isNullOrBlank()) return YearMonth.from(today)
        return try {
            YearMonth.parse(month.trim())
        } catch (e: Exception) {
            throw InvalidTripException("month must look like 2026-12, got '$month'.")
        }
    }

    /** Parses "YYYY-MM-DD"; null or blank means [today]. Dates in the future are refused. */
    fun parseDate(
        date: String?,
        today: LocalDate,
    ): LocalDate {
        if (date.isNullOrBlank()) return today
        val parsed =
            try {
                LocalDate.parse(date.trim())
            } catch (e: Exception) {
                throw InvalidTripException("date must look like 2026-12-20, got '$date'.")
            }
        if (parsed.isAfter(today)) throw InvalidTripException("date $parsed is in the future.")
        return parsed
    }

    /** The odometer reading after the last trip, or [startOdometer] for an empty logbook. */
    fun nextOdometer(
        trips: List<Trip>,
        startOdometer: Int,
    ): Int = trips.maxOfOrNull { it.odometerEnd } ?: startOdometer

    fun totals(
        trips: List<Trip>,
        month: YearMonth,
    ): MonthTotals {
        val inMonth = trips.filter { YearMonth.from(it.date) == month }
        fun sum(type: TripType) = round1(inMonth.filter { it.type == type }.sumOf { it.distanceKm })
        return MonthTotals(
            month = month,
            tripCount = inMonth.size,
            totalKm = round1(inMonth.sumOf { it.distanceKm }),
            businessKm = sum(TripType.BUSINESS),
            privateKm = sum(TripType.PRIVATE),
            commuteKm = sum(TripType.COMMUTE),
        )
    }

    /**
     * The month's trips as CSV with the columns a German tax office expects in a Fahrtenbuch:
     * date, odometer at start and end, distance, destination, purpose and trip type.
     */
    fun toCsv(
        trips: List<Trip>,
        month: YearMonth,
    ): String {
        val rows =
            trips
                .filter { YearMonth.from(it.date) == month }
                .sortedWith(compareBy({ it.date }, { it.odometerStart }))
        return buildString {
            appendLine("Datum;Km-Stand Beginn;Km-Stand Ende;Gefahrene Km;Reiseziel;Zweck;Art")
            for (t in rows) {
                appendLine(
                    listOf(
                        t.date.toString(),
                        t.odometerStart.toString(),
                        t.odometerEnd.toString(),
                        formatKm(t.distanceKm),
                        csvField(t.destination),
                        csvField(t.purpose),
                        when (t.type) {
                            TripType.BUSINESS -> "Dienstlich"
                            TripType.PRIVATE -> "Privat"
                            TripType.COMMUTE -> "Arbeitsweg"
                        },
                    ).joinToString(";"),
                )
            }
        }
    }

    /** Rounds to one decimal so sums don't show floating-point noise like 334.49999. */
    fun round1(km: Double): Double = Math.round(km * 10) / 10.0

    /** German number format with one decimal, e.g. 42,5. */
    fun formatKm(km: Double): String = String.format(Locale.GERMANY, "%.1f", km)

    private fun csvField(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
