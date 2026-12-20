package com.rangam.fahrtenbuch.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS fix. */
data class GpsPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timeMillis: Long,
)

/**
 * Adds up the distance of a drive from GPS fixes, skipping fixes that would add noise:
 * inaccurate ones, ones that barely moved (GPS jitter while parked) and impossible jumps.
 * Not thread-safe: use it from one coroutine or thread.
 */
class DistanceTracker(
    private val maxAccuracyMeters: Float = 35f,
    private val minStepMeters: Double = 8.0,
    /** About 250 km/h: faster steps are GPS errors. */
    private val maxSpeedMetersPerSecond: Double = 70.0,
) {
    var meters: Double = 0.0
        private set
    var first: GpsPoint? = null
        private set
    var last: GpsPoint? = null
        private set
    var acceptedCount: Int = 0
        private set

    val kilometers: Double get() = meters / 1000.0

    /** Returns true if the fix was used. */
    fun add(p: GpsPoint): Boolean {
        if (p.accuracyMeters > maxAccuracyMeters) return false
        val prev = last
        if (prev == null) {
            first = p
            last = p
            acceptedCount = 1
            return true
        }
        val step = haversineMeters(prev.latitude, prev.longitude, p.latitude, p.longitude)
        val seconds = (p.timeMillis - prev.timeMillis) / 1000.0
        if (seconds <= 0) return false
        if (step < minStepMeters) return false
        if (step / seconds > maxSpeedMetersPerSecond) return false
        meters += step
        last = p
        acceptedCount++
        return true
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_008.8

        fun haversineMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2 * EARTH_RADIUS_M * asin(sqrt(a))
        }
    }
}
