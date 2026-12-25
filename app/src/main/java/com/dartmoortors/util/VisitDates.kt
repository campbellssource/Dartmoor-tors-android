package com.dartmoortors.util

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The date picker works in UTC midnights, but visits are shown in the phone's time zone. Without
 * converting, a visit just after midnight in summer opens on the day before.
 */
object VisitDates {
    fun toPicker(visited: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(visited).atZone(zone).toLocalDate()
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    fun fromPicker(picked: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(picked).atZone(ZoneOffset.UTC).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
}
