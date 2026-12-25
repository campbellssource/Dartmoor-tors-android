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
            for (cellColumn in 0 until CELLS) {
                // Straight line across the cell, stepped in 1/65536ths of a pixel.
                val i = row / cell * (CELLS + 1) + cellColumn
                val startX = down(meshX, i, fy) - originX
                val startY = down(meshY, i, fy) - originY
                val dx = (down(meshX, i + 1, fy) - originX - startX) / cell
                val dy = (down(meshY, i + 1, fy) - originY - startY) / cell
                var px = fixed(startX + dx / 2)
                var py = fixed(startY + dy / 2)
                val stepX = fixed(dx)
                val stepY = fixed(dy)
                val first = row * OUTPUT_PIXELS + cellColumn * cell
                for (target in first until first + cell) {
                    val x0 = px shr 16
                    val y0 = py shr 16
                    if (x0 >= 0 && y0 >= 0 && x0 + 1 < width && y0 + 1 < height) {
                        val at = y0 * width + x0
                        out[target] = blend(
                            source[at], source[at + 1], source[at + width], source[at + width + 1],
                            px shr 8 and 0xFF, py shr 8 and 0xFF
                        )
                    }
                    px += stepX
                    py += stepY
                }
            }
        }
        return out
    }

    /** The mesh value part of the way down from corner [i] to the one below it. */
    private fun down(mesh: DoubleArray, i: Int, fy: Double): Double =
        mesh[i] + (mesh[i + CELLS + 1] - mesh[i]) * fy

    private fun fixed(value: Double): Int = floor(value * 65536).toInt()

    private fun blend(a: Int, b: Int, c: Int, d: Int, wx: Int, wy: Int): Int =
        mix(mix(a, b, wx), mix(c, d, wx), wy)

    /** Mixes two ARGB colours, two channels at a time. [w] is 0..256. */
    private fun mix(a: Int, b: Int, w: Int): Int {
        val mask = 0x00FF00FF
        val v = 256 - w
        val redBlue = ((a and mask) * v + (b and mask) * w) ushr 8 and mask
        val alphaGreen = ((a ushr 8 and mask) * v + (b ushr 8 and mask) * w) and mask.inv()
        return redBlue or alphaGreen
    }
}
