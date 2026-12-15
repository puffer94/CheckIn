package com.example.check_in.shared

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlin.time.Duration

private const val NANOS_PER_DAY = 86_400_000_000_000L

/**
 * Wall-clock arithmetic, like java.time.LocalDateTime.plus(Duration): no time zone, so no
 * daylight-saving jumps. kotlinx-datetime only offers this through an Instant and a zone.
 */
operator fun LocalDateTime.plus(d: Duration): LocalDateTime {
    val total = time.toNanosecondOfDay() + d.inWholeNanoseconds
    val days = total.floorDiv(NANOS_PER_DAY)
    val nanos = total.mod(NANOS_PER_DAY)
    return LocalDateTime(date.plus(days, DateTimeUnit.DAY), LocalTime.fromNanosecondOfDay(nanos))
}

operator fun LocalDateTime.minus(d: Duration): LocalDateTime = this + (-d)
