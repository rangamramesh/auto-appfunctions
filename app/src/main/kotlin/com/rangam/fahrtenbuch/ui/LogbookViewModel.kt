package com.rangam.fahrtenbuch.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rangam.fahrtenbuch.BuildConfig
import com.rangam.fahrtenbuch.core.IntegrityReport
import com.rangam.fahrtenbuch.core.LogbookException
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.Trip
import com.rangam.fahrtenbuch.core.TripContent
import com.rangam.fahrtenbuch.core.TripRevision
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.core.TripType
import com.rangam.fahrtenbuch.data.LogbookRepository
import com.rangam.fahrtenbuch.data.OdometerStore
import com.rangam.fahrtenbuch.data.Settings
import com.rangam.fahrtenbuch.detection.TripDetection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class LogbookViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: LogbookRepository,
        val settings: Settings,
        odometer: OdometerStore,
    ) : ViewModel() {
        val trips: StateFlow<List<Trip>> = repository.trips.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        val agentTripId: StateFlow<Long?> = repository.lastAgentTripId
        val odometerReading = odometer.latest

        private val _integrity = MutableStateFlow<IntegrityReport?>(null)
        val integrity: StateFlow<IntegrityReport?> = _integrity.asStateFlow()

        /** One-off messages for a snackbar; the screen clears them once shown. */
        private val _message = MutableStateFlow<String?>(null)
        val message: StateFlow<String?> = _message.asStateFlow()

        val isDebugBuild = BuildConfig.DEBUG

        init {
            verify()
        }

        fun clearMessage() {
            _message.value = null
        }

        fun clearAgentHighlight() = repository.clearAgentHighlight()

        fun verify() =
            viewModelScope.launch {
                _integrity.value = repository.verify()
            }

        suspend fun history(entryId: Long): List<TripRevision> = repository.history(entryId)

        fun addTrip(
            destination: String,
            purpose: String,
            partner: String,
            type: TripType,
            km: Double,
        ) = run("Trip added") {
            repository.logTrip(repository.today(), destination, purpose, partner, type, km, TripSource.MANUAL)
        }

        fun classify(
            entryId: Long,
            type: TripType,
            purpose: String,
            partner: String,
            destination: String?,
        ) = run("Trip completed") { repository.classify(entryId, type, purpose, partner, destination, byAgent = false) }

        fun correct(
            entryId: Long,
            content: TripContent,
            reason: String,
        ) = run("Correction saved; the earlier version stays in the history") { repository.correct(entryId, content, reason) }

        fun cancel(
            entryId: Long,
            reason: String,
        ) = run("Trip cancelled; it stays in the logbook marked as void") { repository.void(entryId, reason) }

        fun setAutoDetect(enabled: Boolean) {
            if (enabled) {
                val ok = TripDetection.enable(context)
                settings.setAutoDetect(ok)
                _message.value = if (ok) "Drives will be recorded automatically" else "Allow the permissions first"
            } else {
                TripDetection.disable(context)
                settings.setAutoDetect(false)
            }
        }

        /** Writes the month's CSV and returns a share intent for it. */
        suspend fun exportIntent(): Intent {
            val month = repository.thisMonth()
            val report = repository.verify()
            val csv = Reports.toCsv(repository.currentTrips(), month, report, ZoneId.systemDefault())
            val file =
                withContext(Dispatchers.IO) {
                    File(context.filesDir, "exports").apply { mkdirs() }.resolve("fahrtenbuch-$month.csv").also { it.writeText(csv) }
                }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            return Intent(Intent.ACTION_SEND)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, "Fahrtenbuch $month")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        /** Debug builds only: a few realistic trips for demos. */
        fun loadDemoTrips() {
            if (!BuildConfig.DEBUG) return
            run("Demo trips added") {
                val today = repository.today()
                repository.logTrip(today.minusDays(5), "Wolfsburg, Berliner Ring 2", "Project workshop", "Volkswagen AG", TripType.BUSINESS, 228.0, TripSource.MANUAL)
                repository.logTrip(today.minusDays(4), "Berlin-Mitte, Office", "Commute", "", TripType.COMMUTE, 14.5, TripSource.MANUAL)
                repository.logTrip(today.minusDays(3), "IKEA Tempelhof", "Shopping", "", TripType.PRIVATE, 11.2, TripSource.MANUAL)
                repository.logTrip(today.minusDays(2), "Potsdam, Babelsberg Studio", "Client visit", "Studio Babelsberg AG", TripType.BUSINESS, 38.4, TripSource.MANUAL)
                repository.recordDetectedTrip(today.minusDays(1), "08:12", "08:41", "Berlin, Torstraße", "Berlin, BER Airport", 27.9, null, null)
            }
        }

        private fun run(
            success: String,
            block: suspend () -> Any,
        ) {
            viewModelScope.launch {
                _message.value =
                    try {
                        block()
                        success
                    } catch (e: LogbookException) {
                        e.message
                    }
                _integrity.value = repository.verify()
            }
        }
    }
