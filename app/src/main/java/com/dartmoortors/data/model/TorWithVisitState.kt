package com.dartmoortors.data.model

/**
 * UI-friendly representation of a tor with its visited state.
 */
data class TorWithVisitState(
    val tor: Tor,
    val visitedTor: VisitedTor?,
    val distanceMeters: Float? = null,
    val isInActiveCollection: Boolean = true
) {
    val isVisited: Boolean get() = visitedTor != null
    val hasPhoto: Boolean get() = visitedTor?.photoUri != null
}

/**
 * Filter state for searching/browsing tors.
 */
data class TorFilter(
    val searchQuery: String = "",
    val enabledClassifications: Set<Classification> = Classification.entries.filter { it.defaultEnabled }.toSet(),
    val accessibleOnly: Boolean = true,
    val showVisited: Boolean = true,
    val showUnvisited: Boolean = true
)

/**
 * Sort options for tor lists.
 */
enum class TorSortOption(val displayName: String) {
    HEIGHT_DESC("Height (highest)"),
    HEIGHT_ASC("Height (lowest)"),
    NAME_ASC("Name A–Z"),
    NAME_DESC("Name Z–A"),
    DISTANCE("Distance"),
    NORTH_TO_SOUTH("North to South"),
    SOUTH_TO_NORTH("South to North"),
    EAST_TO_WEST("East to West"),
    WEST_TO_EAST("West to East")
}

/** Without a location, "Distance" falls back to height, as on iOS. */
fun List<TorWithVisitState>.sortedFor(option: TorSortOption): List<TorWithVisitState> = when (option) {
    TorSortOption.HEIGHT_DESC -> sortedByDescending { it.tor.heightMeters }
    TorSortOption.HEIGHT_ASC -> sortedBy { it.tor.heightMeters }
    TorSortOption.NAME_ASC -> sortedBy { it.tor.name }
    TorSortOption.NAME_DESC -> sortedByDescending { it.tor.name }
    TorSortOption.NORTH_TO_SOUTH -> sortedByDescending { it.tor.latitude }
    TorSortOption.SOUTH_TO_NORTH -> sortedBy { it.tor.latitude }
    TorSortOption.EAST_TO_WEST -> sortedByDescending { it.tor.longitude }
    TorSortOption.WEST_TO_EAST -> sortedBy { it.tor.longitude }
    TorSortOption.DISTANCE ->
        if (any { it.distanceMeters != null }) sortedBy { it.distanceMeters }
        else sortedByDescending { it.tor.heightMeters }
}

/** "350 m" or "2.4 km". */
fun formatDistance(meters: Float): String =
    if (meters < 1000) "${meters.toInt()} m" else String.format(java.util.Locale.UK, "%.1f km", meters / 1000)
