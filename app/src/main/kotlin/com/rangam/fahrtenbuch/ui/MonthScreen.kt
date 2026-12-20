package com.rangam.fahrtenbuch.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rangam.fahrtenbuch.core.Period
import com.rangam.fahrtenbuch.core.Reports
import com.rangam.fahrtenbuch.data.ExportFormat
import com.rangam.fahrtenbuch.ui.theme.AppColors
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Month totals, the logbook's integrity and the export for the tax office. */
@Composable
fun MonthScreen(
    vm: LogbookViewModel,
    modifier: Modifier = Modifier,
) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val integrity by vm.integrity.collectAsStateWithLifecycle()
    val month = YearMonth.now()
    val totals = Reports.totals(trips, month)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var wholeYear by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = AppColors.Card), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${Reports.formatKm(totals.totalKm)} km in ${totals.tripCount} trips", fontWeight = FontWeight.SemiBold)
                SplitBar(totals.businessKm, totals.privateKm, totals.commuteKm)
                Legend(AppColors.Primary, "Business", totals.businessKm)
                Legend(AppColors.OnPrivateContainer, "Private", totals.privateKm)
                Legend(AppColors.OnCommuteContainer, "Commute", totals.commuteKm)
                if (totals.pendingCount > 0) {
                    Text("${totals.pendingCount} drive(s) still need a purpose and aren't counted yet.", color = AppColors.Agent)
                }
            }
        }

        integrity?.let { report ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(if (report.isIntact) AppColors.CommuteContainer else AppColors.PrivateContainer, RoundedCornerShape(14.dp))
                        .padding(14.dp),
            ) {
                Icon(
                    if (report.isIntact) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (report.isIntact) AppColors.OnCommuteContainer else AppColors.OnPrivateContainer,
                )
                Column(Modifier.padding(start = 12.dp)) {
                    Text(if (report.isIntact) "Logbook intact" else "Logbook damaged", fontWeight = FontWeight.SemiBold)
                    Text(report.message, style = MaterialTheme.typography.bodySmall)
                    Text("Checksum ${report.headHash.take(16)}…", style = MaterialTheme.typography.bodySmall, color = AppColors.OnSurfaceVariant)
                }
            }
        }

        Text("Export", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !wholeYear, onClick = { wholeYear = false }, label = { Text("This month") })
            FilterChip(selected = wholeYear, onClick = { wholeYear = true }, label = { Text("Year ${month.year}") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun share(format: ExportFormat) =
                scope.launch {
                    val period = if (wholeYear) Period.year(month.year) else Period.month(month)
                    context.startActivity(Intent.createChooser(vm.exportIntent(period, format), "Share logbook"))
                }
            Button(onClick = { share(ExportFormat.PDF) }) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Text("  PDF for the tax office")
            }
            OutlinedButton(onClick = { share(ExportFormat.CSV) }) { Text("CSV") }
        }
        Text(
            "Use the PDF for the tax office or your tax advisor, and the CSV for payroll or a spreadsheet. " +
                "Both list every trip, including corrections and cancellations, and end with the totals and the checksum above.",
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun SplitBar(
    business: Double,
    privateKm: Double,
    commute: Double,
) {
    val total = (business + privateKm + commute).takeIf { it > 0 } ?: 1.0
    Row(
        Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(AppColors.SurfaceContainer),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(business to AppColors.Primary, privateKm to AppColors.OnPrivateContainer, commute to AppColors.OnCommuteContainer)
            .filter { it.first > 0 }
            .forEach { (km, color) -> Box(Modifier.weight((km / total).toFloat()).fillMaxHeight().background(color)) }
    }
}

@Composable
private fun Legend(
    color: Color,
    label: String,
    km: Double,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text("  $label", modifier = Modifier.weight(1f))
        Text("${Reports.formatKm(km)} km", fontWeight = FontWeight.Medium)
    }
}
