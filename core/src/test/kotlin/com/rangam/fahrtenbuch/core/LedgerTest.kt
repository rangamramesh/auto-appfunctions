package com.rangam.fahrtenbuch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class LedgerTest {
    private val day = 24 * 60 * 60 * 1000L
    private val t0 = 1_797_800_000_000L // a fixed instant in December 2026
    private val today = LocalDate.of(2026, 12, 20)

    private fun content(
        km: Double = 42.0,
        type: TripType? = TripType.BUSINESS,
        purpose: String = "Client visit",
        partner: String = "Müller GmbH",
        destination: String = "Potsdam",
        odoStart: Int = 1000,
        date: LocalDate = today,
    ) = TripContent(
        date = date,
        startTime = "09:00",
        endTime = "09:45",
        startAddress = "Berlin",
        destination = destination,
        purpose = purpose,
        businessPartner = partner,
        type = type,
        distanceKm = km,
        odometerStart = odoStart,
        odometerEnd = odoStart + km.toInt(),
        odometerSource = OdometerSource.CALCULATED,
    )

    private inline fun expectLogbookError(
        contains: String,
        block: () -> Unit,
    ) {
        try {
            block()
            fail("Expected LogbookException containing '$contains'")
        } catch (e: LogbookException) {
            assertTrue("'${e.message}' should contain '$contains'", e.message!!.contains(contains))
        }
    }

    @Test
    fun createAppendsToChainAndVerifies() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(), TripSource.AGENT, t0)
        log += Ledger.create(log, content(km = 12.0, type = TripType.PRIVATE, purpose = "", partner = ""), TripSource.MANUAL, t0 + 1000)
        assertEquals(listOf(1L, 2L), log.map { it.seq })
        assertEquals(HashChain.GENESIS, log[0].prevHash)
        assertEquals(log[0].hash, log[1].prevHash)
        assertTrue(HashChain.verify(log).isIntact)
    }

    @Test
    fun businessTripNeedsPurposeAndPartner() {
        expectLogbookError("purpose") { Ledger.create(emptyList(), content(purpose = ""), TripSource.AGENT, t0) }
        expectLogbookError("business partner") { Ledger.create(emptyList(), content(partner = " "), TripSource.AGENT, t0) }
        expectLogbookError("greater than 0") { Ledger.create(emptyList(), content(km = 0.0), TripSource.AGENT, t0) }
        expectLogbookError("at most 2000") { Ledger.create(emptyList(), content(km = 2500.0), TripSource.AGENT, t0) }
    }

    @Test
    fun tamperingIsDetected() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(), TripSource.AGENT, t0)
        log += Ledger.create(log, content(km = 20.0, odoStart = 1042), TripSource.AGENT, t0 + 1000)
        log += Ledger.create(log, content(km = 30.0, odoStart = 1062), TripSource.AGENT, t0 + 2000)

        val edited = log.toMutableList().also { it[1] = it[1].copy(content = it[1].content.copy(distanceKm = 2.0)) }
        val report = HashChain.verify(edited)
        assertFalse(report.isIntact)
        assertEquals(2L, report.firstBrokenSeq)

        val deleted = log.filterNot { it.seq == 2L }
        assertEquals(2L, HashChain.verify(deleted).firstBrokenSeq)
    }

    @Test
    fun correctionKeepsHistoryAndNeedsReason() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(), TripSource.MANUAL, t0)
        expectLogbookError("reason") { Ledger.correct(log, 1, content(destination = "Potsdam Mitte"), "", t0 + day) }
        log += Ledger.correct(log, 1, content(destination = "Potsdam Mitte"), "Typo", t0 + day)

        val trip = Ledger.currentTrips(log, t0 + day).single()
        assertEquals("Potsdam Mitte", trip.content.destination)
        assertEquals(2, trip.revisionCount)
        assertEquals("Potsdam", log.first().content.destination) // the original is still there
        assertTrue(HashChain.verify(log).isIntact)
    }

    @Test
    fun entriesLockAfterTheCorrectionWindow() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(), TripSource.MANUAL, t0)
        val later = t0 + 8 * day
        assertEquals(TripStatus.LOCKED, Ledger.currentTrips(log, later).single().status)
        expectLogbookError("locked") { Ledger.correct(log, 1, content(destination = "X"), "Late fix", later) }
        expectLogbookError("locked") { Ledger.void(log, 1, "Duplicate", later) }
    }

    @Test
    fun voidedTripsStayButDontCount() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(), TripSource.MANUAL, t0)
        log += Ledger.void(log, 1, "Logged twice", t0 + 1000)
        val trips = Ledger.currentTrips(log, t0 + 2000)
        assertEquals(TripStatus.VOID, trips.single().status)
        assertEquals(0, Reports.totals(trips, YearMonth.of(2026, 12)).tripCount)
        expectLogbookError("already cancelled") { Ledger.void(log, 1, "Again", t0 + 3000) }
    }

    @Test
    fun detectedTripIsPendingUntilClassified() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(type = null, purpose = "", partner = ""), TripSource.AUTO_DETECTED, t0)
        assertEquals(TripStatus.NEEDS_CLASSIFICATION, Ledger.currentTrips(log, t0).single().status)
        assertEquals(1, Reports.totals(Ledger.currentTrips(log, t0), YearMonth.of(2026, 12)).pendingCount)

        expectLogbookError("business partner") {
            Ledger.classify(log, 1, TripType.BUSINESS, "Client visit", "", null, t0 + 1000)
        }
        log += Ledger.classify(log, 1, TripType.BUSINESS, "Client visit", "Müller GmbH", null, t0 + 1000)
        val trip = Ledger.currentTrips(log, t0 + 1000).single()
        assertEquals(TripStatus.OPEN, trip.status)
        assertEquals(TripSource.AUTO_DETECTED, trip.source)
        expectLogbookError("already classified") {
            Ledger.classify(log, 1, TripType.PRIVATE, "", "", null, t0 + 2000)
        }
    }

    @Test
    fun onlyDetectedTripsMayBeUnclassified() {
        expectLogbookError("tripType is required") {
            Ledger.create(emptyList(), content(type = null), TripSource.AGENT, t0)
        }
    }

    @Test
    fun odometerPrefersCarReadings() {
        assertEquals(Triple(500, 543, OdometerSource.CALCULATED), Ledger.odometerFor(500, 42.2, null, null))
        assertEquals(Triple(48_000, 48_042, OdometerSource.CAR), Ledger.odometerFor(500, 42.2, 48_000, 48_042))
        assertEquals(OdometerSource.CALCULATED, Ledger.odometerFor(500, 42.2, 48_050, 48_000).third)
    }

    @Test
    fun tripDatesMustBePrompt() {
        assertEquals(today, Ledger.parseTripDate(null, today))
        expectLogbookError("future") { Ledger.parseTripDate("2026-12-24", today) }
        expectLogbookError("promptly") { Ledger.parseTripDate("2026-12-01", today) }
    }

    @Test
    fun csvHasTaxFieldsAndChecksum() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(destination = "Potsdam; Am Kanal"), TripSource.AGENT, t0)
        val trips = Ledger.currentTrips(log, t0)
        val report = HashChain.verify(log)
        val csv = Reports.toCsv(trips, YearMonth.of(2026, 12), report, ZoneId.of("Europe/Berlin")).lines()
        assertTrue(csv[0].contains("Geschäftspartner"))
        assertTrue(csv[1].startsWith("2026-12-20;09:00;09:45;1000;1042;Berechnet;42,0;Berlin;\"Potsdam; Am Kanal\";Client visit;Müller GmbH;Dienstlich;"))
        assertTrue(csv.last { it.isNotBlank() }.contains(report.headHash))
    }

    @Test
    fun yearExportCoversAllMonthsWithTotals() {
        val log = mutableListOf<TripRevision>()
        log += Ledger.create(log, content(date = LocalDate.of(2026, 11, 3)), TripSource.MANUAL, t0)
        log += Ledger.create(log, content(), TripSource.MANUAL, t0)
        val trips = Ledger.currentTrips(log, t0)
        val year = Reports.parsePeriod("2026", YearMonth.of(2026, 12))
        assertEquals("2026", year.label)
        val csv = Reports.toCsv(trips, year, HashChain.verify(log), ZoneId.of("Europe/Berlin")).lines()
        assertEquals(2, csv.count { it.startsWith("2026-") })
        assertTrue(csv.any { it.startsWith("# Summe: 84,0 km") })
        assertEquals(1, Reports.rows(trips, Reports.parsePeriod("2026-11", YearMonth.of(2026, 12)), ZoneId.of("UTC")).size)
        try {
            Reports.parsePeriod("last year", YearMonth.of(2026, 12))
            fail("expected LogbookException")
        } catch (e: LogbookException) {
            // expected
        }
    }

    @Test
    fun distanceTrackerFiltersNoise() {
        val tracker = DistanceTracker()
        // ~111 m per 0.001 degree of latitude
        assertTrue(tracker.add(GpsPoint(52.5000, 13.4000, 10f, 0)))
        assertFalse(tracker.add(GpsPoint(52.5010, 13.4000, 80f, 10_000))) // inaccurate
        assertFalse(tracker.add(GpsPoint(52.50002, 13.4000, 5f, 20_000))) // jitter
        assertTrue(tracker.add(GpsPoint(52.5010, 13.4000, 5f, 30_000)))
        assertFalse(tracker.add(GpsPoint(52.6000, 13.4000, 5f, 31_000))) // 11 km in 1 s
        assertTrue(tracker.add(GpsPoint(52.5020, 13.4000, 5f, 40_000)))
        assertEquals(222.0, tracker.meters, 2.0)
        assertNull(null)
    }
}
