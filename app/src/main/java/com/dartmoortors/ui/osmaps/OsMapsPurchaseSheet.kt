package com.dartmoortors.ui.osmaps

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dartmoortors.billing.OsMapsStore
import com.dartmoortors.billing.OsMapsStore.Outcome
import kotlinx.coroutines.launch

/** Offers the OS Maps layer. Calls [onUnlocked] once it has been bought or restored. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OsMapsPurchaseSheet(store: OsMapsStore, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val activity = LocalContext.current as? ComponentActivity
    val scope = rememberCoroutineScope()
    val unlocked by store.isUnlocked.collectAsState()
    var price by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun loadPrice() {
        working = true
        price = store.price()
        message = if (price == null) OsMapsStore.UNREACHABLE else null
        working = false
    }

    fun run(action: suspend () -> Outcome) {
        scope.launch {
            working = true
            message = when (val outcome = action()) {
                Outcome.Unlocked, Outcome.Cancelled -> null
                Outcome.Pending ->
                    "This purchase is waiting for approval. OS Maps will unlock once it's approved."
                is Outcome.Failed -> outcome.message
            }
            working = false
        }
    }

    LaunchedEffect(Unit) { loadPrice() }
    // Covers buying, restoring, and approval arriving while the sheet is open.
    LaunchedEffect(unlocked) { if (unlocked) onUnlocked() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "OS Maps",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            Text("See tors on the detailed Ordnance Survey map, with footpaths, contours and rock features.")
            Feature(Icons.Default.Map, "Explorer 1:25 000 and Landranger 1:50 000 mapping of Dartmoor")
            Feature(Icons.Default.Verified, "One payment, no subscription")
            Feature(
                Icons.Default.SignalCellularAlt,
                "Needs signal to load. Areas you've viewed stay available for up to 24 hours."
            )
            message?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Button(
                onClick = {
                    if (price == null) scope.launch { loadPrice() } else run { store.buy(activity) }
                },
                enabled = !working,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        price != null -> "Buy for $price"
                        working -> "Loading…"
                        else -> "Try again"
                    }
                )
            }
            TextButton(
                onClick = { run { store.restore() } },
                enabled = !working,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Restore purchase") }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
