package com.rangam.fahrtenbuch.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rangam.fahrtenbuch.ui.theme.AppColors

private data class FunctionInfo(val signature: String, val example: String)

private val functions =
    listOf(
        FunctionInfo(
            "logTrip(distanceKm, destination, purpose, tripType, date)",
            "\"Log 42 km to the client in Potsdam\"",
        ),
        FunctionInfo("getMonthSummary(month)", "\"How much did I drive for work in December?\""),
        FunctionInfo("exportLogbook(month)", "\"Export my logbook for the tax office\""),
    )

/** Explains what the app offers to agents and how to call it yourself from a terminal. */
@Composable
fun AgentScreen(
    onResetDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val supported = Build.VERSION.SDK_INT >= 36
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text("AppFunctions", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(
            if (supported) {
                "This app offers 3 functions to AI agents on this device. No AI model runs in the app: " +
                    "the agent turns your sentence into a function call."
            } else {
                "AppFunctions needs Android 16 or later. This device runs API ${Build.VERSION.SDK_INT}, " +
                    "so agents can't call the functions here."
            },
            color = AppColors.OnSurfaceVariant,
        )
        functions.forEach { f ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = AppColors.AgentContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(f.signature, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = AppColors.Agent, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(f.example, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text("Try it from a terminal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            ADB_EXAMPLE,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = AppColors.TerminalText,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(AppColors.Terminal, RoundedCornerShape(14.dp))
                    .padding(14.dp),
        )
        OutlinedButton(onClick = onResetDemo) { Text("Reset demo data") }
    }
}

private const val ADB_EXAMPLE =
    "adb shell \"cmd app_function execute-app-function \\\n" +
        "  --package com.rangam.fahrtenbuch \\\n" +
        "  --function 'com.rangam.fahrtenbuch.appfunctions.\n" +
        "    TripAppFunctionService#logTrip' \\\n" +
        "  --parameters '{...}'\"\n\n" +
        "See README.md for the full commands."
