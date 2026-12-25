package com.dartmoortors.data

import com.dartmoortors.data.model.Tor
import com.dartmoortors.data.model.TorSortOption
import com.dartmoortors.data.model.TorWithVisitState
import com.dartmoortors.data.model.formatDistance
import com.dartmoortors.data.model.sortedFor
import org.junit.Assert.assertEquals
import org.junit.Test

class TorSortTest {
    private fun tor(name: String, height: Int, distance: Float?) = TorWithVisitState(
        tor = Tor(name, name, 50.5, -3.9, height, "", "Summit", "Public", null, null, null, null),
        visitedTor = null,
        distanceMeters = distance
    )

    @Test fun distanceSortPutsTheNearestFirst() {
        val tors = listOf(tor("far", 600, 9000f), tor("near", 300, 200f), tor("middle", 400, 1500f))
        assertEquals(listOf("near", "middle", "far"), tors.sortedFor(TorSortOption.DISTANCE).map { it.tor.name })
    }

    @Test fun distanceSortUsesHeightWhenLocationIsUnknown() {
        val tors = listOf(tor("low", 300, null), tor("high", 600, null))
        assertEquals(listOf("high", "low"), tors.sortedFor(TorSortOption.DISTANCE).map { it.tor.name })
    }

    @Test fun distancesReadNaturally() {
        assertEquals("350 m", formatDistance(350.7f))
        assertEquals("2.4 km", formatDistance(2412f))
    }
}
