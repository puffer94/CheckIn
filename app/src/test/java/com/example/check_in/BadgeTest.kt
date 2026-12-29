package com.example.check_in

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class BadgeTest {
    private val morning = LocalDateTime.parse("2026-12-28T08:12:34")
    private val salt = byteArrayOf(5, 6)
    private val paired = badgeFingerprint(byteArrayOf(1, 2), salt)

    @Test fun onlyEnrolledIdWorks() {
        assertNull(badgeFingerprint(byteArrayOf(), salt))
        assertNull(badgeRecord(null, null, morning, null))
        assertNull(badgeRecord(paired, badgeFingerprint(byteArrayOf(1, 3), salt), morning, null))
        val match = badgeFingerprint(byteArrayOf(1, 2), salt)
        assertEquals(morning.withSecond(0), badgeRecord(paired, match, morning, null)?.checkIn)
    }

    @Test fun neverOverwriteOrCheckout() {
        val day = morning.toLocalDate()
        for (record in listOf(DayRecord(day, morning, null), DayRecord(day, morning, morning.plusHours(9)),
            DayRecord(day, null, null, true))) {
            assertNull(badgeRecord(paired, paired, morning.plusMinutes(1), record))
            assertFalse(arrivalDue(morning, record, null))
        }
    }

    @Test fun weekdayAndTimeLimits() {
        assertNull(badgeRecord(paired, paired, morning.withHour(6), null))
        assertNull(badgeRecord(paired, paired, morning.minusDays(1), null))
        assertFalse(arrivalDue(morning.minusDays(1), null, null))
        assertFalse(arrivalDue(morning.withHour(12), null, null))
        assertFalse(arrivalDue(morning.withHour(6), null, null))
        assertTrue(arrivalDue(morning, null, null))
        assertFalse(arrivalDue(morning, null, "2026-12-28"))
    }
}
