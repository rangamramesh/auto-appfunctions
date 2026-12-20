package com.rangam.fahrtenbuch.core

import java.time.Instant
import java.time.LocalDate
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

/** The dates an export covers: one month or one calendar year. */
data class Period(
    val start: LocalDate,
    val endInclusive: LocalDate,
    /** "2026-12" for a month, "2026" for a year; used in file names. */
    val label: String,
) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)

    companion object {
        fun month(month: YearMonth) = Period(month.atDay(1), month.atEndOfMonth(), month.toString())

        fun year(year: Int) = Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), year.toString())
    }
}

/** Kilometres per trip type over any period. */
data class PeriodTotals(
    val tripCount: Int,
    val pendingCount: Int,
    val totalKm: Double,
    val businessKm: Double,
    val privateKm: Double,
    val commuteKm: Double,
)

object Reports {
    val CSV_HEADER =
        listOf(
            "Datum", "Abfahrt", "Ankunft", "Km-Stand Beginn", "Km-Stand Ende", "Km-Quelle", "Gefahrene Km", "Start",
            "Reiseziel", "Zweck", "Geschäftspartner", "Art", "Status", "Versionen", "Erfasst am",
        )

    /** Accepts a month (2026-12) or a year (2026); empty means [defaultMonth]. */
    fun parsePeriod(
        text: String?,
        defaultMonth: YearMonth,
    ): Period {
        if (text.isNullOrBlank()) return Period.month(defaultMonth)
        val t = text.trim()
        if (t.length == 4 && t.all { it.isDigit() }) {
            val year = t.toInt()
            if (year in 2000..2100) return Period.year(year)
        }
        return try {
            Period.month(YearMonth.parse(t))
        } catch (e: Exception) {
            throw LogbookException("Give a month like 2026-12 or a year like 2026, got '$text'.")
        }
    }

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

    fun periodTotals(
        trips: List<Trip>,
        period: Period,
    ): PeriodTotals {
        val inPeriod = trips.filter { it.content.date in period }
        val counted = inPeriod.filter { it.isCountable }
        fun sum(type: TripType) = round1(counted.filter { it.content.type == type }.sumOf { it.content.distanceKm })
        return PeriodTotals(
            tripCount = counted.size,
            pendingCount = inPeriod.count { it.status == TripStatus.NEEDS_CLASSIFICATION },
            totalKm = round1(counted.sumOf { it.content.distanceKm }),
            businessKm = sum(TripType.BUSINESS),
            privateKm = sum(TripType.PRIVATE),
            commuteKm = sum(TripType.COMMUTE),
        )
    }

    /**
     * One row per trip in [period], in [CSV_HEADER] order, unescaped: the fields a German tax
     * office expects plus each trip's status and revision count. Void trips are listed and
     * marked; they don't count towards totals.
     */
    fun rows(
        trips: List<Trip>,
        period: Period,
        zone: ZoneId,
    ): List<List<String>> {
        val stamp = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        return trips
            .filter { it.content.date in period }
            .sortedWith(compareBy({ it.content.date }, { it.content.odometerStart }))
            .map { t ->
                val c = t.content
                listOf(
                    c.date.toString(),
                    c.startTime.orEmpty(),
                    c.endTime.orEmpty(),
                    c.odometerStart.toString(),
                    c.odometerEnd.toString(),
                    if (c.odometerSource == OdometerSource.CAR) "Fahrzeug" else "Berechnet",
                    formatKm(c.distanceKm),
                    c.startAddress.orEmpty(),
                    c.destination,
                    c.purpose,
                    c.businessPartner,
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
                )
            }
    }

    fun totalsLine(totals: PeriodTotals): String =
        "Summe: ${formatKm(totals.totalKm)} km, davon dienstlich ${formatKm(totals.businessKm)} km, " +
            "privat ${formatKm(totals.privateKm)} km, Arbeitsweg ${formatKm(totals.commuteKm)} km" +
            if (totals.pendingCount > 0) " (${totals.pendingCount} Fahrten unvollständig)" else ""

    fun integrityLine(integrity: IntegrityReport): String =
        "Integrität: ${if (integrity.isIntact) "OK" else "FEHLER"}, ${integrity.revisionsChecked} Einträge geprüft, " +
            "Prüfsumme ${integrity.headHash}"

    /** The period as CSV, ending with the totals and the chain's head hash. */
    fun toCsv(
        trips: List<Trip>,
        period: Period,
        integrity: IntegrityReport,
        zone: ZoneId,
    ): String =
        buildString {
            appendLine(CSV_HEADER.joinToString(";"))
            rows(trips, period, zone).forEach { appendLine(it.joinToString(";") { v -> field(v) }) }
            appendLine()
            appendLine("# " + field(totalsLine(periodTotals(trips, period))))
            appendLine("# " + field(integrityLine(integrity)))
        }

    fun toCsv(
        trips: List<Trip>,
        month: YearMonth,
        integrity: IntegrityReport,
        zone: ZoneId,
    ): String = toCsv(trips, Period.month(month), integrity, zone)

    private fun field(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
