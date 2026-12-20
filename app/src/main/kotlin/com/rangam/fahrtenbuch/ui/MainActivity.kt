package com.rangam.fahrtenbuch.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rangam.fahrtenbuch.FahrtenbuchApp
import com.rangam.fahrtenbuch.data.TripRepository
import com.rangam.fahrtenbuch.ui.theme.FahrtenbuchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as FahrtenbuchApp).tripRepository
        setContent {
            FahrtenbuchTheme { FahrtenbuchRoot(repository) }
        }
    }
}

private enum class Tab(val label: String) { TRIPS("Trips"), MONTH("Month"), AGENT("AppFunctions") }

@Composable
private fun FahrtenbuchRoot(repository: TripRepository) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val trips by repository.trips.collectAsState()
    val agentTripId by repository.lastAgentTripId.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { repository.ensureLoaded() }

    // A trip logged by an agent always brings the user back to the list, where it's highlighted.
    LaunchedEffect(agentTripId) { if (agentTripId != null) tab = Tab.TRIPS.ordinal }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t.ordinal,
                        onClick = { tab = t.ordinal },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.TRIPS -> Icons.Filled.List
                                    Tab.MONTH -> Icons.Filled.DateRange
                                    Tab.AGENT -> Icons.Filled.Info
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (Tab.entries[tab]) {
            Tab.TRIPS ->
                TripsScreen(
                    trips = trips,
                    highlightedTripId = agentTripId,
                    onDismissHighlight = repository::clearAgentHighlight,
                    onAddTrip = { input -> scope.launchAdd(repository, input) },
                    modifier = modifier,
                )
            Tab.MONTH -> MonthScreen(trips = trips, modifier = modifier)
            Tab.AGENT -> AgentScreen(onResetDemo = { scope.launchReset(repository) }, modifier = modifier)
        }
    }
}
