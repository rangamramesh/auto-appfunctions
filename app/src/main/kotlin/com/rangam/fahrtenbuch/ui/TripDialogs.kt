package com.rangam.fahrtenbuch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rangam.fahrtenbuch.core.Ledger
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.RevisionKind
import com.rangam.fahrtenbuch.core.Trip
import com.rangam.fahrtenbuch.core.TripRevision
import com.rangam.fahrtenbuch.core.TripStatus
import com.rangam.fahrtenbuch.core.TripType
import com.rangam.fahrtenbuch.ui.theme.AppColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun TypeChips(
    type: TripType,
    onType: (TripType) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TripType.entries.forEach { t ->
            FilterChip(selected = type == t, onClick = { onType(t) }, label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) })
        }
    }
}

/** Live validation with the same rules the ledger applies. */
private fun problem(
    km: Double?,
    destination: String,
    purpose: String,
    partner: String,
    type: TripType,
): String? {
    if (km == null) return "Enter the distance"
    return runCatching { Ledger.validateClassified(km, destination, purpose, partner, type) }.exceptionOrNull()?.message
}

@Composable
fun AddTripDialog(
    onDismiss: () -> Unit,
    onSave: (destination: String, purpose: String, partner: String, type: TripType, km: Double) -> Unit,
) {
    var destination by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TripType.BUSINESS) }
    val distance = km.replace(',', '.').toDoubleOrNull()
    val error = problem(distance, destination, purpose, partner, type)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TypeChips(type) { type = it }
                OutlinedTextField(destination, { destination = it }, label = { Text("Destination") }, singleLine = true)
                OutlinedTextField(purpose, { purpose = it }, label = { Text("Purpose") }, singleLine = true)
                if (type == TripType.BUSINESS) {
                    OutlinedTextField(partner, { partner = it }, label = { Text("Business partner") }, singleLine = true)
                }
                OutlinedTextField(
                    km,
                    { km = it },
                    label = { Text("Distance (km)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (error != null && destination.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = { onSave(destination, purpose, partner, type, distance!!) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private enum class Mode { VIEW, CLASSIFY, CORRECT, CANCEL }

/** Details, history and the actions allowed for the trip's status. */
@Composable
fun TripDetailDialog(
    trip: Trip,
    vm: LogbookViewModel,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(if (trip.status == TripStatus.NEEDS_CLASSIFICATION) Mode.CLASSIFY else Mode.VIEW) }
    var history by remember { mutableStateOf<List<TripRevision>>(emptyList()) }
    LaunchedEffect(trip.entryId) { history = vm.history(trip.entryId) }

    val c = trip.content
    var type by remember { mutableStateOf(c.type ?: TripType.BUSINESS) }
    var destination by remember { mutableStateOf(c.destination) }
    var purpose by remember { mutableStateOf(c.purpose) }
    var partner by remember { mutableStateOf(c.businessPartner) }
    var km by remember { mutableStateOf(c.distanceKm.toString()) }
    var reason by remember { mutableStateOf("") }
    val distance = km.replace(',', '.').toDoubleOrNull()
    val error =
        when (mode) {
            Mode.CLASSIFY, Mode.CORRECT -> problem(distance, destination, purpose, partner, type)
            else -> null
        } ?: if ((mode == Mode.CORRECT || mode == Mode.CANCEL) && reason.isBlank()) "Give a reason" else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (mode) {
                    Mode.VIEW -> c.destination
                    Mode.CLASSIFY -> "Complete this drive"
                    Mode.CORRECT -> "Correct trip"
                    Mode.CANCEL -> "Cancel trip"
                },
            )
        },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (mode) {
                    Mode.VIEW -> {
                        Detail("Date", "${c.date} ${listOfNotNull(c.startTime, c.endTime).joinToString("–")}")
                        c.startAddress?.let { Detail("From", it) }
                        Detail("To", c.destination)
                        Detail("Type", c.type?.name?.lowercase() ?: "not set")
                        if (c.purpose.isNotBlank()) Detail("Purpose", c.purpose)
                        if (c.businessPartner.isNotBlank()) Detail("Business partner", c.businessPartner)
                        Detail("Odometer", "${c.odometerStart} → ${c.odometerEnd} (${c.odometerSource.name.lowercase()})")
                        Detail("Status", statusText(trip.status))
                        HorizontalDivider()
                        Text("History", fontWeight = FontWeight.SemiBold)
                        history.forEach { r -> HistoryRow(r) }
                    }
                    Mode.CLASSIFY, Mode.CORRECT -> {
                        Text(
                            "${c.date}, ${Reports.formatKm(c.distanceKm)} km from ${c.startAddress ?: "?"}",
                            color = AppColors.OnSurfaceVariant,
                        )
                        TypeChips(type) { type = it }
                        OutlinedTextField(destination, { destination = it }, label = { Text("Destination") }, singleLine = true)
                        OutlinedTextField(purpose, { purpose = it }, label = { Text("Purpose") }, singleLine = true)
                        if (type == TripType.BUSINESS) {
                            OutlinedTextField(partner, { partner = it }, label = { Text("Business partner") }, singleLine = true)
                        }
                        if (mode == Mode.CORRECT) {
                            OutlinedTextField(
                                km,
                                { km = it },
                                label = { Text("Distance (km)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                            OutlinedTextField(reason, { reason = it }, label = { Text("Reason for the correction") }, singleLine = true)
                        }
                    }
                    Mode.CANCEL -> {
                        Text("The trip stays in the logbook, marked as cancelled, and stops counting towards totals.")
                        OutlinedTextField(reason, { reason = it }, label = { Text("Reason") }, singleLine = true)
                    }
                }
                if (error != null && mode != Mode.VIEW) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when (mode) {
                Mode.VIEW ->
                    if (trip.status == TripStatus.OPEN) {
                        Row {
                            TextButton(onClick = { mode = Mode.CANCEL }) { Text("Cancel trip") }
                            TextButton(onClick = { mode = Mode.CORRECT }) { Text("Correct") }
                        }
                    } else {
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                Mode.CLASSIFY ->
                    TextButton(enabled = error == null, onClick = {
                        vm.classify(trip.entryId, type, purpose, partner, destination.takeIf { it != c.destination })
                        onDismiss()
                    }) { Text("Save") }
                Mode.CORRECT ->
                    TextButton(enabled = error == null, onClick = {
                        vm.correct(
                            trip.entryId,
                            c.copy(type = type, destination = destination, purpose = purpose, businessPartner = partner, distanceKm = distance!!),
                            reason,
                        )
                        onDismiss()
                    }) { Text("Save correction") }
                Mode.CANCEL ->
                    TextButton(enabled = error == null, onClick = {
                        vm.cancel(trip.entryId, reason)
                        onDismiss()
                    }) { Text("Cancel trip") }
            }
        },
        dismissButton = {
            if (mode != Mode.VIEW) {
                TextButton(onClick = { if (mode == Mode.CLASSIFY) onDismiss() else mode = Mode.VIEW }) { Text("Back") }
            }
        },
    )
}

private fun statusText(s: TripStatus) =
    when (s) {
        TripStatus.NEEDS_CLASSIFICATION -> "Needs a type and purpose"
        TripStatus.OPEN -> "Open for corrections for ${Ledger.CORRECTION_WINDOW.toDays()} days after logging"
        TripStatus.LOCKED -> "Locked: can no longer be changed"
        TripStatus.VOID -> "Cancelled"
    }

@Composable
private fun Detail(
    label: String,
    value: String,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = AppColors.OnSurfaceVariant)
        Text(value)
    }
}

private val stampFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

@Composable
private fun HistoryRow(r: TripRevision) {
    val label =
        when (r.kind) {
            RevisionKind.CREATED -> "Logged (${r.source.name.lowercase().replace('_', ' ')})"
            RevisionKind.CLASSIFIED -> "Purpose added"
            RevisionKind.CORRECTED -> "Corrected: ${r.reason}"
            RevisionKind.VOIDED -> "Cancelled: ${r.reason}"
        }
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            "${stampFormat.format(Instant.ofEpochMilli(r.createdAtMillis).atZone(ZoneId.systemDefault()))} · #${r.seq} · ${r.hash.take(10)}…",
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.OnSurfaceVariant,
        )
    }
}
