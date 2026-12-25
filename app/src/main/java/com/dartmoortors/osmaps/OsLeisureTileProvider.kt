package com.dartmoortors.osmaps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import java.io.ByteArrayOutputStream
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/** OS Leisure (Explorer / Landranger) map as a Google Maps tile overlay. */
class OsLeisureTileProvider(
    private val store: OsTileStore,
    private val onResult: (OsTileProblem?) -> Unit
) : TileProvider {
    private val downloads = Executors.newFixedThreadPool(8)

    override fun getTile(x: Int, y: Int, zoom: Int): Tile? {
        if (!covers(x, y, zoom)) return TileProvider.NO_TILE
        return try {
            val reprojector = OsTileReprojector(x, y, zoom)
            val loading = reprojector.requiredTiles.map { tile ->
                tile to downloads.submit(Callable { store.load(tile)?.let(::pixels) })
            }
            val tiles = buildMap {
                for ((tile, result) in loading) result.get()?.let { put(tile, it) }
            }
            val size = OsTileReprojector.OUTPUT_PIXELS
            val bitmap = Bitmap.createBitmap(reprojector.render(tiles), size, size, Bitmap.Config.ARGB_8888)
            val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            onResult(null)
            Tile(size, size, png.toByteArray())
        } catch (e: ExecutionException) {
            onResult((e.cause as? OsTileException)?.problem ?: OsTileProblem.SERVICE_UNAVAILABLE)
            null // Google Maps asks for the tile again later.
        } catch (e: InterruptedException) {
            null
        }
    }

    private fun pixels(png: ByteArray): IntArray? {
        val size = OsGrid.TILE_PIXELS
        val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return null
        if (bitmap.width != size || bitmap.height != size) return null
        return IntArray(size * size).also { bitmap.getPixels(it, 0, size, 0, 0, size, size) }
    }

    companion object {
        const val MIN_ZOOM = 8

        /** Covers every tor with a margin. OS tiles are never requested outside it. */
        fun covers(x: Int, y: Int, zoom: Int): Boolean {
            if (zoom < MIN_ZOOM) return false
            val (north, west) = OsGrid.coordinate(x.toDouble(), y.toDouble(), zoom)
            val (south, east) = OsGrid.coordinate(x + 1.0, y + 1.0, zoom)
            return north > 50.25 && south < 50.85 && east > -4.30 && west < -3.45
        }
    }
}
