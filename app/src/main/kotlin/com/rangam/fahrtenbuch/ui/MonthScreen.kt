package com.rangam.fahrtenbuch.ui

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rangam.fahrtenbuch.data.Logbook
import com.rangam.fahrtenbuch.data.Trip
import com.rangam.fahrtenbuch.ui.theme.AppColors
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Month totals, the business/private split and a preview of the CSV export. */
@Composable
fun MonthScreen(
    trips: List<Trip>,
    modifier: Modifier = Modifier,
) {
    val month = YearMonth.now()
    val totals = Logbook.totals(trips, month)
    val csvPreview = Logbook.toCsv(trips, month).lines().take(5).joinToString("\n")

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = AppColors.Card),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${Logbook.formatKm(totals.totalKm)} km in ${totals.tripCount} trips", fontWeight = FontWeight.SemiBold)
                SplitBar(totals.businessKm, totals.privateKm, totals.commuteKm)
                Legend(AppColors.Primary, "Business", totals.businessKm)
                Legend(AppColors.OnPrivateContainer, "Private", totals.privateKm)
                Legend(AppColors.OnCommuteContainer, "Commute", totals.commuteKm)
            }
        }
        Text("Export for the tax office", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Ask your agent to \"export my logbook for December\", or run the exportLogbook AppFunction. " +
                "This is the CSV it creates:",
            style = MaterialTheme.typography.bodyMedium,
            color = AppColors.OnSurfaceVariant,
        )
        Text(
            csvPreview,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = AppColors.TerminalText,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(AppColors.Terminal, RoundedCornerShape(14.dp))
                    .padding(14.dp),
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
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(AppColors.SurfaceContainer),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(business to AppColors.Primary, privateKm to AppColors.OnPrivateContainer, commute to AppColors.OnCommuteContainer)
            .filter { it.first > 0 }
            .forEach { (km, color) ->
                Box(Modifier.weight((km / total).toFloat()).fillMaxHeight().background(color))
            }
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
        Text("${Logbook.formatKm(km)} km", fontWeight = FontWeight.Medium)
    }
}
