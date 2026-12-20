package com.rangam.fahrtenbuch.appfunctions

import android.util.Log
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.rangam.fahrtenbuch.FahrtenbuchApp
import com.rangam.fahrtenbuch.data.InvalidTripException
import com.rangam.fahrtenbuch.data.Logbook
import com.rangam.fahrtenbuch.data.TripRepository
import com.rangam.fahrtenbuch.data.TripSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * The functions this app offers to AI agents such as Gemini.
 *
 * The AppFunctions KSP compiler generates the concrete `TripAppFunctionService` (declared in the
 * manifest) and `trip_app_function_service.xml` from this class. The KDoc below is what the agent
 * reads to decide when to call each function and what to pass, so it's written for the agent.
 */
@RequiresApi(36)
@AppFunctionServiceEntryPoint(
    serviceName = "TripAppFunctionService",
    appFunctionXmlFileName = "trip_app_function_service",
)
abstract class BaseTripAppFunctionService : AppFunctionService() {
    private val repository: TripRepository
        get() = (application as FahrtenbuchApp).tripRepository

    /**
     * Logs a car trip in the user's vehicle logbook (Fahrtenbuch).
     * Use this when the user says they drove somewhere, for example "Log 42 km to the client in Potsdam".
     *
     * @param distanceKm Kilometres driven. Must be greater than 0 and at most 2000.
     * @param destination Where the user drove to, for example "Potsdam, Am Kanal 12".
     * @param purpose Why the user drove there, for example "Client visit". Required for BUSINESS trips.
     * @param tripType BUSINESS, PRIVATE or COMMUTE. Defaults to BUSINESS. If unclear, ask the user.
     * @param date Day of the trip as YYYY-MM-DD. Leave empty for today. Must not be in the future.
     * @return The logged trip, including odometer readings and a confirmation sentence.
     * @throws AppFunctionInvalidArgumentException If an argument is invalid. The message says what to ask the user.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun logTrip(
        distanceKm: Double,
        destination: String,
        purpose: String = "",
        tripType: String = "BUSINESS",
        date: String? = null,
    ): LoggedTrip =
        withInvalidArgumentMapping("logTrip") {
            Log.i(TAG, "logTrip ← distanceKm=$distanceKm destination=\"$destination\" purpose=\"$purpose\" tripType=$tripType date=$date")
            val type = Logbook.validate(distanceKm, destination, purpose, tripType)
            val day = Logbook.parseDate(date, LocalDate.now())
            Log.d(TAG, "logTrip   validated: type=$type day=$day")
            repository
                .addTrip(
                    date = day,
                    destination = destination,
                    purpose = purpose,
                    type = type,
                    distanceKm = distanceKm,
                    source = TripSource.AGENT,
                ).toLoggedTrip()
                .also { Log.i(TAG, "logTrip → saved id=${it.id} odometer ${it.odometerStart}→${it.odometerEnd}: ${it.confirmation}") }
        }

    /**
     * Returns kilometre totals for one month: all trips, business, private and commute, plus the
     * business share. Use this when the user asks how much they drove or how much was for work.
     *
     * @param month The month as YYYY-MM, for example "2026-12". Leave empty for the current month.
     * @return The totals for that month.
     * @throws AppFunctionInvalidArgumentException If month isn't in the YYYY-MM format.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getMonthSummary(month: String? = null): MonthSummary =
        withInvalidArgumentMapping("getMonthSummary") {
            Log.i(TAG, "getMonthSummary ← month=$month")
            repository.ensureLoaded()
            val ym = Logbook.parseMonth(month, LocalDate.now())
            Logbook.totals(repository.trips.value, ym).toMonthSummary()
                .also { Log.i(TAG, "getMonthSummary → ${it.tripCount} trips, ${it.totalKm} km, ${it.businessSharePercent}% business") }
        }

    /**
     * Exports one month of the logbook as a CSV file in the format a German tax office expects
     * (date, odometer readings, distance, destination, purpose, trip type).
     * Use this when the user wants their logbook for the tax office (Finanzamt) or an accountant.
     *
     * @param month The month as YYYY-MM, for example "2026-12". Leave empty for the current month.
     * @return The file name, number of trips and the CSV content.
     * @throws AppFunctionInvalidArgumentException If month isn't in the YYYY-MM format.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun exportLogbook(month: String? = null): LogbookExport =
        withInvalidArgumentMapping("exportLogbook") {
            Log.i(TAG, "exportLogbook ← month=$month")
            repository.ensureLoaded()
            val ym = Logbook.parseMonth(month, LocalDate.now())
            val csv = Logbook.toCsv(repository.trips.value, ym)
            val fileName = "fahrtenbuch-$ym.csv"
            withContext(Dispatchers.IO) {
                val dir = File(filesDir, "exports").apply { mkdirs() }
                File(dir, fileName).writeText(csv)
            }
            LogbookExport(
                month = ym.toString(),
                fileName = fileName,
                tripCount = Logbook.totals(repository.trips.value, ym).tripCount,
                csv = csv,
            ).also { Log.i(TAG, "exportLogbook → ${it.fileName} with ${it.tripCount} trips") }
        }

    /** Turns our validation errors into the exception type agents understand. */
    private suspend fun <T> withInvalidArgumentMapping(
        function: String,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (e: InvalidTripException) {
            Log.w(TAG, "$function ✗ invalid argument: ${e.message}")
            throw AppFunctionInvalidArgumentException(e.message ?: "Invalid argument")
        }

    private companion object {
        /** Filter with: adb logcat -s FahrtenbuchAF */
        const val TAG = "FahrtenbuchAF"
    }
}
