package com.dartmoortors.osmaps

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import kotlin.math.*

class OsGridTest {
    @Test fun matchesPublishedCheckPoint() {
        // Ordnance Survey's worked example (Caister water tower).
        val p = OsGrid.gridPoint(52.65797861, 1.71607397)
        assertEquals(651_409.804, p.easting, 5.0)
        assertEquals(313_177.450, p.northing, 5.0)
    }

    @Test fun picksMatchingDetail() {
        assertEquals(9, OsGrid.zoomFor(1.6))
        assertEquals(9, OsGrid.zoomFor(0.1))
        assertEquals(7, OsGrid.zoomFor(7.5))
    }

    @Test fun rendersEveryZoomFromOnlyTheTilesItAsksFor() {
        val red = IntArray(256 * 256) { 0xFFFF0000.toInt() }
        for (zoom in listOf(8, 12, 16, 20)) {
            val (x, y) = tileAt(50.58, -3.75, zoom)
            val reprojector = OsTileReprojector(x, y, zoom)
            assertTrue(reprojector.requiredTiles.size in 1..16)
            // Solid colour everywhere means there are no gaps along any tile edge.
            val out = reprojector.render(reprojector.requiredTiles.associateWith { red })
            assertTrue("gap at zoom $zoom", out.all { it == 0xFFFF0000.toInt() })
        }
    }

    @Test fun coversDartmoorOnly() {
        val (x, y) = tileAt(50.58, -3.75, 14)
        assertTrue(OsLeisureTileProvider.covers(x, y, 14))
        val (london, row) = tileAt(51.5, -0.1, 14)
        assertFalse(OsLeisureTileProvider.covers(london, row, 14))
        assertFalse(OsLeisureTileProvider.covers(0, 0, 2))
    }

    private fun tileAt(latitude: Double, longitude: Double, zoom: Int): Pair<Int, Int> {
        val n = 2.0.pow(zoom)
        val lat = Math.toRadians(latitude)
        return ((longitude + 180) / 360 * n).toInt() to
            ((1 - ln(tan(lat) + 1 / cos(lat)) / PI) / 2 * n).toInt()
    }
}

class OsTilePixelsTest {
    @Test fun pngKeepsEveryPixel() {
        val random = java.util.Random(1)
        val pixels = IntArray(31 * 17) { if (it < 40) 0xFF336699.toInt() else random.nextInt() }
        assertArrayEquals(pixels, decode(FastPng.encode(pixels, 31, 17), 31, 17))
    }

    /** Reads the unfiltered RGBA that FastPng writes, checking each chunk's checksum. */
    private fun decode(png: ByteArray, width: Int, height: Int): IntArray {
        val input = java.io.DataInputStream(png.inputStream())
        assertEquals(0x89504E470D0A1A0AuL.toLong(), input.readLong())
        val chunks = mutableMapOf<String, ByteArray>()
        while (input.available() > 0) {
            val body = ByteArray(input.readInt())
            val type = ByteArray(4).also(input::readFully)
            input.readFully(body)
            val crc = java.util.zip.CRC32().apply { update(type); update(body) }
            assertEquals(crc.value.toInt(), input.readInt())
            chunks[String(type)] = body
        }
        assertEquals(listOf("IHDR", "IDAT", "IEND"), chunks.keys.toList())
        val header = java.nio.ByteBuffer.wrap(chunks["IHDR"]!!)
        assertEquals(width to height, header.getInt() to header.getInt())
        val rows = java.io.DataInputStream(java.util.zip.InflaterInputStream(chunks["IDAT"]!!.inputStream()))
        return IntArray(width * height) {
            if (it % width == 0) assertEquals(0, rows.read())
            Integer.rotateRight(rows.readInt(), 8)
        }
    }

    @Test fun plainColourStaysTheSame() {
        val colour = 0xFFE0A15B.toInt()
        val reprojector = OsTileReprojector(2004, 1386, 12)
        val tiles = reprojector.requiredTiles.associateWith { IntArray(256 * 256) { colour } }
        assertEquals(setOf(colour), reprojector.render(tiles).toSet())
    }
}

class OsTileStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val tile = OsSourceTile(9, 1147, 2899)
    private var requests = 0
    private var status = 200
    private var offline = false

    private fun store(hoursAhead: Double = 0.0) = OsTileStore(
        OsTileSource("test"), folder.root,
        now = { System.currentTimeMillis() + (hoursAhead * 3_600_000).toLong() },
        fetch = {
            requests++
            if (offline) throw IOException("no network")
            OsTileResponse(status, byteArrayOf(1, 2, 3))
        }
    )

    private fun problem(store: OsTileStore) =
        assertThrows(OsTileException::class.java) { store.load(tile) }.problem

    @Test fun viewedTilesWorkOfflineForADay() {
        store().load(tile)
        offline = true
        assertArrayEquals(byteArrayOf(1, 2, 3), store(hoursAhead = 23.0).load(tile))
        assertEquals(1, requests)
    }

    @Test fun tilesAreNotUsedAfter24Hours() {
        store().load(tile)
        offline = true
        assertEquals(OsTileProblem.OFFLINE, problem(store(hoursAhead = 24.1)))
    }

    @Test fun expiredTilesAreDeleted() {
        store().load(tile)
        store(hoursAhead = 25.0).removeExpired()
        assertEquals(0, folder.root.list()!!.size)
    }

    @Test fun refusalsAreReportedAndNotCached() {
        for (refusal in listOf(401, 403, 429, 500)) {
            status = refusal
            assertEquals(OsTileProblem.SERVICE_UNAVAILABLE, problem(store()))
        }
        status = 200
        assertArrayEquals(byteArrayOf(1, 2, 3), store().load(tile))
    }

    @Test fun proxyUrlNeverContainsTheKey() {
        assertEquals(
            "https://tiles.example.com/os/Leisure_27700/9/1147/2899.png",
            OsTileSource("secret", "https://tiles.example.com/os").url(tile)
        )
    }
}

class OsMapStatusTest {
    @Test fun reloadsOnlyWhenSignalReturnsAfterAProblem() {
        val status = OsMapStatus()
        status.connectionReturned()
        assertEquals(0, status.reloads.value)
        status.tileFinished(OsTileProblem.OFFLINE)
        status.connectionReturned()
        assertNull(status.problem.value)
        assertEquals(1, status.reloads.value)
    }

    @Test fun lockedOsMapsFallsBackToThePreviousLayer() {
        assertEquals(3, MapLayers.visible(MapLayers.OS_MAPS, previous = 3, osMapsUnlocked = false))
        assertEquals(4, MapLayers.visible(MapLayers.OS_MAPS, previous = 3, osMapsUnlocked = true))
        assertEquals(1, MapLayers.visible(1, previous = 3, osMapsUnlocked = true))
    }
}
