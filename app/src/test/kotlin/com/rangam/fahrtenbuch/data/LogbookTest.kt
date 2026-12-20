package com.rangam.fahrtenbuch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LogbookTest {
    private val today = LocalDate.of(2026, 12, 20)

    private fun trip(
        id: Long,
        day: Int,
        type: TripType,
        km: Double,
        start: Int,
        destination: String = "Potsdam",
    ) = Trip(id, LocalDate.of(2026, 12, day), destination, "Client visit", type, km, start, start + km.toInt(), TripSource.MANUAL, 0)

    @Test
    fun validate_acceptsBusinessTripAndIgnoresCase() {
        assertEquals(TripType.BUSINESS, Logbook.validate(42.0, "Potsdam", "Client visit", "business"))
        assertEquals(TripType.PRIVATE, Logbook.validate(5.0, "Gym", "", "PRIVATE"))
    }

    @Test
    fun validate_rejectsBadInputWithMessageForTheAgent() {
        assertThrows(InvalidTripException::class.java) { Logbook.validate(0.0, "Potsdam", "x", "BUSINESS") }
        assertThrows(InvalidTripException::class.java) { Logbook.validate(2500.0, "Potsdam", "x", "BUSINESS") }
        assertThrows(InvalidTripException::class.java) { Logbook.validate(10.0, " ", "x", "BUSINESS") }
        assertThrows(InvalidTripException::class.java) { Logbook.validate(10.0, "Potsdam", "x", "HOLIDAY") }
        val e = assertThrows(InvalidTripException::class.java) { Logbook.validate(10.0, "Potsdam", "", "BUSINESS") }
        assertTrue(e.message!!.contains("purpose"))
    }

    @Test
    fun parseMonthAndDate_defaultToTodayAndRefuseFuture() {
        assertEquals(YearMonth.of(2026, 12), Logbook.parseMonth(null, today))
        assertEquals(YearMonth.of(2026, 11), Logbook.parseMonth("2026-11", today))
        assertEquals(today, Logbook.parseDate("", today))
        assertThrows(InvalidTripException::class.java) { Logbook.parseMonth("Dec", today) }
        assertThrows(InvalidTripException::class.java) { Logbook.parseDate("2026-12-24", today) }
    }

    @Test
    fun totals_splitByTypeAndMonth() {
        val trips =
            listOf(
                trip(1, 2, TripType.BUSINESS, 60.0, 1000),
                trip(2, 3, TripType.PRIVATE, 20.0, 1060),
                trip(3, 4, TripType.COMMUTE, 20.0, 1080),
            )
        val totals = Logbook.totals(trips, YearMonth.of(2026, 12))
        assertEquals(3, totals.tripCount)
        assertEquals(100.0, totals.totalKm, 0.001)
        assertEquals(60, totals.businessSharePercent)
        assertEquals(0, Logbook.totals(trips, YearMonth.of(2026, 11)).tripCount)
    }

    @Test
    fun nextOdometer_continuesFromLastTrip() {
        assertEquals(500, Logbook.nextOdometer(emptyList(), 500))
        assertEquals(1060, Logbook.nextOdometer(listOf(trip(1, 2, TripType.BUSINESS, 60.0, 1000)), 500))
    }

    @Test
    fun toCsv_usesGermanColumnsAndQuotesSemicolons() {
        val csv =
            Logbook.toCsv(
                listOf(trip(1, 2, TripType.BUSINESS, 42.5, 1000, destination = "Potsdam; Am Kanal")),
                YearMonth.of(2026, 12),
            )
        val lines = csv.trim().lines()
        assertEquals("Datum;Km-Stand Beginn;Km-Stand Ende;Gefahrene Km;Reiseziel;Zweck;Art", lines[0])
        assertEquals("2026-12-02;1000;1042;42,5;\"Potsdam; Am Kanal\";Client visit;Dienstlich", lines[1])
    }
}
