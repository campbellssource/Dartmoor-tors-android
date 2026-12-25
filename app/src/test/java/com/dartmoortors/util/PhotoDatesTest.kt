package com.dartmoortors.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class PhotoDatesTest {
    @Test fun readsExifDatesInThePhonesTimeZone() {
        val expected = Instant.parse("2026-06-14T10:30:00Z").toEpochMilli()
        assertEquals(expected, PhotoDates.parseExif("2026:06:14 11:30:00", ZoneId.of("Europe/London")))
        assertNull(PhotoDates.parseExif("0000:00:00 00:00:00"))
        assertNull(PhotoDates.parseExif(null))
    }

    @Test fun aPhotoWithoutADateNeverMovesAVisitTo1970() {
        assertEquals(500L, PhotoDates.visitDate(photoTaken = 0, visited = 500))
        assertNull(PhotoDates.visitDate(photoTaken = 0, visited = null))
        assertEquals(400L, PhotoDates.visitDate(photoTaken = 400, visited = 500))
        assertEquals(500L, PhotoDates.visitDate(photoTaken = 600, visited = 500))
        assertEquals(600L, PhotoDates.visitDate(photoTaken = 600, visited = null))
    }
}
