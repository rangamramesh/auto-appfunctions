package com.rangam.fahrtenbuch.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Stores the logbook as a small JSON file and exposes it as a [StateFlow].
 *
 * The app's screens and the AppFunction service run in the same process and share one
 * instance (see FahrtenbuchApp), so a trip an agent logs shows up in the open app at once.
 */
class TripRepository(
    private val file: File,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private val mutex = Mutex()
    private val _trips = MutableStateFlow<List<Trip>>(emptyList())
    val trips: StateFlow<List<Trip>> = _trips.asStateFlow()

    /** Id of the trip an agent added most recently, so the UI can highlight it. */
    private val _lastAgentTripId = MutableStateFlow<Long?>(null)
    val lastAgentTripId: StateFlow<Long?> = _lastAgentTripId.asStateFlow()

    @Volatile private var loaded = false

    suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            val list =
                withContext(Dispatchers.IO) {
                    if (file.exists()) read() else DemoData.trips(today()).also { write(it) }
                }
            _trips.value = list
            loaded = true
        }
    }

    suspend fun addTrip(
        date: LocalDate,
        destination: String,
        purpose: String,
        type: TripType,
        distanceKm: Double,
        source: TripSource,
    ): Trip {
        ensureLoaded()
        return mutex.withLock {
            val current = _trips.value
            val start = Logbook.nextOdometer(current, DemoData.START_ODOMETER)
            val trip =
                Trip(
                    id = (current.maxOfOrNull { it.id } ?: 0L) + 1,
                    date = date,
                    destination = destination.trim(),
                    purpose = purpose.trim(),
                    type = type,
                    distanceKm = distanceKm,
                    odometerStart = start,
                    odometerEnd = start + kotlin.math.ceil(distanceKm).toInt(),
                    source = source,
                    createdAtMillis = System.currentTimeMillis(),
                )
            val updated = current + trip
            withContext(Dispatchers.IO) { write(updated) }
            _trips.value = updated
            if (source == TripSource.AGENT) _lastAgentTripId.value = trip.id
            trip
        }
    }

    fun clearAgentHighlight() {
        _lastAgentTripId.value = null
    }

    suspend fun resetDemoData() {
        mutex.withLock {
            val list = DemoData.trips(today())
            withContext(Dispatchers.IO) { write(list) }
            _trips.value = list
            _lastAgentTripId.value = null
            loaded = true
        }
    }

    private fun read(): List<Trip> {
        val array = JSONArray(file.readText())
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Trip(
                id = o.getLong("id"),
                date = LocalDate.parse(o.getString("date")),
                destination = o.getString("destination"),
                purpose = o.optString("purpose"),
                type = TripType.valueOf(o.getString("type")),
                distanceKm = o.getDouble("distanceKm"),
                odometerStart = o.getInt("odometerStart"),
                odometerEnd = o.getInt("odometerEnd"),
                source = TripSource.valueOf(o.getString("source")),
                createdAtMillis = o.getLong("createdAtMillis"),
            )
        }
    }

    private fun write(trips: List<Trip>) {
        val array = JSONArray()
        trips.forEach { t ->
            array.put(
                JSONObject()
                    .put("id", t.id)
                    .put("date", t.date.toString())
                    .put("destination", t.destination)
                    .put("purpose", t.purpose)
                    .put("type", t.type.name)
                    .put("distanceKm", t.distanceKm)
                    .put("odometerStart", t.odometerStart)
                    .put("odometerEnd", t.odometerEnd)
                    .put("source", t.source.name)
                    .put("createdAtMillis", t.createdAtMillis),
            )
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }
}
