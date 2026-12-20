package com.rangam.fahrtenbuch.appfunctions

import android.util.Log
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.rangam.fahrtenbuch.core.Ledger
import com.rangam.fahrtenbuch.core.LogbookException
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.TripNotFoundException
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.data.LogbookRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/**
 * The functions this app offers to AI agents such as Gemini.
 *
 * The AppFunctions KSP compiler generates the concrete `TripAppFunctionService` (declared in the
 * manifest) and `trip_app_function_service.xml` from this class. The KDoc is what the agent reads.
 *
 * Agents can add and classify trips and read reports. They cannot correct or cancel trips:
 * those need the user, in the app, with a reason, because the logbook is a tax record.
 */
@RequiresApi(36)
@AndroidEntryPoint
@AppFunctionServiceEntryPoint(
    serviceName = "TripAppFunctionService",
    appFunctionXmlFileName = "trip_app_function_service",
)
abstract class BaseTripAppFunctionService : AppFunctionService() {
    @Inject lateinit var repository: LogbookRepository

    /**
     * Logs a car trip in the user's vehicle logbook (Fahrtenbuch).
     * Use this when the user says they drove somewhere, for example "Log 42 km to the client in Potsdam".
     * Business trips need both a purpose and the business partner visited: ask for them if missing.
     *
     * @param distanceKm Kilometres driven. Must be greater than 0 and at most 2000.
     * @param destination Where the user drove to, for example "Potsdam, Am Kanal 12".
     * @param purpose Why the user drove there, for example "Client visit". Required for BUSINESS trips.
     * @param businessPartner Company or person visited, for example "Müller GmbH". Required for BUSINESS trips.
     * @param tripType BUSINESS, PRIVATE or COMMUTE. If the user doesn't say, ask.
     * @param date Day of the trip as YYYY-MM-DD. Leave empty for today. Must be within the last 7 days.
     * @return The logged trip, including odometer readings and a confirmation sentence.
     * @throws AppFunctionInvalidArgumentException If an argument is invalid. The message says what to ask the user.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun logTrip(
        distanceKm: Double,
        destination: String,
        tripType: String,
        purpose: String? = null,
        businessPartner: String? = null,
        date: String? = null,
    ): LoggedTrip =
        call("logTrip", "distanceKm=$distanceKm destination=\"$destination\" tripType=$tripType date=$date") {
            val type = Ledger.parseType(tripType)
            val day = Ledger.parseTripDate(date, repository.today())
            val trip = repository.logTrip(day, destination, purpose.orEmpty(), businessPartner.orEmpty(), type, distanceKm, TripSource.AGENT)
            trip.toLoggedTrip(
                "Logged ${Reports.formatKm(trip.content.distanceKm)} km to ${trip.content.destination} " +
                    "(${type.name.lowercase()}) on ${trip.content.date}.",
            )
        }

    /**
     * Lists drives that the app recorded automatically and that still need a type and purpose.
     * Use this when the user asks what's left to fill in, or right after they finish a drive.
     * Ask the user about each one with its question, then call classifyTrip.
     *
     * @return Pending drives, newest first. Empty if everything is filled in.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listPendingTrips(): List<PendingTrip> =
        call("listPendingTrips", "") { repository.pendingTrips().map { it.toPendingTrip() } }

    /**
     * Adds the trip type, purpose and business partner to a drive the app recorded automatically.
     * Only use an id returned by listPendingTrips.
     *
     * @param tripId The id from listPendingTrips.
     * @param tripType BUSINESS, PRIVATE or COMMUTE.
     * @param purpose Why the user drove there. Required for BUSINESS trips.
     * @param businessPartner Company or person visited. Required for BUSINESS trips.
     * @param destination A better name for the destination, if the user gives one, for example "Office Müller GmbH". Leave empty to keep the recorded address.
     * @return The completed trip and a confirmation sentence.
     * @throws AppFunctionElementNotFoundException If no trip has this id. Call listPendingTrips again.
     * @throws AppFunctionInvalidArgumentException If the trip can't be classified or an argument is missing. The message says what to do.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun classifyTrip(
        tripId: Long,
        tripType: String,
        purpose: String? = null,
        businessPartner: String? = null,
        destination: String? = null,
    ): LoggedTrip =
        call("classifyTrip", "tripId=$tripId tripType=$tripType") {
            val type = Ledger.parseType(tripType)
            val trip = repository.classify(tripId, type, purpose.orEmpty(), businessPartner.orEmpty(), destination, byAgent = true)
            trip.toLoggedTrip("Trip $tripId to ${trip.content.destination} is now logged as ${type.name.lowercase()}.")
        }

    /**
     * Returns kilometre totals for one month: business, private and commute, the business share,
     * and how many drives still need classifying. Use this when the user asks how much they drove.
     *
     * @param month The month as YYYY-MM, for example "2026-12". Leave empty for the current month.
     * @return The totals for that month.
     * @throws AppFunctionInvalidArgumentException If month isn't in the YYYY-MM format.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getMonthSummary(month: String? = null): MonthSummary =
        call("getMonthSummary", "month=$month") {
            val ym = Reports.parseMonth(month, repository.thisMonth())
            Reports.totals(repository.currentTrips(), ym).toMonthSummary()
        }

    /**
     * Exports one month of the logbook as a CSV file for the tax office (Finanzamt) or an
     * accountant, with a checksum that proves no entry was changed. Use this when the user asks
     * for their logbook. Tell the user if drives are still pending: they are listed as incomplete.
     *
     * @param month The month as YYYY-MM, for example "2026-12". Leave empty for the current month.
     * @return The file name, number of trips, integrity status and the CSV content.
     * @throws AppFunctionInvalidArgumentException If month isn't in the YYYY-MM format.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun exportLogbook(month: String? = null): LogbookExport =
        call("exportLogbook", "month=$month") {
            val ym = Reports.parseMonth(month, repository.thisMonth())
            val trips = repository.currentTrips()
            val integrity = repository.verify()
            val csv = Reports.toCsv(trips, ym, integrity, ZoneId.systemDefault())
            val fileName = "fahrtenbuch-$ym.csv"
            withContext(Dispatchers.IO) {
                File(filesDir, "exports").apply { mkdirs() }.resolve(fileName).writeText(csv)
            }
            LogbookExport(
                month = ym.toString(),
                fileName = fileName,
                tripCount = trips.count { YearMonth.from(it.content.date) == ym },
                integrityOk = integrity.isIntact,
                checksum = integrity.headHash,
                csv = csv,
            )
        }

    /**
     * Checks that no logbook entry was changed or deleted since it was written.
     * Use this when the user asks whether their logbook is complete or valid for the tax office.
     *
     * @return Whether the logbook is intact, and a sentence describing the result.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun verifyLogbook(): IntegrityResult = call("verifyLogbook", "") { repository.verify().toResult() }

    /** Logs every call and turns logbook errors into the exception types agents understand. */
    private suspend fun <T> call(
        function: String,
        args: String,
        block: suspend () -> T,
    ): T {
        Log.i(TAG, "$function ← $args")
        return try {
            block().also { Log.i(TAG, "$function → $it") }
        } catch (e: TripNotFoundException) {
            Log.w(TAG, "$function ✗ not found: ${e.message}")
            throw AppFunctionElementNotFoundException(e.message ?: "Trip not found")
        } catch (e: LogbookException) {
            Log.w(TAG, "$function ✗ invalid argument: ${e.message}")
            throw AppFunctionInvalidArgumentException(e.message ?: "Invalid argument")
        }
    }

    private companion object {
        /** Filter with: adb logcat -s FahrtenbuchAF */
        const val TAG = "FahrtenbuchAF"
    }
}
