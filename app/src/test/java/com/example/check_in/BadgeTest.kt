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

    @Test fun checkOutOnlyFromHalfAnHourBefore() {
        val day = morning.toLocalDate()
        val shift = DayRecord(day, day.atTime(7, 0), null) // checkout time 16:12
        assertFalse(badgeChecksOut(paired, paired, day.atTime(7, 10), shift))
        assertFalse(badgeChecksOut(paired, paired, day.atTime(15, 41, 59), shift))
        assertTrue(badgeChecksOut(paired, paired, day.atTime(15, 42), shift))
        assertTrue(badgeChecksOut(paired, paired, day.atTime(18, 0), shift))
        // Another badge, no pairing, no shift, or already checked out
        assertFalse(badgeChecksOut(paired, "other", day.atTime(16, 0), shift))
        assertFalse(badgeChecksOut(null, null, day.atTime(16, 0), shift))
        assertFalse(badgeChecksOut(paired, paired, day.atTime(16, 0), null))
        assertFalse(badgeChecksOut(paired, paired, day.atTime(16, 0), shift.copy(checkOut = day.atTime(15, 50))))
        // A shift that runs past midnight
        val late = DayRecord(day, day.atTime(15, 30), null)
        assertTrue(badgeChecksOut(paired, paired, day.plusDays(1).atTime(0, 20), late))
    }

    /** These two decide whether a checkout is asked about first, by the button and the badge alike. */
    @Test fun asksOnlyBeforeTheCheckoutTimeOrTheNextDay() {
        val day = morning.toLocalDate()
        fun asks(checkIn: LocalDateTime, checkOut: LocalDateTime) =
            DayRecord(day, checkIn, checkOut).let { it.leftEarly || it.leftNextDay }
        val checkIn = day.atTime(7, 0) // checkout time 16:12, latest 16:22
        assertTrue(asks(checkIn, day.atTime(15, 42)))
        assertTrue(asks(checkIn, day.atTime(16, 11)))
        for (at in listOf(day.atTime(16, 12), day.atTime(16, 22), day.atTime(19, 0), day.atTime(23, 59)))
            assertFalse(asks(checkIn, at))
        // Forgotten yesterday, then a tap before check-in opens: probably meant as today's check-in
        assertTrue(asks(checkIn, day.plusDays(1).atTime(6, 45)))
        // A shift that ends after midnight isn't late then
        assertTrue(asks(day.atTime(15, 30), day.plusDays(1).atTime(0, 20)))
        assertFalse(asks(day.atTime(15, 30), day.plusDays(1).atTime(0, 45)))
        assertFalse(DayRecord(day, checkIn, null).leftNextDay)
    }

    @Test fun leavingEarlyIsBeforeTheCheckoutTime() {
        val day = morning.toLocalDate()
        val shift = DayRecord(day, day.atTime(7, 0), null)
        assertFalse(shift.leftEarly)
        assertTrue(shift.copy(checkOut = day.atTime(16, 11)).leftEarly)
        assertFalse(shift.copy(checkOut = day.atTime(16, 12)).leftEarly)
        val done = shift.copy(checkOut = day.atTime(14, 0), earlyPermission = true)
        assertEquals(Phase.Done(day.atTime(7, 0), day.atTime(14, 0), true), Schedule.phase(day.atTime(15, 0), { done.takeIf { d -> d.date == it } }))
    }

    @Test fun leavingAndReturningKeepsTheShift() {
        val day = morning.toLocalDate()
        val shift = DayRecord(day, day.atTime(7, 0), null)
        val out = shift.leave(day.atTime(11, 0))
        assertTrue(out.isAway && out.isOpen)
        assertEquals(out, out.leave(day.atTime(11, 5)))
        val back = out.comeBack(day.atTime(11, 45))
        assertFalse(back.isAway)
        assertEquals(listOf(Away(day.atTime(11, 0), day.atTime(11, 45))), back.away)
        // A mistaken tap leaves nothing, even when the minute changed in between
        assertEquals(shift, out.comeBack(day.atTime(11, 0)))
        assertEquals(shift, out.comeBack(day.atTime(11, 1)))
        assertEquals(1, out.comeBack(day.atTime(11, 2)).away.size)
        // Checkout time and reminders don't move
        for (record in listOf(out, back)) for (hour in listOf(12, 16)) {
            val now = day.atTime(hour, 0)
            assertEquals(Schedule.phase(now, { shift.takeIf { s -> s.date == it } }), Schedule.phase(now, { record.takeIf { r -> r.date == it } }))
            assertEquals(Schedule.nextReminder(now, { shift.takeIf { s -> s.date == it } }), Schedule.nextReminder(now, { record.takeIf { r -> r.date == it } }))
        }
    }

    @Test fun recordsSurviveSaving() {
        val day = morning.toLocalDate()
        val full = DayRecord(day, day.atTime(7, 0), day.atTime(14, 0), earlyPermission = true,
            away = listOf(Away(day.atTime(9, 0), day.atTime(9, 30)), Away(day.atTime(12, 0), null)))
        for (record in listOf(full, DayRecord(day, null, null, true), DayRecord(day, day.atTime(7, 5), null)))
            assertEquals(record, decodeRecord(day, encodeRecord(record)))
        // Saved by v1.1
        assertEquals(DayRecord(day, day.atTime(7, 5), null), decodeRecord(day, "2026-12-28T07:05||"))
        assertEquals(DayRecord(day, null, null, true), decodeRecord(day, "||off"))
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

    @Test fun arrivalWaitsUntilCheckInOpens() {
        val day = morning.toLocalDate()
        val opens = day.atTime(6, 50)
        assertFalse(arrivalDue(opens.minusMinutes(1), null, null))
        assertTrue(arrivalDue(opens, null, null))
        assertEquals(opens, nextArrivalCheck(day.atTime(5, 30), null, null))
        // Before 28 December check-in opened at 6:45
        assertEquals(LocalDateTime.parse("2026-12-24T06:45"),
            nextArrivalCheck(LocalDateTime.parse("2026-12-24T06:31"), null, null))
    }

    @Test fun arrivalChecksRepeatUntilNoon() {
        val day = morning.toLocalDate()
        assertEquals(morning.plusMinutes(10), nextArrivalCheck(morning, null, null))
        assertNull(nextArrivalCheck(day.atTime(11, 50), null, null))
        assertNull(nextArrivalCheck(day.atTime(13, 0), null, null))
        assertNull(nextArrivalCheck(morning, null, day.toString()))
        assertNull(nextArrivalCheck(morning, DayRecord(day, morning, null), null))
        assertNull(nextArrivalCheck(day.atTime(5, 30), DayRecord(day, null, null, true), null))
        assertNull(nextArrivalCheck(morning.minusDays(1), null, null))
    }
}
