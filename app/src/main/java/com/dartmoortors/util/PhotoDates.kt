package com.dartmoortors.util

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Some photos have no usable date, which Android reports as 0: 1 January 1970. */
object PhotoDates {
    private val exifFormat = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** An EXIF date such as "2026:06:14 11:30:00", in the phone's time zone. */
    fun parseExif(text: String?, zone: ZoneId = ZoneId.systemDefault()): Long? = try {
        text?.let { LocalDateTime.parse(it.trim(), exifFormat).atZone(zone).toInstant().toEpochMilli() }
    } catch (e: DateTimeException) {
        null
    }

    /**
     * The visit date after attaching a photo: the earlier of the two, or null for "now" when a new
     * visit's photo has no date.
     */
    fun visitDate(photoTaken: Long, visited: Long?): Long? = when {
        photoTaken <= 0 -> visited
        visited == null -> photoTaken
        else -> minOf(photoTaken, visited)
    }
}
