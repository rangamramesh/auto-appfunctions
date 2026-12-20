package com.rangam.fahrtenbuch.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangam.fahrtenbuch.R
import com.rangam.fahrtenbuch.data.Logbook
import com.rangam.fahrtenbuch.data.Trip
import com.rangam.fahrtenbuch.data.TripRepository
import com.rangam.fahrtenbuch.data.TripSource
import com.rangam.fahrtenbuch.data.TripType
import com.rangam.fahrtenbuch.ui.theme.AppColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TripInput(
    val destination: String,
    val purpose: String,
    val type: TripType,
    val distanceKm: Double,
)

internal fun CoroutineScope.launchAdd(
    repository: TripRepository,
    input: TripInput,
) = launch {
    repository.addTrip(
        date = LocalDate.now(),
        destination = input.destination,
        purpose = input.purpose,
        type = input.type,
        distanceKm = input.distanceKm,
        source = TripSource.MANUAL,
    )
}

internal fun CoroutineScope.launchReset(repository: TripRepository) = launch { repository.resetDemoData() }

private val dayFormat = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
fun TripsScreen(
    trips: List<Trip>,
    highlightedTripId: Long?,
    onDismissHighlight: () -> Unit,
    onAddTrip: (TripInput) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAdd by remember { mutableStateOf(false) }
    val sorted = trips.sortedWith(compareByDescending<Trip> { it.date }.thenByDescending { it.odometerStart })
    val listState = rememberLazyListState()
    val month = YearMonth.now()
    val totals = Logbook.totals(trips, month)
    val highlighted = sorted.firstOrNull { it.id == highlightedTripId }

    LaunchedEffect(highlightedTripId) { if (highlightedTripId != null) listState.animateScrollToItem(0) }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Fahrtenbuch", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Vehicle logbook · B-RR 2026",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.OnSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SummaryCard(monthLabel = month.format(monthFormat), totalKm = totals.totalKm, businessShare = totals.businessSharePercent, tripCount = totals.tripCount)
                Spacer(Modifier.height(8.dp))
            }
            if (highlighted != null) {
                item(key = "agent-banner") { AgentBanner(highlighted, onDismissHighlight) }
            }
            items(sorted, key = { it.id }) { trip ->
                TripCard(trip = trip, highlighted = trip.id == highlightedTripId)
            }
        }
        FloatingActionButton(
            onClick = { showAdd = true },
            containerColor = AppColors.Primary,
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Add trip") }
    }

    if (showAdd) {
        AddTripDialog(onDismiss = { showAdd = false }, onSave = {
            onAddTrip(it)
            showAdd = false
        })
    }
}

@Composable
private fun SummaryCard(
    monthLabel: String,
    totalKm: Double,
    businessShare: Int,
    tripCount: Int,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Primary, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(monthLabel, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(4.dp))
            Text("${Logbook.formatKm(totalKm)} km", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stat("Business", "$businessShare %")
                Stat("Trips", "$tripCount")
            }
        }
    }
}

@Composable
private fun Stat(
    label: String,
    value: String,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AgentBanner(
    trip: Trip,
    onDismiss: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .background(AppColors.Agent, RoundedCornerShape(14.dp))
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Logged by an AI agent", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                "AppFunction logTrip · ${Logbook.formatKm(trip.distanceKm)} km",
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = Color.White) }
    }
}

@Composable
fun TripCard(
    trip: Trip,
    highlighted: Boolean,
) {
    val container by animateColorAsState(if (highlighted) AppColors.AgentContainer else AppColors.Card, label = "card")
    val (chipBg, chipFg, chipLabel) =
        when {
            trip.source == TripSource.AGENT -> Triple(AppColors.Agent, Color.White, "via agent")
            trip.type == TripType.BUSINESS -> Triple(AppColors.PrimaryContainer, AppColors.OnPrimaryContainer, "Business")
            trip.type == TripType.PRIVATE -> Triple(AppColors.PrivateContainer, AppColors.OnPrivateContainer, "Private")
            else -> Triple(AppColors.CommuteContainer, AppColors.OnCommuteContainer, "Commute")
        }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(if (highlighted) 2.dp else 1.dp, if (highlighted) AppColors.Agent else AppColors.Outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(if (trip.source == TripSource.AGENT) AppColors.Agent else chipBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_car),
                    contentDescription = null,
                    tint = if (trip.source == TripSource.AGENT) Color.White else chipFg,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(trip.destination, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(trip.purpose, trip.date.format(dayFormat)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("${Logbook.formatKm(trip.distanceKm)} km", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    chipLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = chipFg,
                    modifier = Modifier.background(chipBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AddTripDialog(
    onDismiss: () -> Unit,
    onSave: (TripInput) -> Unit,
) {
    var destination by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TripType.BUSINESS) }
    val distance = km.replace(',', '.').toDoubleOrNull()
    val error =
        distance?.let {
            runCatching { Logbook.validate(it, destination, purpose, type.name) }.exceptionOrNull()?.message
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(destination, { destination = it }, label = { Text("Destination") }, singleLine = true)
                OutlinedTextField(purpose, { purpose = it }, label = { Text("Purpose") }, singleLine = true)
                OutlinedTextField(
                    km,
                    { km = it },
                    label = { Text("Distance (km)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                if (error != null && destination.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = distance != null && error == null,
                onClick = { onSave(TripInput(destination, purpose, type, distance!!)) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
