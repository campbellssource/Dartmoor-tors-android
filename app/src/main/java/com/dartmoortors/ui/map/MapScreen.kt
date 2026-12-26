package com.dartmoortors.ui.map

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.*
import com.dartmoortors.data.model.Access
import com.dartmoortors.data.model.Photo
import com.dartmoortors.data.model.TorWithVisitState
import com.dartmoortors.data.repository.TorWithDistance
import com.dartmoortors.ui.components.TorDetailSheet
import com.dartmoortors.ui.map.TrackingMode
import com.dartmoortors.ui.theme.Purple
import com.dartmoortors.osmaps.MapLayers
import com.dartmoortors.ui.osmaps.OsAttribution
import com.dartmoortors.ui.osmaps.OsMapProblemBanner
import com.dartmoortors.ui.osmaps.OsMapsPurchaseSheet
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max

private const val TAG = "MapScreen"

private val NO_LABELS = MapStyleOptions(
    """[{"elementType": "labels", "stylers": [{"visibility": "off"}]}]"""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    isOnScreen: Boolean,
    onTorSelected: (String) -> Unit
) {
    val context = LocalContext.current
    val mapItems by viewModel.mapItems.collectAsState()
    val selectedTor by viewModel.selectedTor.collectAsState()
    val mapType by viewModel.mapType.collectAsState()
    val showOsMap = mapType == MapLayers.OS_MAPS
    val osMapProblem by viewModel.osMapStatus.problem.collectAsState()
    val osMapReloads by viewModel.osMapStatus.reloads.collectAsState()
    val showOsMapsPurchase by viewModel.showOsMapsPurchase.collectAsState()
    val osMapsRemoved by viewModel.osMapsRemoved.collectAsState()
    val cameraTarget by viewModel.cameraTarget.collectAsState()
    val cameraZoom by viewModel.cameraZoom.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    
    // Photos layer state
    val showPhotosLayer by viewModel.showPhotosLayer.collectAsState()
    val mapPhotos by viewModel.mapPhotos.collectAsState()
    val selectedPhoto by viewModel.selectedPhoto.collectAsState()
    val nearbyTorsForPhoto by viewModel.nearbyTorsForPhoto.collectAsState()
    val isLoadingPhotos by viewModel.isLoadingPhotos.collectAsState()
    
    // Location state
    val currentLocation by viewModel.currentLocation.collectAsState()
    val trackingMode by viewModel.trackingMode.collectAsState()
    val isLocationEnabled by viewModel.isLocationEnabled.collectAsState()
    
    // Compass line of sight state
    val showCompassLine by viewModel.showCompassLine.collectAsState()
    val compassAccuracy by viewModel.compassAccuracy.collectAsState()
    val hasCompass = remember { viewModel.hasCompass() }
    
    // Permission state
    var hasLocationPermission by remember { mutableStateOf(viewModel.hasLocationPermission()) }
    var showLocationDenied by remember { mutableStateOf(false) }
    var hasPhotoPermission by remember { mutableStateOf(viewModel.hasPhotoPermission()) }
    
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasLocationPermission = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (hasLocationPermission) {
            viewModel.startLocationTracking()
        } else {
            showLocationDenied = true
        }
    }
    
    val photoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPhotoPermission = granted
        if (granted) {
            viewModel.setShowPhotosLayer(true)
        }
    }
    
    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            viewModel.startLocationTracking()
        }
    }

    // Permissions can change in Settings while the app is in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                hasLocationPermission = viewModel.hasLocationPermission()
                hasPhotoPermission = viewModel.hasPhotoPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(MapViewModel.DARTMOOR_CENTER, MapViewModel.DEFAULT_ZOOM)
    }
    
    var isUserMovingCamera by remember { mutableStateOf(false) }
    
    LaunchedEffect(cameraPositionState.isMoving) {
        // Only a gesture counts. Following the user moves the camera too, and mustn't turn itself off.
        isUserMovingCamera = cameraPositionState.isMoving &&
            cameraPositionState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE
        if (isUserMovingCamera) viewModel.onUserCameraMove()
    }
    
    LaunchedEffect(cameraTarget) {
        cameraTarget?.let { target ->
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(target, cameraZoom),
                durationMs = 500
            )
            viewModel.clearCameraTarget()
        }
    }
    
    // Waits for the zoom to where the user is, which a second camera move would cancel.
    LaunchedEffect(currentLocation, trackingMode, isOnScreen, cameraTarget) {
        if (isOnScreen && cameraTarget == null && trackingMode == TrackingMode.FOLLOW && currentLocation != null && !isUserMovingCamera) {
            val location = currentLocation!!
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLng(LatLng(location.latitude, location.longitude)),
                durationMs = 300
            )
        }
    }
    
    // The heading changes many times a second. Reading it here, not in the composition, saves
    // redrawing every marker each time.
    LaunchedEffect(trackingMode, isOnScreen) {
        if (!isOnScreen || trackingMode != TrackingMode.FOLLOW_COMPASS) return@LaunchedEffect
        combine(viewModel.compassHeading, viewModel.currentLocation, ::Pair).collectLatest { (compassHeading, location) ->
            if (location == null || isUserMovingCamera) return@collectLatest
            val newPosition = CameraPosition.Builder()
                .target(LatLng(location.latitude, location.longitude))
                .zoom(cameraPositionState.position.zoom)
                .bearing(compassHeading)
                .tilt(45f)
                .build()
            cameraPositionState.animate(
                CameraUpdateFactory.newCameraPosition(newPosition),
                durationMs = 100
            )
        }
    }
    
    val googleMapType = when (mapType) {
        1 -> MapType.SATELLITE
        2 -> MapType.TERRAIN
        3 -> MapType.HYBRID
        else -> MapType.NORMAL
    }
    
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    
    Box(modifier = Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = MapProperties(
                mapType = googleMapType,
                // Google draws its place names on top of tiles, so hide them unless OS can't load.
                mapStyleOptions = if (showOsMap && osMapProblem == null) NO_LABELS else null,
                // OS detail runs out beyond this.
                maxZoomPreference = if (showOsMap) 18f else 21f,
                isMyLocationEnabled = hasLocationPermission
            ),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                myLocationButtonEnabled = false,
                compassEnabled = true
            )
        ) {
            if (showOsMap) {
                val tileState = rememberTileOverlayState()
                LaunchedEffect(osMapReloads) {
                    if (osMapReloads > 0) tileState.clearTileCache()
                }
                TileOverlay(tileProvider = viewModel.osTiles, state = tileState, fadeIn = false)
            }

            // T2-04: clustering removed. Every tor is rendered as a native Marker with a
            // cached BitmapDescriptor icon (see rememberTorMarkerIcons). Sharing a handful
            // of pre-rendered bitmaps across all ~930 markers keeps pan/zoom smooth without
            // the Compose-per-marker cost that previously forced clustering.
            val torIcons = rememberTorMarkerIcons()
            mapItems.forEach { item ->
                key(item.id) {
                    val markerState = rememberMarkerState(key = item.id, position = item.position)
                    Marker(
                        state = markerState,
                        icon = torIcons.iconFor(item),
                        title = item.title,
                        onClick = {
                            onTorSelected(item.id)
                            true
                        }
                    )
                }
            }

            // Show the selected tor with a larger grey marker if it's not in the active collection
            selectedTor?.let { torWithState ->
                if (!torWithState.isInActiveCollection) {
                    key("selected-out-of-collection", torWithState.tor.id) {
                        val selectedState = rememberMarkerState(
                            key = torWithState.tor.id,
                            position = LatLng(torWithState.tor.latitude, torWithState.tor.longitude)
                        )
                        Marker(
                            state = selectedState,
                            icon = torIcons.selectedOutOfCollection,
                            title = torWithState.tor.name
                        )
                    }
                }
            }

            // Compass line of sight
            if (isOnScreen && showCompassLine && hasLocationPermission) {
                CompassLine(viewModel, cameraPositionState)
            }
            
            // Photo markers (purple pins)
            if (showPhotosLayer) {
                mapPhotos.forEach { photo ->
                    if (photo.latitude != null && photo.longitude != null) {
                        Marker(
                            state = rememberMarkerState(key = photo.uri.toString(), position = LatLng(photo.latitude, photo.longitude)),
                            title = photo.displayName ?: "Photo",
                            icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET),
                            onClick = {
                                viewModel.selectPhoto(photo)
                                true
                            }
                        )
                    }
                }
            }
        }
        
        // Map controls
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FloatingActionButton(
                onClick = { viewModel.resetToDefaultView() },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Icon(Icons.Default.ZoomOutMap, contentDescription = "Reset to Dartmoor")
            }

            var showMapTypeMenu by remember { mutableStateOf(false) }
            Box {
                FloatingActionButton(
                    onClick = { showMapTypeMenu = true },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Icon(Icons.Default.Layers, contentDescription = "Map Type")
                }
                
                DropdownMenu(
                    expanded = showMapTypeMenu,
                    onDismissRequest = { showMapTypeMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Normal") },
                        onClick = { viewModel.setMapType(0); showMapTypeMenu = false },
                        leadingIcon = { if (mapType == 0) Icon(Icons.Default.Check, null) }
                    )
                    DropdownMenuItem(
                        text = { Text("Satellite") },
                        onClick = { viewModel.setMapType(1); showMapTypeMenu = false },
                        leadingIcon = { if (mapType == 1) Icon(Icons.Default.Check, null) }
                    )
                    DropdownMenuItem(
                        text = { Text("Terrain") },
                        onClick = { viewModel.setMapType(2); showMapTypeMenu = false },
                        leadingIcon = { if (mapType == 2) Icon(Icons.Default.Check, null) }
                    )
                    DropdownMenuItem(
                        text = { Text("Hybrid") },
                        onClick = { viewModel.setMapType(3); showMapTypeMenu = false },
                        leadingIcon = { if (mapType == 3) Icon(Icons.Default.Check, null) }
                    )
                    if (viewModel.osMapsAvailable) {
                        DropdownMenuItem(
                            text = { Text("OS Maps") },
                            onClick = { viewModel.setMapType(MapLayers.OS_MAPS); showMapTypeMenu = false },
                            leadingIcon = { if (showOsMap) Icon(Icons.Default.Check, null) }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Show Photos") },
                        onClick = { 
                            if (showPhotosLayer) {
                                viewModel.setShowPhotosLayer(false)
                            } else {
                                if (hasPhotoPermission) {
                                    viewModel.setShowPhotosLayer(true)
                                } else {
                                    photoPermissionLauncher.launch(viewModel.getRequiredPhotoPermission())
                                }
                            }
                            showMapTypeMenu = false
                        },
                        leadingIcon = { 
                            if (showPhotosLayer) Icon(Icons.Default.Check, null, tint = Purple)
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.PhotoLibrary, 
                                contentDescription = null,
                                tint = if (showPhotosLayer) Purple else LocalContentColor.current
                            )
                        }
                    )
                }
            }
        }
        
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            // Calibration hint: shown while the bearing line is active but the compass
            // can't be trusted (T4-11). Tells the user how to fix it.
            if (hasLocationPermission && hasCompass && showCompassLine && compassAccuracy.needsCalibration) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    tonalElevation = 3.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier.widthIn(max = 240.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Compass needs calibrating — wave your phone in a figure-8.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Bearing line button — only when the device actually has a compass.
            if (hasLocationPermission && hasCompass) {
                FloatingActionButton(
                    onClick = { viewModel.toggleCompassLine() },
                    containerColor = if (showCompassLine) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.NearMe,
                        contentDescription = "Compass Line of Sight",
                        tint = if (showCompassLine) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
            
            FloatingActionButton(
                onClick = {
                    if (hasLocationPermission) {
                        viewModel.cycleTrackingMode()
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                containerColor = when (trackingMode) {
                    TrackingMode.NONE -> MaterialTheme.colorScheme.surface
                    TrackingMode.FOLLOW -> MaterialTheme.colorScheme.primaryContainer
                    TrackingMode.FOLLOW_COMPASS -> MaterialTheme.colorScheme.primary
                }
            ) {
                Icon(
                    imageVector = when (trackingMode) {
                        TrackingMode.NONE -> Icons.Default.MyLocation
                        TrackingMode.FOLLOW -> Icons.Default.MyLocation
                        TrackingMode.FOLLOW_COMPASS -> Icons.Default.Explore
                    },
                    contentDescription = "My Location",
                    tint = when (trackingMode) {
                        TrackingMode.NONE -> MaterialTheme.colorScheme.onSurface
                        TrackingMode.FOLLOW -> MaterialTheme.colorScheme.onPrimaryContainer
                        TrackingMode.FOLLOW_COMPASS -> MaterialTheme.colorScheme.onPrimary
                    }
                )
            }
        }
        
        if (showOsMap) {
            // Sits above the Google logo, which must stay visible too.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, end = 88.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                osMapProblem?.let { OsMapProblemBanner(it, onRetry = viewModel.osMapStatus::retry) }
                OsAttribution()
            }
        }

        if (isOnScreen && showOsMapsPurchase) {
            OsMapsPurchaseSheet(
                store = viewModel.osMapsStore,
                onUnlocked = viewModel::onOsMapsUnlocked,
                onDismiss = viewModel::dismissOsMapsPurchase
            )
        }

        if (isOnScreen && showLocationDenied) {
            AlertDialog(
                onDismissRequest = { showLocationDenied = false },
                title = { Text("Location is off") },
                text = { Text("Allow location in Settings to see where you are on the map.") },
                confirmButton = {
                    TextButton(onClick = {
                        showLocationDenied = false
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) { Text("Open Settings") }
                },
                dismissButton = {
                    TextButton(onClick = { showLocationDenied = false }) { Text("Not now") }
                }
            )
        }

        if (isOnScreen && osMapsRemoved) {
            AlertDialog(
                onDismissRequest = viewModel::dismissOsMapsRemoved,
                confirmButton = {
                    TextButton(onClick = viewModel::dismissOsMapsRemoved) { Text("OK") }
                },
                title = { Text("OS Maps is no longer available") },
                text = { Text("The purchase was refunded or removed, so the map has gone back to the previous layer.") }
            )
        }

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        
        error?.let { errorMessage ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            ) {
                Text(errorMessage)
            }
        }

        selectedTor?.takeIf { isOnScreen }?.let { torWithState ->
            ModalBottomSheet(
                onDismissRequest = { viewModel.deselectTor() },
                sheetState = sheetState
            ) {
                TorDetailSheet(
                    torWithState = torWithState,
                    onMarkVisited = { viewModel.markTorAsVisited(torWithState.tor.id) },
                    onUnmarkVisited = { viewModel.unmarkTorAsVisited(torWithState.tor.id) },
                    onDateChanged = { date -> viewModel.updateVisitedDate(torWithState.tor.id, date) },
                    onPhotoSelected = { uri -> viewModel.setTorPhoto(torWithState.tor.id, uri.toString()) },
                    onPhotoRemoved = { viewModel.removeTorPhoto(torWithState.tor.id) }
                )
            }
        }
        
        selectedPhoto?.takeIf { isOnScreen }?.let { photo ->
            val photoSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { viewModel.deselectPhoto() },
                sheetState = photoSheetState
            ) {
                PhotoPreviewSheet(
                    photo = photo,
                    nearbyTors = nearbyTorsForPhoto,
                    onTorSelected = { torId -> viewModel.associatePhotoWithTor(photo, torId) },
                    onDismiss = { viewModel.deselectPhoto() }
                )
            }
        }
    }
}

