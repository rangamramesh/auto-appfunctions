package com.rangam.fahrtenbuch.detection

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.rangam.fahrtenbuch.R
import com.rangam.fahrtenbuch.ui.MainActivity

object Notifications {
    const val CHANNEL_RECORDING = "recording"
    const val CHANNEL_TRIPS = "trips"
    const val ID_RECORDING = 1
    private const val ID_TRIP_BASE = 1000

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RECORDING, "Recording a drive", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while a drive is being recorded."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TRIPS, "Drives to complete", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Asks you to add a purpose after a drive was recorded."
            },
        )
    }

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun recording(
        context: Context,
        text: String,
    ) = NotificationCompat
        .Builder(context, CHANNEL_RECORDING)
        .setSmallIcon(R.drawable.ic_car)
        .setContentTitle("Recording your drive")
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openApp(context))
        .addAction(
            0,
            "Stop",
            PendingIntent.getService(
                context,
                1,
                TripRecorderService.stopIntent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).build()

    /** Asks the user to complete a recorded drive. Needs POST_NOTIFICATIONS on Android 13+. */
    fun tripRecorded(
        context: Context,
        entryId: Long,
        text: String,
    ) {
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_TRIPS)
                .setSmallIcon(R.drawable.ic_car)
                .setContentTitle("Drive recorded: add the purpose")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openApp(context))
                .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return // the trip still appears under "Needs a purpose" in the app
        }
        try {
            NotificationManagerCompat.from(context).notify((ID_TRIP_BASE + entryId).toInt(), notification)
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the call: nothing to show.
        }
    }
}
