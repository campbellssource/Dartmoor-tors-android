package com.dartmoortors.ui.search

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.dartmoortors.data.model.Access
import com.dartmoortors.data.model.TorSortOption
import com.dartmoortors.data.model.TorWithVisitState
import com.dartmoortors.data.model.formatDistance
import com.dartmoortors.ui.theme.Green
import com.dartmoortors.ui.theme.Orange
import com.dartmoortors.ui.theme.Teal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onTorClick: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val searchQuery = viewModel.searchQuery
    val filteredTors by viewModel.filteredTors.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val showAccessible by viewModel.showAccessible.collectAsState()
    val showVisited by viewModel.showVisited.collectAsState()
    val showUnvisited by viewModel.showUnvisited.collectAsState()
    
    val focusManager = LocalFocusManager.current
    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { if (viewModel.hasLocationPermission()) viewModel.startLocation() }
    // A new search, filter or order starts at the top. Coming back to the tab keeps its place.
    val listState = rememberLazyListState()
    val listInputs = listOf(searchQuery, sortOption, showAccessible, showVisited, showUnvisited).joinToString("|")
    var shownInputs by rememberSaveable { mutableStateOf(listInputs) }
    LaunchedEffect(listInputs) {
        if (listInputs != shownInputs) {
            shownInputs = listInputs
            listState.scrollToItem(0)
        }
    }

    var showSortMenu by remember { mutableStateOf(false) }
    
    Column(modifier = Modifier.fillMaxSize()) {
        // Search bar
        // A plain text field, because Material's search bar has a fixed height that cuts off large text.
        TextField(
            value = searchQuery,
            onValueChange = { viewModel.onSearchQueryChange(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp),
            placeholder = { Text("Search tors…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            // Autocorrect turns "Hound Tor" into "Found Tor".
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrect = false,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )
        
        // Filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Chips wrap when text is large, so the sort button always stays on screen.
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showAccessible,
                    onClick = { viewModel.toggleAccessible() },
                    label = { Text("Accessible") }
                )
                FilterChip(
                    selected = showVisited,
                    onClick = { viewModel.toggleVisited() },
                    label = { Text("Visited") }
                )
                FilterChip(
                    selected = showUnvisited,
                    onClick = { viewModel.toggleUnvisited() },
                    label = { Text("Unvisited") }
                )
            }
            
            // Sort button
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.Default.Sort, contentDescription = "Sort")
                }
                
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false }
                ) {
                    TorSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.displayName) },
                            onClick = {
                                viewModel.setSortOption(option)
                                if (option == TorSortOption.DISTANCE && !viewModel.hasLocationPermission()) {
                                    locationPermission.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                                showSortMenu = false
                            },
                            leadingIcon = {
                                if (sortOption == option) {
                                    Icon(Icons.Default.Check, null)
                                }
                            }
                        )
                    }
                }
            }
        }
        
        // Results count
        Text(
            text = "${filteredTors.size} ${if (filteredTors.size == 1) "tor" else "tors"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        
        // Tor list
        if (filteredTors.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.TopCenter // clear of the keyboard
            ) {
                Text(
                    text = "No tors found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                // No keys: with them the list would follow its top tor to a new place in the order.
                items(filteredTors) { torWithState ->
                    TorListItem(
                        torWithState = torWithState,
                        onClick = { onTorClick(torWithState.tor.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TorListItem(
    torWithState: TorWithVisitState,
    onClick: () -> Unit
) {
    val tor = torWithState.tor
    val access = Access.fromString(tor.access)

    val color = when {
        torWithState.isVisited -> Green
        access.isAccessible -> Teal
        else -> Orange
    }

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = {
            Text(
                text = tor.name,
                color = if (!access.isAccessible) Orange else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            Column {
                val distance = torWithState.distanceMeters?.let { " • ${formatDistance(it)} away" }.orEmpty()
                Text("${tor.heightMeters}m • ${tor.classification}$distance")
                if (!torWithState.isInActiveCollection) {
                    Text(
                        text = "Not in active Collection",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        leadingContent = {
            Icon(
                imageVector = if (torWithState.isVisited) Icons.Default.CheckCircle else Icons.Default.Place,
                contentDescription = if (torWithState.isVisited) "Visited" else null,
                tint = color
            )
        },
        trailingContent = {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    )
    HorizontalDivider()
}
