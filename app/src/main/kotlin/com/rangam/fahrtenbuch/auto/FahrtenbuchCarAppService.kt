package com.rangam.fahrtenbuch.auto

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Mileage
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.rangam.fahrtenbuch.core.TripStatus
import com.rangam.fahrtenbuch.data.LogbookRepository
import com.rangam.fahrtenbuch.data.OdometerStore
import com.rangam.fahrtenbuch.detection.TripRecorderService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/**
 * Android Auto entry point. While the phone is connected, it reads the car's odometer through
 * the Car App Library (Car App API level 3+) and keeps the latest reading in [OdometerStore],
 * so recorded drives use real odometer readings instead of calculated ones.
 */
class FahrtenbuchCarAppService : CarAppService() {
    /** Dependencies come through an explicit entry point rather than field injection on the service. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun odometer(): OdometerStore

        fun repository(): LogbookRepository
    }

    private val deps by lazy { EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java) }

    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator
                .Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session =
        object : Session() {
            override fun onCreateScreen(intent: Intent): Screen = OdometerScreen(carContext, deps.odometer(), deps.repository())
        }
}

/** One screen on the car display: the odometer, recording state and drives waiting for a purpose. */
class OdometerScreen(
    carContext: CarContext,
    private val odometer: OdometerStore,
    private val repository: LogbookRepository,
) : Screen(carContext),
    DefaultLifecycleObserver {
    private var odometerKm: Int? = null
    private var status = "Waiting for the car's odometer…"
    private var pendingCount = 0

    private val listener =
        OnCarDataAvailableListener<Mileage> { mileage ->
            val value = mileage.odometerMeters
            if (value.status == CarValue.STATUS_SUCCESS && value.value != null) {
                val km = (value.value!! / 1000f).toInt()
                odometerKm = km
                odometer.update(km, System.currentTimeMillis())
                status = "Reading from the car"
            } else {
                status = "This car doesn't share its odometer (status ${value.status})"
            }
            invalidate()
        }

    init {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        if (!hasMileagePermission()) {
            status = "Allow odometer access to use the car's readings"
            return
        }
        startListening()
        lifecycleScope.launch {
            pendingCount = repository.currentTrips().count { it.status == TripStatus.NEEDS_CLASSIFICATION }
            invalidate()
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        runCatching { carInfo().removeMileageListener(listener) }
    }

    private fun carInfo() = carContext.getCarService(CarHardwareManager::class.java).carInfo

    private fun hasMileagePermission() =
        ContextCompat.checkSelfPermission(carContext, MILEAGE_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun startListening() {
        try {
            carInfo().addMileageListener(ContextCompat.getMainExecutor(carContext), listener)
        } catch (e: SecurityException) {
            status = "Odometer access was not granted"
            Log.w(TAG, "No mileage permission", e)
        }
    }

    override fun onGetTemplate(): Template {
        val number = NumberFormat.getIntegerInstance(Locale.GERMANY)
        val pane =
            Pane
                .Builder()
                .addRow(
                    Row
                        .Builder()
                        .setTitle("Odometer")
                        .addText(odometerKm?.let { "${number.format(it)} km" } ?: "–")
                        .addText(status)
                        .build(),
                ).addRow(
                    Row
                        .Builder()
                        .setTitle(if (TripRecorderService.isRunning) "Recording this drive" else "Not recording")
                        .addText(
                            if (pendingCount == 0) {
                                "All drives are complete"
                            } else {
                                "$pendingCount drive(s) need a purpose: ask your assistant after parking"
                            },
                        ).build(),
                )
        if (!hasMileagePermission()) {
            pane.addAction(
                Action
                    .Builder()
                    .setTitle("Allow odometer")
                    .setOnClickListener {
                        carContext.requestPermissions(listOf(MILEAGE_PERMISSION)) { granted, _ ->
                            if (MILEAGE_PERMISSION in granted) {
                                startListening()
                                status = "Reading from the car"
                            }
                            invalidate()
                        }
                    }.build(),
            )
        }
        @Suppress("DEPRECATION") // setTitle/setHeaderAction keep this compatible with older hosts
        return PaneTemplate
            .Builder(pane.build())
            .setTitle("Fahrtenbuch")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }

    private companion object {
        const val TAG = "FahrtenbuchAuto"
        const val MILEAGE_PERMISSION = "com.google.android.gms.permission.CAR_MILEAGE"
    }
}
