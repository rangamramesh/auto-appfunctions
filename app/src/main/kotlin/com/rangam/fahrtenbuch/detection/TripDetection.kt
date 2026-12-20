package com.rangam.fahrtenbuch.detection

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity

/**
 * Turns automatic trip detection on and off.
 *
 * Detection listens for the activity-recognition transitions "entered a vehicle" and "left a
 * vehicle". Android lets an app start a location foreground service from the background in
 * response to these transitions, which is why they, and not Bluetooth, start the recording.
 * When a car Bluetooth device is chosen, Bluetooth only filters: drives in other vehicles
 * (taxi, bus) are not recorded.
 */
object TripDetection {
    private const val TAG = "TripDetection"

    /** Permissions detection needs, in the order they have to be asked for. */
    fun missingPermissions(context: Context): List<String> {
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            needed += Manifest.permission.ACTIVITY_RECOGNITION
            // Recording starts while the app is in the background, so location must be allowed "all the time".
            needed += Manifest.permission.ACCESS_BACKGROUND_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) needed += Manifest.permission.POST_NOTIFICATIONS
        return needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ActivityTransitionReceiver::class.java).setAction(ActivityTransitionReceiver.ACTION),
            // The system adds the transition result as extras, so the intent must be mutable.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    @SuppressLint("MissingPermission") // checked by missingPermissions
    fun enable(context: Context): Boolean {
        if (missingPermissions(context).any { it != Manifest.permission.POST_NOTIFICATIONS }) {
            Log.w(TAG, "Not enabling detection: permissions missing")
            return false
        }
        val transitions =
            listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
                ActivityTransition
                    .Builder()
                    .setActivityType(DetectedActivity.IN_VEHICLE)
                    .setActivityTransition(it)
                    .build()
            }
        ActivityRecognition
            .getClient(context)
            .requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent(context))
            .addOnSuccessListener { Log.i(TAG, "Listening for vehicle transitions") }
            .addOnFailureListener { Log.e(TAG, "Couldn't register transitions", it) }
        return true
    }

    @SuppressLint("MissingPermission")
    fun disable(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ActivityRecognition.getClient(context).removeActivityTransitionUpdates(pendingIntent(context))
        TripRecorderService.requestStop(context)
    }
}
