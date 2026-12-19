package com.omersusin.ruta.ui.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.omersusin.ruta.R
import com.omersusin.ruta.data.RunRecords
import com.omersusin.ruta.ui.components.RutaCard
import com.omersusin.ruta.ui.components.RutaIconKey

/**
 * Run records on Stats: fastest efforts (1 km to marathon) plus the longest
 * run and total run distance. Shown only once a run mode workout exists.
 * Rows and the header reuse the Stats page components so it looks native.
 */
@Composable
internal fun RunRecordsSection(
    summary: RunRecords.Summary,
    fmtDistanceKm: (Double) -> String,
) {
    if (summary.runCount == 0) return

    SectionHeader(
        title = stringResource(R.string.stats_run_records),
        trailing = stringResource(R.string.stats_runs_count, summary.runCount),
    )
    RutaCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            summary.bestEfforts.forEach { best ->
                RecordRow(
                    icon = RutaIconKey.Trophy,
                    label = stringResource(effortLabel(best.effort)),
                    value = RunRecords.formatClock(best.seconds),
                )
            }
            RecordRow(
                icon = RutaIconKey.Gauge,
                label = stringResource(R.string.stats_run_longest),
                value = fmtDistanceKm(summary.longestRunMeters / 1000.0),
            )
            RecordRow(
                icon = RutaIconKey.Route,
                label = stringResource(R.string.stats_run_distance),
                value = fmtDistanceKm(summary.totalMeters / 1000.0),
                last = true,
            )
        }
    }
}

private fun effortLabel(effort: RunRecords.Effort): Int = when (effort) {
    RunRecords.Effort.ONE_KM -> R.string.effort_one_km
    RunRecords.Effort.ONE_MILE -> R.string.effort_one_mile
    RunRecords.Effort.FIVE_KM -> R.string.effort_five_km
    RunRecords.Effort.TEN_KM -> R.string.effort_ten_km
    RunRecords.Effort.HALF_MARATHON -> R.string.effort_half_marathon
    RunRecords.Effort.MARATHON -> R.string.effort_marathon
}
