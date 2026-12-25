package com.dartmoortors.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.dartmoortors.data.model.Access
import com.dartmoortors.data.model.TorWithVisitState
import com.dartmoortors.ui.theme.Orange
import java.io.File
import com.dartmoortors.util.VisitDates
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TorDetailSheet(
    torWithState: TorWithVisitState,
    onMarkVisited: () -> Unit,
    onUnmarkVisited: () -> Unit,
    onDateChanged: (Long) -> Unit,
    onPhotoSelected: (Uri) -> Unit,
    onPhotoRemoved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tor = torWithState.tor
    val context = LocalContext.current
    val access = Access.fromString(tor.access)
    val dateFormatter = remember { SimpleDateFormat("d MMMM yyyy", Locale.getDefault()) }
    
    // Date picker state
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    
    // Photo picker launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            // Take persistent permission so the URI remains valid after app restart
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                // Some URIs don't support persistent permissions - continue anyway
                // The photo may become inaccessible after restart
            }
            onPhotoSelected(it)
        }
    }

    // Camera capture launcher (T1-02). Captures to an app-private file exposed via a
    // FileProvider; on success the same onPhotoSelected callback used by the gallery
    // picker attaches it to the tor, so both sources are stored identically.
    // Saved, because Android often closes the app while the camera is open.
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) pendingCameraUri?.let { onPhotoSelected(it) }
        pendingCameraUri = null
    }

    // Controls the "Take Photo / Choose from Gallery" source chooser.
    var showPhotoSourceDialog by rememberSaveable { mutableStateOf(false) }

    val launchGallery: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }
    val launchCamera: () -> Unit = {
        val uri = createImageCaptureUri(context)
        pendingCameraUri = uri
        // Grant every camera app write access to the capture URI. TakePicture passes
        // the URI via EXTRA_OUTPUT (not intent data), so the system doesn't auto-grant
        // it on all OEMs — without this the capture can silently fail.
        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        context.packageManager
            .queryIntentActivities(captureIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .forEach { resolveInfo ->
                context.grantUriPermission(
                    resolveInfo.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        try {
            cameraLauncher.launch(uri)
        } catch (e: ActivityNotFoundException) {
            pendingCameraUri = null
            Toast.makeText(context, "No camera app available", Toast.LENGTH_SHORT).show()
        }
    }

    // Track image loading state
    var imageLoadState by remember { mutableStateOf<AsyncImagePainter.State?>(null) }
    
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Inset the scroll *viewport* above the system navigation bar so no
            // content rests behind it at any scroll position (incl. the partial
            // detent on first open). Must come BEFORE verticalScroll — placed
            // after, the inset lands inside the scroll content and only pads the
            // very end, leaving mid-scroll content (e.g. the Edit button) behind
            // the nav bar. Mirrors the map screen's inset handling.
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Hero Photo Section (only visible for visited tors)
        if (torWithState.isVisited) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // Slim without a photo, so small phones still show "Bagged on" below it.
                    .then(if (torWithState.visitedTor?.photoUri == null) Modifier else Modifier.height(200.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val photoUri = torWithState.visitedTor?.photoUri
                
                if (photoUri != null) {
                    // Show photo
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(photoUri)
                            .size(800, 400) // Target size for memory efficiency
                            .crossfade(true)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        contentDescription = "Photo of ${tor.name}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        onState = { state -> imageLoadState = state }
                    )
                    
                    // Loading indicator
                    if (imageLoadState is AsyncImagePainter.State.Loading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    
                    // Error state - show broken photo indicator
                    if (imageLoadState is AsyncImagePainter.State.Error) {
                        BrokenPhotoIndicator(
                            onReplaceClick = { showPhotoSourceDialog = true },
                            onRemoveClick = onPhotoRemoved
                        )
                    } else {
                        // Overlay buttons for change/remove
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.3f)),
                                        startY = 150f
                                    )
                                )
                        )
                        
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = { showPhotoSourceDialog = true }
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Change photo")
                            }
                            FilledTonalIconButton(onClick = onPhotoRemoved) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove photo")
                            }
                        }
                    }
                } else {
                    // No photo - show add prompt
                    AddPhotoPrompt(
                        onClick = { showPhotoSourceDialog = true }
                    )
                }
            }
        }
        
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .padding(top = if (torWithState.isVisited) 16.dp else 0.dp, bottom = 24.dp)
        ) {
        // Heading: Tor name
        Text(
            text = tor.name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Rows wrap, so nothing is squashed when text is large.
        // Sub heading: [height] [tor category with link]
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${tor.heightMeters}m height.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            tor.classification?.let { classification ->
                Text(
                    text = "Type:",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = classification,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.torsofdartmoor.co.uk/about.php#classification"))
                        context.startActivity(intent)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Further sub heading: [Access status] [not in collection]
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = access.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = if (access.isAccessible) MaterialTheme.colorScheme.onSurfaceVariant else Orange
            )
            if (!torWithState.isInActiveCollection) {
                Text(
                    text = "Not in selected collection",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Bagged status area
        if (torWithState.isVisited) {
            // Visited state: date with edit button
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                FlowRow(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Bagged on",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = torWithState.visitedTor?.let {
                                dateFormatter.format(Date(it.visitedDate))
                            } ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    TextButton(onClick = { showDatePicker = true }) {
                        Text("Edit")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = onUnmarkVisited,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Remove from Bagged")
            }
        } else {
            // Not visited: full width button "Bag this tor"
            Button(
                onClick = onMarkVisited,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Bag this tor")
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        HorizontalDivider()

        Spacer(modifier = Modifier.height(16.dp))

        // Detail section
        // Grid reference with OS Maps link
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                modifier = Modifier.align(Alignment.CenterVertically),
                text = "OS Grid: ${tor.osGridRef}",
                style = MaterialTheme.typography.bodyLarge
            )
            TextButton(
                onClick = { openOsMaps(context, tor.latitude, tor.longitude) }
            ) {
                Text("OS Maps")
            }
        }

        // Coordinates with Google Maps link
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                modifier = Modifier.align(Alignment.CenterVertically),
                text = "Lat: ${"%.4f".format(tor.latitude)}, Long: ${"%.4f".format(tor.longitude)}",
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(
                onClick = {
                    openGoogleMaps(context, tor.latitude, tor.longitude, tor.name)
                }
            ) {
                Text("Google Maps")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Tors of Dartmoor link with UTM
        tor.torsOfDartmoorURL?.let { url ->
            OutlinedButton(
                onClick = {
                    val urlWithUtm = "$url&utm_source=dartmoortorsapp-tordetail&utm_medium=android"
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(urlWithUtm))
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Language, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("View on torsofdartmoor.co.uk")
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        // Wikipedia link
        tor.wikipediaURL?.let { url ->
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.MenuBook, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Read about on Wikipedia")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        HorizontalDivider()

        Spacer(modifier = Modifier.height(16.dp))

        // Metadata section
        Text(
            text = "Details",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(8.dp))

        tor.parish?.let { parish ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Parish",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = parish,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        tor.rockType?.let { rockType ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Rock Type",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = rockType,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Collections section
        tor.collections?.takeIf { it.isNotEmpty() }?.let { collections ->
            Spacer(modifier = Modifier.height(16.dp))

            HorizontalDivider()

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Collections",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = collections.map { collectionDisplayName(it) }.distinct().sorted().joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Share button
        Button(
            onClick = {
                val shareText = buildString {
                    appendLine(tor.name)
                    append("${tor.heightMeters}m")
                    tor.parish?.let { append(" | $it") }
                    appendLine()
                    appendLine("OS Grid: ${tor.osGridRef}")
                    appendLine("Lat: ${"%.6f".format(tor.latitude)}, Long: ${"%.6f".format(tor.longitude)}")
                    appendLine()
                    appendLine("Open in Dartmoor Tors: https://dartmoortors.com/tor/${tor.id}")
                    tor.torsOfDartmoorURL?.let { appendLine("Tors of Dartmoor: $it") }
                    append("Google Maps: https://maps.google.com/?q=${tor.latitude},${tor.longitude}")
                }
                val sendIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    type = "text/plain"
                }
                val shareIntent = Intent.createChooser(sendIntent, "Share ${tor.name}")
                context.startActivity(shareIntent)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Share")
        }
        }
    }
    
    // Photo source chooser (T1-02): take a new photo or pick from the gallery.
    if (showPhotoSourceDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoSourceDialog = false },
            title = { Text("Add photo") },
            text = { Text("Take a new photo or choose one from your gallery.") },
            confirmButton = {
                TextButton(onClick = {
                    showPhotoSourceDialog = false
                    launchCamera()
                }) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Take Photo")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPhotoSourceDialog = false
                    launchGallery()
                }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Gallery")
                }
            }
        )
    }

    // Date picker dialog
    if (showDatePicker) {
        val today = remember { VisitDates.toPicker(System.currentTimeMillis()) }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = torWithState.visitedTor?.let { VisitDates.toPicker(it.visitedDate) } ?: today,
            selectableDates = remember {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { onDateChanged(VisitDates.fromPicker(it)) }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            // In landscape the calendar is taller than the screen and would push the buttons off it.
            val maxHeight = (LocalConfiguration.current.screenHeightDp - 130).dp
            DatePicker(
                state = datePickerState,
                modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState())
            )
        }
    }
}

/** Opens the phone's maps app, or Google Maps on the web if there isn't one. */
private fun openGoogleMaps(context: Context, latitude: Double, longitude: Double, name: String) {
    val place = "$latitude,$longitude"
    val links = listOf(
        "geo:$place?q=$place(${Uri.encode(name)})",
        "https://www.google.com/maps/search/?api=1&query=$place"
    )
    for (link in links) {
        try {
            return context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: ActivityNotFoundException) {
            // Try the next one.
        }
    }
    Toast.makeText(context, "Couldn't open Google Maps", Toast.LENGTH_SHORT).show()
}

private const val OS_MAPS_PACKAGE = "uk.co.ordnancesurvey.osmaps"

/**
 * Open the given coordinates in OS Maps (T1-03).
 *
 * Root cause of the original bug: Android was using an incorrect URL
 * (`https://osmaps.com/map?lat=...`) that is neither the OS Maps app's deep-link scheme
 * nor its current web format, so the system just opened a browser on the wrong page.
 *
 * Fix: mirror the (working) iOS implementation in TorPlaceCard.openInOSMaps():
 *   - App deep link via the custom scheme: osmaps://{lat},{lon},{zoom}/pin
 *   - Web fallback (newer format):         https://explore.osmaps.com/pin?pinCoordinates={lat},{lon}
 *
 * We target the OS Maps package explicitly on the app intent (requires the <queries> entry
 * in the manifest for Android 11+ visibility); if the app isn't installed / can't handle
 * the scheme, we fall back to the web URL in a browser.
 */
private fun openOsMaps(context: Context, latitude: Double, longitude: Double) {
    val appUri = Uri.parse("osmaps://$latitude,$longitude,16/pin")
    val webUri = Uri.parse("https://explore.osmaps.com/pin?pinCoordinates=$latitude,$longitude")
    val appIntent = Intent(Intent.ACTION_VIEW, appUri).setPackage(OS_MAPS_PACKAGE)
    try {
        context.startActivity(appIntent)
    } catch (e: ActivityNotFoundException) {
        // OS Maps app not installed (or doesn't handle the scheme) -> open the web map.
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        } catch (e2: ActivityNotFoundException) {
            Toast.makeText(context, "Couldn't open OS Maps", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Create a FileProvider content URI for a new in-app camera capture (T1-02).
 *
 * Captures are written to app-private internal storage (filesDir/photos), which the app
 * owns — so the photo survives restarts, needs no storage permission, and is read back by
 * Coil through the same FileProvider authority. The system camera app is granted temporary
 * write access to this URI by the TakePicture contract.
 */
private fun createImageCaptureUri(context: Context): Uri {
    val dir = File(context.filesDir, "photos").apply { mkdirs() }
    val file = File(dir, "tor_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/**
 * Convert collection ID to display name.
 */
private fun collectionDisplayName(id: String): String {
    return when (id) {
        "os-map" -> "OS Map Tors"
        "tors-of-dartmoor" -> "Compendium"
        "rock-idols" -> "Rock Idols"
        else -> id.replace("-", " ").split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    }
}

/**
 * Prompt to add a photo when none exists.
 */
@Composable
private fun AddPhotoPrompt(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 72.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.AddAPhoto,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Add Photo",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Indicator shown when a photo reference is broken (file deleted or inaccessible).
 */
@Composable
private fun BrokenPhotoIndicator(
    onReplaceClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.BrokenImage,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Photo unavailable",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                text = "The original file may have been deleted",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = onReplaceClick) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Replace")
                }
                OutlinedButton(onClick = onRemoveClick) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Remove")
                }
            }
        }
    }
}
