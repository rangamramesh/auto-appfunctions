package com.rangam.fahrtenbuch.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rangam.fahrtenbuch.detection.TripDetection
import com.rangam.fahrtenbuch.detection.TripRecorderService
import com.rangam.fahrtenbuch.ui.theme.AppColors
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SettingsScreen(
    vm: LogbookViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by vm.settings.state.collectAsStateWithLifecycle()
    val odometer by vm.odometerReading.collectAsStateWithLifecycle()
    var missing by remember { mutableStateOf(TripDetection.missingPermissions(context)) }
    var pickCar by remember { mutableStateOf(false) }
    var startOdo by remember(state.startOdometer) { mutableStateOf(state.startOdometer.takeIf { it > 0 }?.toString().orEmpty()) }

    // Android asks for "all the time" location separately, after the foreground permissions.
    val backgroundLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            missing = TripDetection.missingPermissions(context)
            if (missing.none { it != Manifest.permission.POST_NOTIFICATIONS }) vm.setAutoDetect(true)
        }
    val foregroundLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            missing = TripDetection.missingPermissions(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Manifest.permission.ACCESS_BACKGROUND_LOCATION in missing &&
                Manifest.permission.ACCESS_FINE_LOCATION !in missing
            ) {
                backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else if (missing.none { it != Manifest.permission.POST_NOTIFICATIONS }) {
                vm.setAutoDetect(true)
            }
        }
    val bluetoothLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) pickCar = true }

    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)

        Section("Automatic recording") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Record drives automatically", fontWeight = FontWeight.Medium)
                    Text(
                        "When you get into a car, the app measures the drive with GPS. Afterwards you add the purpose, or your assistant asks you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.OnSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.autoDetectEnabled,
                    onCheckedChange = { on ->
                        if (!on) {
                            vm.setAutoDetect(false)
                        } else if (missing.none { it != Manifest.permission.POST_NOTIFICATIONS }) {
                            vm.setAutoDetect(true)
                        } else {
                            foregroundLauncher.launch(missing.filter { it != Manifest.permission.ACCESS_BACKGROUND_LOCATION }.toTypedArray())
                        }
                    },
                )
            }
            if (Manifest.permission.ACCESS_BACKGROUND_LOCATION in missing) {
                Text(
                    "Recording starts while the app is closed, so Android needs location access \"all the time\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.Agent,
                )
            }
        }

        Section("Your car") {
            Text(
                state.carBluetoothName?.let { "Only drives connected to \"$it\" are recorded." }
                    ?: "No car chosen: every drive in a vehicle is recorded, including taxis.",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.OnSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)) {
                        pickCar = true
                    } else {
                        bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                }) { Text("Choose car Bluetooth") }
                if (state.carBluetoothAddress != null) {
                    TextButton(onClick = { vm.settings.setCar(null, null) }) { Text("Remove") }
                }
            }
            OutlinedTextField(
                startOdo,
                { startOdo = it.filter(Char::isDigit) },
                label = { Text("Odometer when you started the logbook (km)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = { startOdo.toIntOrNull()?.let(vm.settings::setStartOdometer) }) { Text("Save odometer") }
            Text(
                odometer?.let { "Android Auto: car odometer ${NumberFormat.getIntegerInstance(Locale.GERMANY).format(it.km)} km" }
                    ?: "Android Auto: connect to your car to use its real odometer readings.",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.OnSurfaceVariant,
            )
        }

        Section("AI assistants (AppFunctions)") {
            Text(
                "On Android 16+, assistants can call: logTrip, listPendingTrips, classifyTrip, getMonthSummary, exportLogbook, verifyLogbook. " +
                    "Corrections and cancellations stay with you, in the app.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "adb shell cmd app_function list-app-functions --package com.rangam.fahrtenbuch",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = AppColors.TerminalText,
                modifier = Modifier.fillMaxWidth().background(AppColors.Terminal, RoundedCornerShape(10.dp)).padding(10.dp),
            )
        }

        Section("Logbook") {
            OutlinedButton(onClick = { vm.verify() }) { Text("Check integrity") }
            if (vm.isDebugBuild) {
                OutlinedButton(onClick = { vm.loadDemoTrips() }) { Text("Add demo trips (debug build)") }
                // Emulators rarely send activity transitions, so this starts a recording by hand.
                // The service is not exported, so adb can't start it; it needs location access.
                OutlinedButton(
                    enabled = hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION),
                    onClick = { ContextCompat.startForegroundService(context, TripRecorderService.startIntent(context)) },
                ) { Text("Start recording now (debug build)") }
            }
        }
    }

    if (pickCar) {
        CarPickerDialog(context, onDismiss = { pickCar = false }) { address, name ->
            vm.settings.setCar(address, name)
            pickCar = false
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = AppColors.Card), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

private fun hasPermission(
    context: Context,
    permission: String,
) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked before the dialog opens
@Composable
private fun CarPickerDialog(
    context: Context,
    onDismiss: () -> Unit,
    onPick: (address: String, name: String) -> Unit,
) {
    val devices =
        remember {
            runCatching {
                context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                    .map { it.address to (it.name ?: it.address) }
                    .sortedBy { it.second }
            }.getOrDefault(emptyList())
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose your car") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (devices.isEmpty()) Text("No paired Bluetooth devices. Pair your phone with the car first.")
                devices.forEach { (address, name) ->
                    Text(name, modifier = Modifier.fillMaxWidth().clickable { onPick(address, name) }.padding(vertical = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
