package com.dartmoortors.ui.osmaps

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dartmoortors.osmaps.OsTileProblem
import java.time.Year

/** Says why OS tiles aren't loading. */
@Composable
fun OsMapProblemBanner(problem: OsTileProblem, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, shadowElevation = 3.dp) {
        Row(
            modifier = Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (problem) {
                    OsTileProblem.OFFLINE ->
                        "No signal. Only OS map areas viewed in the last 24 hours are available."
                    OsTileProblem.SERVICE_UNAVAILABLE ->
                        "OS Maps isn't available right now. Try again later."
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

/** Ordnance Survey requires this while its map is on screen. */
@Composable
fun OsAttribution(modifier: Modifier = Modifier) {
    var showDetails by remember { mutableStateOf(false) }
    val year = remember { Year.now().value }
    Surface(
        onClick = { showDetails = true },
        shape = MaterialTheme.shapes.small,
        modifier = modifier.semantics { contentDescription = "Map data © Ordnance Survey $year" }
    ) {
        Text(
            "© OS $year",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("OK") } },
            title = { Text("OS Maps attribution") },
            text = {
                Text(
                    "Contains OS data © Crown copyright and database rights $year\n\n" +
                        "Map tiles provided by Ordnance Survey via the OS Data Hub API."
                )
            }
        )
    }
}
