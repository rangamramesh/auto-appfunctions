package com.rangam.fahrtenbuch.data

import java.time.LocalDate

/** A few realistic Berlin-area trips so the app doesn't start empty in a demo. */
object DemoData {
    const val START_ODOMETER = 48_210

    fun trips(today: LocalDate): List<Trip> {
        val seeds =
            listOf(
                Seed(9, "Wolfsburg, Berliner Ring 2", "Project workshop", TripType.BUSINESS, 228.0),
                Seed(8, "Berlin-Mitte, Office", "Commute", TripType.COMMUTE, 14.5),
                Seed(6, "IKEA Tempelhof", "Shopping", TripType.PRIVATE, 11.2),
                Seed(4, "Potsdam, Babelsberg Studio", "Client visit", TripType.BUSINESS, 38.4),
                Seed(2, "BER Airport", "Business trip to Munich", TripType.BUSINESS, 27.9),
                Seed(1, "Berlin-Mitte, Office", "Commute", TripType.COMMUTE, 14.5),
            )
        var odometer = START_ODOMETER
        return seeds.mapIndexed { index, s ->
            val start = odometer
            odometer += kotlin.math.ceil(s.km).toInt()
            Trip(
                id = index + 1L,
                date = today.minusDays(s.daysAgo.toLong()),
                destination = s.destination,
                purpose = s.purpose,
                type = s.type,
                distanceKm = s.km,
                odometerStart = start,
                odometerEnd = odometer,
                source = TripSource.MANUAL,
                createdAtMillis = 0L,
            )
        }
    }

    private data class Seed(
        val daysAgo: Int,
        val destination: String,
        val purpose: String,
        val type: TripType,
        val km: Double,
    )
}
