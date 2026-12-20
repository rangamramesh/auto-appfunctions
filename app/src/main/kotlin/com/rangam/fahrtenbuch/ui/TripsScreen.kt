package com.rangam.fahrtenbuch.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rangam.fahrtenbuch.R
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.core.Trip
import com.rangam.fahrtenbuch.core.TripSource
import com.rangam.fahrtenbuch.core.TripStatus
import com.rangam.fahrtenbuch.core.TripType
import com.rangam.fahrtenbuch.ui.theme.AppColors
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
fun TripsScreen(
    vm: LogbookViewModel,
    modifier: Modifier = Modifier,
) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val agentTripId by vm.agentTripId.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Trip?>(null) }
    val listState = rememberLazyListState()
    val totals = Reports.totals(trips, YearMonth.now())
    val pending = trips.filter { it.status == TripStatus.NEEDS_CLASSIFICATION }
    val others = trips.filter { it.status != TripStatus.NEEDS_CLASSIFICATION }
    val highlighted = trips.firstOrNull { it.entryId == agentTripId }

    LaunchedEffect(agentTripId) { if (agentTripId != null) listState.animateScrollToItem(0) }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Fahrtenbuch", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(16.dp))
                SummaryCard(YearMonth.now().format(monthFormat), totals.totalKm, totals.businessSharePercent, totals.tripCount)
                Spacer(Modifier.height(8.dp))
            }
            if (highlighted != null) {
                item(key = "agent") { AgentBanner(highlighted, vm::clearAgentHighlight) }
            }
            if (pending.isNotEmpty()) {
                item(key = "pending-title") {
                    Text(
                        "Needs a purpose (${pending.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(pending, key = { "p${it.entryId}" }) { TripCard(it, it.entryId == agentTripId) { selected = it } }
                item(key = "all-title") {
                    Text(
                        "All trips",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            if (trips.isEmpty()) {
                item {
                    Text(
                        "No trips yet. Add one with +, turn on automatic recording in Settings, or ask your assistant to log a trip.",
                        color = AppColors.OnSurfaceVariant,
                    )
                }
            }
            items(others, key = { it.entryId }) { TripCard(it, it.entryId == agentTripId) { selected = it } }
        }
        FloatingActionButton(
            onClick = { showAdd = true },
            containerColor = AppColors.Primary,
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Add trip") }
    }

    if (showAdd) {
        AddTripDialog(onDismiss = { showAdd = false }) { d, p, partner, type, km ->
            vm.addTrip(d, p, partner, type, km)
            showAdd = false
        }
    }
    selected?.let { trip ->
        TripDetailDialog(trip = trip, vm = vm, onDismiss = { selected = null })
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
            Text("${Reports.formatKm(totalKm)} km", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column {
                    Text("Business", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
                    Text("$businessShare %", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Column {
                    Text("Trips", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
                    Text("$tripCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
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
            Text("Changed by an AI agent", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                "${trip.content.destination} · ${Reports.formatKm(trip.content.distanceKm)} km",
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
    onClick: () -> Unit,
) {
    val container by animateColorAsState(if (highlighted) AppColors.AgentContainer else AppColors.Card, label = "card")
    val (chipBg, chipFg, chipLabel) = chipFor(trip)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(if (highlighted) 2.dp else 1.dp, if (highlighted) AppColors.Agent else AppColors.Outline),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(chipBg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_car), contentDescription = null, tint = chipFg, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    trip.content.destination,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (trip.status == TripStatus.VOID) AppColors.OnSurfaceVariant else AppColors.OnSurface,
                )
                Text(
                    listOf(trip.content.purpose, trip.content.businessPartner, trip.content.date.format(dayFormat))
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trip.status == TripStatus.LOCKED) {
                        Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = AppColors.OnSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text("${Reports.formatKm(trip.content.distanceKm)} km", fontWeight = FontWeight.SemiBold)
                }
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

private fun chipFor(trip: Trip): Triple<Color, Color, String> =
    when {
        trip.status == TripStatus.VOID -> Triple(AppColors.SurfaceContainer, AppColors.OnSurfaceVariant, "Cancelled")
        trip.status == TripStatus.NEEDS_CLASSIFICATION -> Triple(AppColors.AgentContainer, AppColors.Agent, "Add purpose")
        trip.source == TripSource.AGENT -> Triple(AppColors.Agent, Color.White, "via agent")
        trip.content.type == TripType.BUSINESS -> Triple(AppColors.PrimaryContainer, AppColors.OnPrimaryContainer, "Business")
        trip.content.type == TripType.PRIVATE -> Triple(AppColors.PrivateContainer, AppColors.OnPrivateContainer, "Private")
        else -> Triple(AppColors.CommuteContainer, AppColors.OnCommuteContainer, "Commute")
    }
