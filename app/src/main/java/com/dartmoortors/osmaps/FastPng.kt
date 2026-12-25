package com.dartmoortors.osmaps

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Writes ARGB pixels as a lossless PNG, for speed rather than size. Android's own encoder took
 * most of the time needed to show a tile, and these are handed straight to the map, never stored.
 */
object FastPng {
    private val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun encode(pixels: IntArray, width: Int, height: Int): ByteArray {
        val rows = ByteArray(height * (width * 4 + 1))
        var at = 0
        for (row in 0 until height) {
            rows[at++] = 0 // no filter
            for (i in row * width until (row + 1) * width) {
                val argb = pixels[i]
                rows[at++] = (argb shr 16).toByte()
                rows[at++] = (argb shr 8).toByte()
                rows[at++] = argb.toByte()
                rows[at++] = (argb ushr 24).toByte()
            }
        }
        val deflater = Deflater(Deflater.BEST_SPEED)
        val data = ByteArrayOutputStream(rows.size / 4)
        DeflaterOutputStream(data, deflater, 32 * 1024).use { it.write(rows) }
        deflater.end()

        val header = ByteArrayOutputStream()
        DataOutputStream(header).run {
            writeInt(width)
            writeInt(height)
            write(byteArrayOf(8, 6, 0, 0, 0)) // 8 bits a channel, RGBA
        }
        val out = ByteArrayOutputStream(data.size() + 64)
        DataOutputStream(out).run {
            write(signature)
            chunk("IHDR", header.toByteArray())
            chunk("IDAT", data.toByteArray())
            chunk("IEND", ByteArray(0))
        }
        return out.toByteArray()
    }

    private fun DataOutputStream.chunk(type: String, body: ByteArray) {
        val name = type.toByteArray(Charsets.US_ASCII)
        writeInt(body.size)
        write(name)
        write(body)
        writeInt(CRC32().apply { update(name); update(body) }.value.toInt())
    }
}
