package com.rangam.fahrtenbuch.detection

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.rangam.fahrtenbuch.data.Settings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private const val TAG = "TripDetection"

/**
 * Hilt injects a BroadcastReceiver's fields in the generated superclass's onReceive, so every
 * receiver must call super.onReceive. BroadcastReceiver.onReceive is abstract, so this empty
 * base gives the receivers a super to call (the pattern recommended for Hilt in Kotlin).
 */
abstract class HiltBroadcastReceiver : BroadcastReceiver() {
    @androidx.annotation.CallSuper
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) = Unit
}

/** Starts recording when the user gets into a vehicle, and stops when they get out. */
@AndroidEntryPoint
class ActivityTransitionReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var settings: Settings

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        if (!ActivityTransitionResult.hasResult(intent)) return
        val result = ActivityTransitionResult.extractResult(intent) ?: return
        val state = settings.state.value
        if (!state.autoDetectEnabled) return
        for (event in result.transitionEvents) {
            if (event.activityType != DetectedActivity.IN_VEHICLE) continue
            when (event.transitionType) {
                ActivityTransition.ACTIVITY_TRANSITION_ENTER -> {
                    // With a car chosen, record only while connected to it: not in a taxi or bus.
                    if (state.carBluetoothAddress != null && !state.carConnected) {
                        Log.i(TAG, "In a vehicle, but not connected to the chosen car: not recording")
                    } else {
                        Log.i(TAG, "Entered a vehicle: start recording")
                        ContextCompat.startForegroundService(context, TripRecorderService.startIntent(context))
                    }
                }
                ActivityTransition.ACTIVITY_TRANSITION_EXIT -> {
                    Log.i(TAG, "Left the vehicle: stop recording")
                    TripRecorderService.requestStop(context)
                }
            }
        }
    }

    companion object {
        const val ACTION = "com.rangam.fahrtenbuch.ACTIVITY_TRANSITION"
    }
}

/** Tracks whether the phone is connected to the chosen car, and ends a recording when it disconnects. */
@AndroidEntryPoint
class BluetoothCarReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var settings: Settings

    @SuppressLint("MissingPermission")
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        val device: BluetoothDevice =
            (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
            ) ?: return
        val carAddress = settings.state.value.carBluetoothAddress ?: return
        // BLUETOOTH_CONNECT was granted when the user chose the car; without it we can't match.
        val address = runCatching { device.address }.getOrNull() ?: return
        if (address != carAddress) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> settings.setCarConnected(true)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                settings.setCarConnected(false)
                TripRecorderService.requestStop(context)
            }
        }
    }
}

/** Activity-transition registrations don't survive a reboot or an app update: register again. */
@AndroidEntryPoint
class RestartReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var settings: Settings

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            settings.setCarConnected(false)
            if (settings.state.value.autoDetectEnabled) TripDetection.enable(context)
        }
    }
}
