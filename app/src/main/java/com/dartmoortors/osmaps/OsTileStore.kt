package com.dartmoortors.osmaps

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

enum class OsTileProblem { OFFLINE, SERVICE_UNAVAILABLE }

class OsTileException(val problem: OsTileProblem) : IOException(problem.name)

/**
 * Where tiles come from. Set [proxyBaseUrl] to serve them through a proxy, so that the API key
 * doesn't have to ship inside the app.
 */
data class OsTileSource(val apiKey: String, val proxyBaseUrl: String? = null) {
    val isConfigured get() = apiKey.isNotBlank() || proxyBaseUrl != null

    fun url(tile: OsSourceTile): String {
        val path = "Leisure_27700/${tile.zoom}/${tile.column}/${tile.row}.png"
        return proxyBaseUrl?.let { "$it/$path" }
            ?: "https://api.os.uk/maps/raster/v1/zxy/$path?key=$apiKey"
    }
}

data class OsTileResponse(val status: Int, val body: ByteArray)

/**
 * Downloads OS Leisure tiles and keeps them for at most 24 hours, the longest the OS API terms
 * allow premium tiles to be cached. Calls block, so use it from a background thread.
 */
class OsTileStore(
    private val source: OsTileSource,
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetch: (String) -> OsTileResponse = ::httpGet
) {
    companion object {
        const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
        private const val CLOCK_TOLERANCE_MS = 60_000L
    }

    private val locks = ConcurrentHashMap<OsSourceTile, Any>()

    /** PNG bytes for a tile, or null where OS has no map. */
    fun load(tile: OsSourceTile): ByteArray? = synchronized(locks.getOrPut(tile) { Any() }) {
        val file = File(directory, "${tile.zoom}-${tile.column}-${tile.row}.png")
        if (isFresh(file)) return@synchronized file.readBytes()
        file.delete()
        val response = try {
            fetch(source.url(tile))
        } catch (e: IOException) {
            throw OsTileException(OsTileProblem.OFFLINE)
        }
        when (response.status) {
            200 -> response.body.also { save(file, it) }
            404 -> null
            else -> throw OsTileException(OsTileProblem.SERVICE_UNAVAILABLE)
        }
    }

    fun removeExpired() {
        directory.listFiles()?.filterNot(::isFresh)?.forEach { it.delete() }
    }

    private fun save(file: File, body: ByteArray) {
        try {
            directory.mkdirs()
            val temporary = File.createTempFile("tile", null, directory)
            temporary.writeBytes(body)
            temporary.renameTo(file)
        } catch (e: IOException) {
            // A full disk shouldn't stop the map from showing.
        }
    }

    private fun isFresh(file: File): Boolean {
        if (!file.exists()) return false
        // A negative age means the clock moved back, so the real age is unknown.
        return now() - file.lastModified() in -CLOCK_TOLERANCE_MS until MAX_AGE_MS
    }
}

private fun httpGet(url: String): OsTileResponse {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 15_000
    connection.useCaches = false
    try {
        val status = connection.responseCode
        val body = if (status == 200) connection.inputStream.use { it.readBytes() } else ByteArray(0)
        return OsTileResponse(status, body)
    } finally {
        connection.disconnect()
    }
}