/** On its own, so that only the line is redrawn as the phone turns. */
@Composable
@GoogleMapComposable
private fun CompassLine(viewModel: MapViewModel, cameraPositionState: CameraPositionState) {
    val location by viewModel.currentLocation.collectAsState()
    val heading by viewModel.compassHeading.collectAsState()
    val start = location?.let { LatLng(it.latitude, it.longitude) } ?: return
    val zoom = cameraPositionState.position.zoom
    val end = remember(start, heading, zoom) { viewModel.calculateCompassLineEndpoint(zoom) } ?: return
    Polyline(points = listOf(start, end), color = Color.Red, width = 8f)
}

@Composable
private fun PhotoPreviewSheet(
    photo: Photo,
    nearbyTors: List<TorWithDistance>,
    onTorSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateFormatter = remember { SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.getDefault()) }
    
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(photo.uri)
                .size(600, 400)
                .crossfade(true)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build(),
            contentDescription = "Photo preview",
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(MaterialTheme.shapes.medium),
            contentScale = ContentScale.Crop
        )
        
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = dateFormatter.format(Date(photo.dateTaken)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        if (nearbyTors.isEmpty()) {
            Text(
                text = "No tors within 100m of this photo",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = "Nearby tors",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.heightIn(max = 200.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(nearbyTors) { torWithDistance ->
                    NearbyTorItem(
                        torWithDistance = torWithDistance,
                        onClick = { onTorSelected(torWithDistance.tor.id) }
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }
}

@Composable
private fun NearbyTorItem(
    torWithDistance: TorWithDistance,
    onClick: () -> Unit
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = torWithDistance.tor.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${torWithDistance.distanceMeters.toInt()}m away • ${torWithDistance.tor.heightMeters}m",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.Add, contentDescription = "Associate", tint = MaterialTheme.colorScheme.primary)
        }
    }
}
