package com.dartmoortors.util

import kotlin.math.cos
import kotlin.math.pow

/** Far enough to clear a half-height sheet, but still on screen in landscape. */
private const val OFFSET_DP = 140

/** The latitude to centre on so that a marker sits above the bottom sheet instead of behind it. */
fun latitudeAboveSheet(latitude: Double, zoom: Float): Double {
    val degreesPerDp = 360 / (256 * 2.0.pow(zoom.toDouble())) * cos(Math.toRadians(latitude))
    return latitude - OFFSET_DP * degreesPerDp
}
