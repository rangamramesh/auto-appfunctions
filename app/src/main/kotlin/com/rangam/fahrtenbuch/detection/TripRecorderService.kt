package com.rangam.fahrtenbuch.detection

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.rangam.fahrtenbuch.core.DistanceTracker
import com.rangam.fahrtenbuch.core.GpsPoint
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.data.LogbookRepository
import com.rangam.fahrtenbuch.data.OdometerStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume

/**
 * Records one drive: a location foreground service that adds up GPS distance until the user
 * leaves the vehicle, disconnects from the car, or taps Stop. The drive is then saved as a
 * trip that waits for a type and purpose, and the user gets a notification to complete it.
 */
@AndroidEntryPoint
class TripRecorderService : Service() {
    @Inject lateinit var repository: LogbookRepository

    @Inject lateinit var odometer: OdometerStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tracker = DistanceTracker()
    private var startMillis = 0L
    private var startOdometerKm: Int? = null
    private var recording = false
    private var lastAcceptedMillis = 0L

    private val locationClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val callback =
        object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (l in result.locations) {
                    if (tracker.add(GpsPoint(l.latitude, l.longitude, l.accuracy, l.time))) lastAcceptedMillis = l.time
                }
                updateNotification()
                // No usable movement for a long time: the drive is over even if no "exit" came.
                if (lastAcceptedMillis > 0 && System.currentTimeMillis() - lastAcceptedMillis > IDLE_LIMIT_MILLIS) {
                    Log.i(TAG, "No movement for ${IDLE_LIMIT_MILLIS / 60000} minutes: stopping")
                    finish()
                }
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (recording) finish() else stopSelf()
            }
            else -> start()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission") // TripDetection only enables detection once location is granted
    private fun start() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, Notifications.ID_RECORDING, Notifications.recording(this, "Starting…"), type)
        if (recording) return
        recording = true
        isRunning = true
        startMillis = System.currentTimeMillis()
        startOdometerKm = odometer.freshKm(startMillis)
        val request =
            LocationRequest
                .Builder(Priority.PRIORITY_HIGH_ACCURACY, LOCATION_INTERVAL_MILLIS)
                .setMinUpdateDistanceMeters(10f)
                .build()
        locationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        Log.i(TAG, "Recording started")
    }

    @SuppressLint("MissingPermission") // updates the foreground service's own notification
    private fun updateNotification() {
        val text = "${Reports.formatKm(tracker.kilometers)} km so far"
        getSystemService(android.app.NotificationManager::class.java)
            .notify(Notifications.ID_RECORDING, Notifications.recording(this, text))
    }

    private fun finish() {
        if (!recording) return
        recording = false
        locationClient.removeLocationUpdates(callback)
        val endMillis = System.currentTimeMillis()
        val first = tracker.first
        val last = tracker.last
        val km = tracker.kilometers
        val endOdometerKm = odometer.freshKm(endMillis)
        scope.launch {
            try {
                if (first == null || last == null || km < MIN_TRIP_KM) {
                    Log.i(TAG, "Drive too short to log (${"%.2f".format(Locale.ROOT, km)} km)")
                    return@launch
                }
                val zone = ZoneId.systemDefault()
                val time = DateTimeFormatter.ofPattern("HH:mm")
                val startAddress = addressOf(first.latitude, first.longitude)
                val destination = addressOf(last.latitude, last.longitude)
                val trip =
                    repository.recordDetectedTrip(
                        date = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate(),
                        startTime = time.format(Instant.ofEpochMilli(startMillis).atZone(zone)),
                        endTime = time.format(Instant.ofEpochMilli(endMillis).atZone(zone)),
                        startAddress = startAddress,
                        destination = destination,
                        distanceKm = km,
                        carOdometerStartKm = startOdometerKm,
                        carOdometerEndKm = endOdometerKm,
                    )
                Notifications.tripRecorded(
                    this@TripRecorderService,
                    trip.entryId,
                    "${Reports.formatKm(trip.content.distanceKm)} km to ${trip.content.destination}. " +
                        "Tap to add the purpose, or ask your assistant.",
                )
            } catch (e: Exception) {
                Log.e(TAG, "Couldn't save the drive", e)
            } finally {
                withContext(Dispatchers.Main) {
                    isRunning = false
                    ServiceCompat.stopForeground(this@TripRecorderService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    /** A short street address, or the coordinates if the geocoder has none. */
    private suspend fun addressOf(
        lat: Double,
        lon: Double,
    ): String {
        val fallback = String.format(Locale.ROOT, "%.5f, %.5f", lat, lon)
        if (!Geocoder.isPresent()) return fallback
        val geocoder = Geocoder(this, Locale.getDefault())
        val address: Address? =
            withTimeoutOrNull(5_000) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(
                            lat,
                            lon,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    cont.resume(addresses.firstOrNull())
                                }

                                override fun onError(errorMessage: String?) {
                                    cont.resume(null)
                                }
                            },
                        )
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        @Suppress("DEPRECATION")
                        runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
                    }
                }
            }
        return address?.let { a ->
            listOfNotNull(
                listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ").ifBlank { null },
                a.locality,
            ).joinToString(", ").ifBlank { null }
        } ?: fallback
    }

    override fun onDestroy() {
        if (recording) locationClient.removeLocationUpdates(callback)
        isRunning = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TripRecorder"
        private const val ACTION_START = "com.rangam.fahrtenbuch.START_RECORDING"
        private const val ACTION_STOP = "com.rangam.fahrtenbuch.STOP_RECORDING"
        private const val LOCATION_INTERVAL_MILLIS = 5_000L
        private const val IDLE_LIMIT_MILLIS = 15 * 60 * 1000L
        private const val MIN_TRIP_KM = 0.3

        /** True while a drive is being recorded, so stop requests are only sent to a running service. */
        @Volatile
        var isRunning = false
            private set

        fun startIntent(context: Context) = Intent(context, TripRecorderService::class.java).setAction(ACTION_START)

        fun stopIntent(context: Context) = Intent(context, TripRecorderService::class.java).setAction(ACTION_STOP)

        /** Safe from the background: a running foreground service can always receive another start command. */
        fun requestStop(context: Context) {
            if (!isRunning) return
            try {
                context.startService(stopIntent(context))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Couldn't deliver stop request", e)
            }
        }
    }
}
