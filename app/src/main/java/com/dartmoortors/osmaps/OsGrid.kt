package com.dartmoortors.osmaps

import kotlin.math.*

/** A position on the British National Grid (EPSG:27700), in metres. */
data class OsGridPoint(val easting: Double, val northing: Double)

/**
 * Converts between WGS84, Web Mercator tiles and the British National Grid, the only projection
 * the OS Leisure (Explorer / Landranger) style is served in.
 */
object OsGrid {
    const val TILE_PIXELS = 256
    private const val ORIGIN_EASTING = -238_375.0
    private const val ORIGIN_NORTHING = 1_376_256.0

    /** Metres per pixel at OS zooms 0..9. */
    private val resolutions = doubleArrayOf(896.0, 448.0, 224.0, 112.0, 56.0, 28.0, 14.0, 7.0, 3.5, 1.75)

    /** Standard 7-parameter Helmert transform then Transverse Mercator. Accurate to about 5 m. */
    fun gridPoint(latitude: Double, longitude: Double): OsGridPoint {
        // WGS84 geodetic -> cartesian
        val a1 = 6_378_137.0
        val b1 = 6_356_752.314245
        val e1 = 1 - (b1 * b1) / (a1 * a1)
        val phi = Math.toRadians(latitude)
        val lam = Math.toRadians(longitude)
        val nu1 = a1 / sqrt(1 - e1 * sin(phi).pow(2))
        val x1 = nu1 * cos(phi) * cos(lam)
        val y1 = nu1 * cos(phi) * sin(lam)
        val z1 = nu1 * (1 - e1) * sin(phi)

        // Helmert WGS84 -> OSGB36
        val s = 1 + 20.4894e-6
        val rx = Math.toRadians(-0.1502 / 3600)
        val ry = Math.toRadians(-0.2470 / 3600)
        val rz = Math.toRadians(-0.8421 / 3600)
        val x2 = -446.448 + x1 * s - y1 * rz + z1 * ry
        val y2 = 125.157 + x1 * rz + y1 * s - z1 * rx
        val z2 = -542.060 - x1 * ry + y1 * rx + z1 * s

        // Cartesian -> geodetic on Airy 1830
        val a = 6_377_563.396
        val b = 6_356_256.909
        val e2 = 1 - (b * b) / (a * a)
        val p = hypot(x2, y2)
        var lat = atan2(z2, p * (1 - e2))
        repeat(6) {
            val nu = a / sqrt(1 - e2 * sin(lat).pow(2))
            lat = atan2(z2 + e2 * nu * sin(lat), p)
        }
        val lon = atan2(y2, x2)

        // Transverse Mercator
        val f0 = 0.9996012717
        val lat0 = Math.toRadians(49.0)
        val n = (a - b) / (a + b)
        val n2 = n * n
        val n3 = n2 * n
        val nu = a * f0 / sqrt(1 - e2 * sin(lat).pow(2))
        val rho = a * f0 * (1 - e2) / (1 - e2 * sin(lat).pow(2)).pow(1.5)
        val eta2 = nu / rho - 1
        val d0 = lat - lat0
        val s0 = lat + lat0
        val m = b * f0 * (
            (1 + n + 1.25 * n2 + 1.25 * n3) * d0 -
                (3 * n + 3 * n2 + 2.625 * n3) * sin(d0) * cos(s0) +
                (1.875 * n2 + 1.875 * n3) * sin(2 * d0) * cos(2 * s0) -
                (35.0 / 24.0) * n3 * sin(3 * d0) * cos(3 * s0)
            )
        val t2 = tan(lat).pow(2)
        val t4 = t2 * t2
        val c = cos(lat)
        val d = lon - Math.toRadians(-2.0)
        val northing = m - 100_000.0 +
            nu / 2 * sin(lat) * c * d.pow(2) +
            nu / 24 * sin(lat) * c.pow(3) * (5 - t2 + 9 * eta2) * d.pow(4) +
            nu / 720 * sin(lat) * c.pow(5) * (61 - 58 * t2 + t4) * d.pow(6)
        val easting = 400_000.0 +
            nu * c * d +
            nu / 6 * c.pow(3) * (nu / rho - t2) * d.pow(3) +
            nu / 120 * c.pow(5) * (5 - 18 * t2 + t4 + 14 * eta2 - 58 * t2 * eta2) * d.pow(5)
        return OsGridPoint(easting, northing)
    }

    /** Latitude and longitude of a fractional position in the Web Mercator tile grid. */
    fun coordinate(tileX: Double, tileY: Double, zoom: Int): Pair<Double, Double> {
        val n = 2.0.pow(zoom)
        return Math.toDegrees(atan(sinh(PI * (1 - 2 * tileY / n)))) to tileX / n * 360 - 180
    }

    fun metresPerPixel(latitude: Double, zoom: Int, tilePixels: Int): Double =
        40_075_016.686 * cos(Math.toRadians(latitude)) / (2.0.pow(zoom) * tilePixels)

    /** The OS zoom whose detail best matches a ground resolution. */
    fun zoomFor(metresPerPixel: Double): Int =
        resolutions.indices.minBy { abs(ln(resolutions[it] / metresPerPixel)) }

    /** Continuous pixel position across the whole OS tile matrix at [zoom]. */
    fun pixelX(point: OsGridPoint, zoom: Int) = (point.easting - ORIGIN_EASTING) / resolutions[zoom]
    fun pixelY(point: OsGridPoint, zoom: Int) = (ORIGIN_NORTHING - point.northing) / resolutions[zoom]
}
