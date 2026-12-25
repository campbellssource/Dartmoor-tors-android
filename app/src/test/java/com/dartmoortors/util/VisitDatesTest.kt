package com.dartmoortors.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class VisitDatesTest {
    private fun millis(text: String) = Instant.parse(text).toEpochMilli()

    @Test fun justAfterMidnightInSummerIsTheSameDay() {
        val london = ZoneId.of("Europe/London")
        // 00:30 on 2 July in Devon is still 1 July in UTC.
        assertEquals(millis("2026-07-02T00:00:00Z"), VisitDates.toPicker(millis("2026-07-01T23:30:00Z"), london))
    }

    @Test fun pickedDayIsTheDayShownInEveryZone() {
        for (name in listOf("Europe/London", "America/Los_Angeles", "Pacific/Auckland")) {
            val zone = ZoneId.of(name)
            val saved = VisitDates.fromPicker(millis("2026-07-02T00:00:00Z"), zone)
            assertEquals(LocalDate.of(2026, 7, 2), Instant.ofEpochMilli(saved).atZone(zone).toLocalDate())
            assertEquals(millis("2026-07-02T00:00:00Z"), VisitDates.toPicker(saved, zone))
        }
    }
}
