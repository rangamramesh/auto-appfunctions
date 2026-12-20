package com.rangam.fahrtenbuch

import android.app.Application
import com.rangam.fahrtenbuch.data.TripRepository
import java.io.File

/** Holds the single [TripRepository] shared by the UI and the AppFunction service. */
class FahrtenbuchApp : Application() {
    val tripRepository: TripRepository by lazy {
        TripRepository(File(filesDir, "logbook.json"))
    }
}
