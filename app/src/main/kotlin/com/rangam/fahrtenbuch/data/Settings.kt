package com.rangam.fahrtenbuch.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class SettingsState(
    val autoDetectEnabled: Boolean = false,
    /** Bluetooth address of the user's car; when set, only drives connected to it are recorded. */
    val carBluetoothAddress: String? = null,
    val carBluetoothName: String? = null,
    val carConnected: Boolean = false,
    /** Odometer reading when the logbook was started; trips continue from it. */
    val startOdometer: Int = 0,
)

/** Small user settings, kept in SharedPreferences. */
@Singleton
class Settings
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        private val _state = MutableStateFlow(read())
        val state: StateFlow<SettingsState> = _state.asStateFlow()

        private fun read() =
            SettingsState(
                autoDetectEnabled = prefs.getBoolean(KEY_AUTO, false),
                carBluetoothAddress = prefs.getString(KEY_CAR_ADDR, null),
                carBluetoothName = prefs.getString(KEY_CAR_NAME, null),
                carConnected = prefs.getBoolean(KEY_CAR_CONNECTED, false),
                startOdometer = prefs.getInt(KEY_START_ODO, 0),
            )

        fun setAutoDetect(enabled: Boolean) = update { putBoolean(KEY_AUTO, enabled) }

        fun setCar(
            address: String?,
            name: String?,
        ) = update {
            putString(KEY_CAR_ADDR, address)
            putString(KEY_CAR_NAME, name)
            putBoolean(KEY_CAR_CONNECTED, false)
        }

        fun setCarConnected(connected: Boolean) = update { putBoolean(KEY_CAR_CONNECTED, connected) }

        fun setStartOdometer(km: Int) = update { putInt(KEY_START_ODO, km.coerceAtLeast(0)) }

        private fun update(block: android.content.SharedPreferences.Editor.() -> Unit) {
            prefs.edit(commit = true, action = block)
            _state.value = read()
        }

        private companion object {
            const val KEY_AUTO = "auto_detect"
            const val KEY_CAR_ADDR = "car_address"
            const val KEY_CAR_NAME = "car_name"
            const val KEY_CAR_CONNECTED = "car_connected"
            const val KEY_START_ODO = "start_odometer"
        }
    }

/** A reading of the car's own odometer. */
data class OdometerReading(
    val km: Int,
    val atMillis: Long,
)

/**
 * The latest odometer reading from Android Auto. Readings older than [MAX_AGE_MILLIS] are
 * ignored, so a trip never takes a stale number from an earlier drive.
 */
@Singleton
class OdometerStore
    @Inject
    constructor() {
        private val _latest = MutableStateFlow<OdometerReading?>(null)
        val latest: StateFlow<OdometerReading?> = _latest.asStateFlow()

        fun update(
            km: Int,
            atMillis: Long,
        ) {
            _latest.value = OdometerReading(km, atMillis)
        }

        fun freshKm(nowMillis: Long): Int? = _latest.value?.takeIf { nowMillis - it.atMillis <= MAX_AGE_MILLIS }?.km

        companion object {
            const val MAX_AGE_MILLIS = 10 * 60 * 1000L
        }
    }
