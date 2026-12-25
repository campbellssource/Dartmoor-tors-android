package com.dartmoortors.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MapOffsetTest {
    @Test fun centresSouthOfTheTorByLessAsYouZoomIn() {
        val at14 = 50.5795 - latitudeAboveSheet(50.5795, 14f)
        val at15 = 50.5795 - latitudeAboveSheet(50.5795, 15f)
        assertEquals(0.00763, at14, 0.0001)
        assertEquals(at14 / 2, at15, 0.0001)
    }
}
