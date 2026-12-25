package com.dartmoortors.osmaps

import kotlin.math.floor

data class OsSourceTile(val zoom: Int, val column: Int, val row: Int)

/**
 * Builds one Web Mercator tile from the OS Leisure tiles that cover it, so the Explorer map can be
 * drawn as an ordinary tile overlay. Works on ARGB pixels, so it has no Android dependencies.
 */
class OsTileReprojector(x: Int, y: Int, zoom: Int) {
    companion object {
        /** 512 px output keeps map text sharp on high-density screens. */
        const val OUTPUT_PIXELS = 512

        /** The projection is almost linear across a tile, so it is only solved at mesh corners. */
        private const val CELLS = 8
    }

    private val sourceZoom: Int
    private val meshX = DoubleArray((CELLS + 1) * (CELLS + 1))
    private val meshY = DoubleArray((CELLS + 1) * (CELLS + 1))
    private val columns: IntRange
    private val rows: IntRange

    init {
        val centre = OsGrid.coordinate(x + 0.5, y + 0.5, zoom)
        sourceZoom = OsGrid.zoomFor(OsGrid.metresPerPixel(centre.first, zoom, OUTPUT_PIXELS))
        for (row in 0..CELLS) for (column in 0..CELLS) {
            val (lat, lon) = OsGrid.coordinate(
                x + column.toDouble() / CELLS, y + row.toDouble() / CELLS, zoom
            )
            val point = OsGrid.gridPoint(lat, lon)
            meshX[row * (CELLS + 1) + column] = OsGrid.pixelX(point, sourceZoom)
            meshY[row * (CELLS + 1) + column] = OsGrid.pixelY(point, sourceZoom)
        }
        columns = tileRange(meshX)
        rows = tileRange(meshY)
    }

    private fun tileRange(pixels: DoubleArray): IntRange {
        val first = floor((pixels.min() - 1) / OsGrid.TILE_PIXELS).toInt()
        val last = floor((pixels.max() + 1) / OsGrid.TILE_PIXELS).toInt()
        return first.coerceAtLeast(0)..last
    }

    /** Every OS tile needed to fill the output tile. */
    val requiredTiles: List<OsSourceTile> =
        rows.flatMap { row -> columns.map { OsSourceTile(sourceZoom, it, row) } }

    /** Draws the output tile from 256 px ARGB source tiles. Missing tiles are left transparent. */
    fun render(tiles: Map<OsSourceTile, IntArray>): IntArray {
        val size = OsGrid.TILE_PIXELS
        val width = columns.count() * size
        val height = rows.count() * size
        val source = IntArray(width * height)
        for ((tile, pixels) in tiles) {
            val left = (tile.column - columns.first) * size
            val top = (tile.row - rows.first) * size
            for (line in 0 until size) {
                pixels.copyInto(source, (top + line) * width + left, line * size, (line + 1) * size)
            }
        }
        val originX = columns.first * size + 0.5
        val originY = rows.first * size + 0.5
        val out = IntArray(OUTPUT_PIXELS * OUTPUT_PIXELS)
        val cell = OUTPUT_PIXELS / CELLS
        for (row in 0 until OUTPUT_PIXELS) {
            val fy = (row % cell + 0.5) / cell
            for (column in 0 until OUTPUT_PIXELS) {
                val fx = (column % cell + 0.5) / cell
                val i = row / cell * (CELLS + 1) + column / cell
                val px = interpolate(meshX, i, fx, fy) - originX
                val py = interpolate(meshY, i, fx, fy) - originY
                val x0 = floor(px).toInt()
                val y0 = floor(py).toInt()
                if (x0 < 0 || y0 < 0 || x0 + 1 >= width || y0 + 1 >= height) continue
                val at = y0 * width + x0
                out[row * OUTPUT_PIXELS + column] = blend(
                    source[at], source[at + 1], source[at + width], source[at + width + 1],
                    ((px - x0) * 256).toInt(), ((py - y0) * 256).toInt()
                )
            }
        }
        return out
    }

    private fun interpolate(mesh: DoubleArray, i: Int, fx: Double, fy: Double): Double {
        val top = mesh[i] + (mesh[i + 1] - mesh[i]) * fx
        val bottom = mesh[i + CELLS + 1] + (mesh[i + CELLS + 2] - mesh[i + CELLS + 1]) * fx
        return top + (bottom - top) * fy
    }

    private fun blend(a: Int, b: Int, c: Int, d: Int, wx: Int, wy: Int): Int {
        var result = 0
        for (shift in intArrayOf(0, 8, 16, 24)) {
            val upper = (a ushr shift and 255) * (256 - wx) + (b ushr shift and 255) * wx
            val lower = (c ushr shift and 255) * (256 - wx) + (d ushr shift and 255) * wx
            result = result or ((upper * (256 - wy) + lower * wy ushr 16) shl shift)
        }
        return result
    }
}
