package com.rangam.fahrtenbuch.core

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Kilometre totals for one month, counting only classified trips that aren't void. */
data class MonthTotals(
    val month: YearMonth,
    val tripCount: Int,
    val pendingCount: Int,
    val totalKm: Double,
    val businessKm: Double,
    val privateKm: Double,
    val commuteKm: Double,
) {
    val businessSharePercent: Int
        get() = if (totalKm == 0.0) 0 else (businessKm / totalKm * 100).roundToInt()
}

object Reports {
    fun parseMonth(
        month: String?,
        default: YearMonth,
    ): YearMonth {
        if (month.isNullOrBlank()) return default
        return try {
            YearMonth.parse(month.trim())
        } catch (e: Exception) {
            throw LogbookException("month must look like 2026-12, got '$month'.")
        }
    }

    fun round1(km: Double): Double = Math.round(km * 10) / 10.0

    /** German number format with one decimal, e.g. 42,5. */
    fun formatKm(km: Double): String = String.format(Locale.GERMANY, "%.1f", km)

    fun totals(
        trips: List<Trip>,
        month: YearMonth,
    ): MonthTotals {
        val inMonth = trips.filter { YearMonth.from(it.content.date) == month }
        val counted = inMonth.filter { it.isCountable }
        fun sum(type: TripType) = round1(counted.filter { it.content.type == type }.sumOf { it.content.distanceKm })
        return MonthTotals(
            month = month,
            tripCount = counted.size,
            pendingCount = inMonth.count { it.status == TripStatus.NEEDS_CLASSIFICATION },
            totalKm = round1(counted.sumOf { it.content.distanceKm }),
            businessKm = sum(TripType.BUSINESS),
            privateKm = sum(TripType.PRIVATE),
            commuteKm = sum(TripType.COMMUTE),
        )
    }

    /**
     * The month as CSV with the fields a German tax office expects, plus each trip's revision
     * count and status, and the chain's head hash so a later copy can be compared.
     * Void trips are listed and marked; they don't count towards totals.
     */
    fun toCsv(
        trips: List<Trip>,
        month: YearMonth,
        integrity: IntegrityReport,
        zone: ZoneId,
    ): String {
        val rows =
            trips
                .filter { YearMonth.from(it.content.date) == month }
                .sortedWith(compareBy({ it.content.date }, { it.content.odometerStart }))
        val stamp = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        return buildString {
            appendLine(
                "Datum;Abfahrt;Ankunft;Km-Stand Beginn;Km-Stand Ende;Km-Quelle;Gefahrene Km;Start;Reiseziel;" +
                    "Zweck;Geschäftspartner;Art;Status;Versionen;Erfasst am",
            )
            for (t in rows) {
                val c = t.content
                appendLine(
                    listOf(
                        c.date.toString(),
                        c.startTime.orEmpty(),
                        c.endTime.orEmpty(),
                        c.odometerStart.toString(),
                        c.odometerEnd.toString(),
                        if (c.odometerSource == OdometerSource.CAR) "Fahrzeug" else "Berechnet",
                        formatKm(c.distanceKm),
                        field(c.startAddress.orEmpty()),
                        field(c.destination),
                        field(c.purpose),
                        field(c.businessPartner),
                        when (c.type) {
                            TripType.BUSINESS -> "Dienstlich"
                            TripType.PRIVATE -> "Privat"
                            TripType.COMMUTE -> "Arbeitsweg"
                            null -> "Offen"
                        },
                        when (t.status) {
                            TripStatus.VOID -> "Storniert"
                            TripStatus.NEEDS_CLASSIFICATION -> "Unvollständig"
                            TripStatus.LOCKED -> "Festgeschrieben"
                            TripStatus.OPEN -> "Offen für Korrektur"
                        },
                        t.revisionCount.toString(),
                        stamp.format(Instant.ofEpochMilli(t.firstCreatedAtMillis).atZone(zone)),
                    ).joinToString(";"),
                )
            }
            appendLine()
            appendLine(
                "# Integrität;${if (integrity.isIntact) "OK" else "FEHLER"};" +
                    "${integrity.revisionsChecked} Einträge geprüft;Prüfsumme ${integrity.headHash}",
            )
        }
    }

    private fun field(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
