package com.example.check_in

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.Duration
import java.time.LocalDateTime

class ScheduleTest {
    // Monday 14 December 2026
    private val monday = LocalDate.of(2026, 12, 14)
    private val friday = LocalDate.of(2026, 12, 18)

    private fun at(date: LocalDate, h: Int, m: Int) = date.atTime(h, m)
    private fun records(vararg r: DayRecord): (LocalDate) -> DayRecord? = { d -> r.firstOrNull { it.date == d } }

    /** Every reminder from [from], following nextReminder until [until]. */
    private fun reminders(from: LocalDateTime, until: LocalDateTime, recordOf: (LocalDate) -> DayRecord?) =
        generateSequence(Schedule.nextReminder(from, recordOf)) { Schedule.nextReminder(it, recordOf) }
            .takeWhile { it < until }.toList()

    @Test
    fun checkInRemindersOnAWorkday() {
        val times = reminders(at(monday, 0, 0), at(monday, 23, 59), records())
        assertEquals(
            listOf("07:00", "08:00", "08:30", "09:00", "09:30", "09:45", "09:55"),
            times.map { it.toLocalTime().toString() },
        )
    }

    @Test
    fun checkoutIsNineHoursThirtySixAfterCheckIn() {
        val r = DayRecord(monday, at(monday, 8, 12), null)
        val times = reminders(at(monday, 8, 12), at(monday, 23, 59), records(r))
        assertEquals(
            listOf("17:18", "17:33", "17:43", "17:48", "17:53"),
            times.map { it.toLocalTime().toString() },
        )
    }

    @Test
    fun noRemindersAfterCheckout() {
        val r = DayRecord(monday, at(monday, 8, 0), at(monday, 17, 40))
        val next = Schedule.nextReminder(at(monday, 17, 40), records(r))!!
        assertEquals(at(monday.plusDays(1), 7, 0), next)
    }

    @Test
    fun weekendIsSkipped() {
        val r = DayRecord(friday, at(friday, 8, 0), at(friday, 17, 36))
        assertEquals(at(friday.plusDays(3), 7, 0), Schedule.nextReminder(at(friday, 18, 0), records(r)))
        assertEquals(Phase.Off, Schedule.phase(at(friday.plusDays(1), 9, 0), records()))
    }

    @Test
    fun phases() {
        assertTrue(Schedule.phase(at(monday, 6, 0), records()) is Phase.BeforeWindow)
        assertTrue(Schedule.phase(at(monday, 7, 0), records()) is Phase.AwaitingCheckIn)
        assertTrue(Schedule.phase(at(monday, 11, 0), records()) is Phase.AwaitingCheckIn)

        val open = records(DayRecord(monday, at(monday, 8, 0), null))
        assertTrue(Schedule.phase(at(monday, 17, 5), open) is Phase.Working)
        assertTrue(Schedule.phase(at(monday, 17, 6), open) is Phase.CheckOutDue)
        assertTrue(Schedule.phase(at(monday, 20, 0), open) is Phase.CheckOutDue)
    }

    @Test
    fun pickedCheckoutMovesToTheNextDayOnlyAfterMidnight() {
        val checkIn = at(monday, 8, 26)
        val tuesday = monday.plusDays(1)
        fun picked(hour: Int, minute: Int, now: LocalDateTime) =
            Schedule.pickedCheckOut(checkIn, LocalTime.of(hour, minute), now)

        // Same day: a time before the check-in stays before it, so the app can say so
        assertEquals(at(monday, 8, 10), picked(8, 10, at(monday, 8, 53)))
        assertEquals(at(monday, 8, 40), picked(8, 40, at(monday, 8, 53)))
        // After midnight: last evening, or early today
        assertEquals(at(monday, 17, 38), picked(17, 38, at(tuesday, 0, 30)))
        assertEquals(at(tuesday, 0, 15), picked(0, 15, at(tuesday, 0, 30)))
    }

    @Test
    fun forgottenCheckoutIsGivenUpNextMorning() {
        val r = records(DayRecord(monday, at(monday, 8, 0), null))
        val tuesday = monday.plusDays(1)
        assertTrue(Schedule.phase(at(tuesday, 6, 44), r) is Phase.CheckOutDue)
        assertTrue(Schedule.phase(at(tuesday, 6, 45), r) is Phase.BeforeWindow)
        assertNull(Schedule.openShift(at(tuesday, 6, 45), r))
    }

    @Test
    fun earliestCheckInIsSixFortyFiveThenSixFifty() {
        val monday28 = LocalDate.of(2026, 12, 28)
        assertTrue(!Schedule.canCheckInAt(at(monday, 6, 44)))
        assertTrue(Schedule.canCheckInAt(at(monday, 6, 45)))
        assertTrue(Schedule.canCheckInAt(at(monday, 9, 0)))
        assertTrue(!Schedule.canCheckInAt(at(monday28, 6, 49)))
        assertTrue(Schedule.canCheckInAt(at(monday28, 6, 50)))
    }

    @Test
    fun shiftIsNineHoursTwelveFromDecember28() {
        val friday25 = LocalDate.of(2026, 12, 25)
        val monday28 = LocalDate.of(2026, 12, 28)
        assertEquals(at(friday25, 17, 36), Schedule.dueTime(at(friday25, 8, 0)))
        assertEquals(at(monday28, 17, 12), Schedule.dueTime(at(monday28, 8, 0)))

        // Reminders keep the same offsets around the new checkout time
        val r = DayRecord(monday28, at(monday28, 8, 0), null)
        val times = reminders(at(monday28, 8, 0), at(monday28, 23, 59), records(r))
        assertEquals(
            listOf("16:42", "16:57", "17:07", "17:12", "17:17"),
            times.map { it.toLocalTime().toString() },
        )
    }

    @Test
    fun latestCheckoutIsFifteenMinutesThenTen() {
        val now = Schedule.phase(at(monday, 17, 20), records(DayRecord(monday, at(monday, 8, 0), null)))
        now as Phase.CheckOutDue
        assertEquals(at(monday, 17, 36), now.due)
        assertEquals(at(monday, 17, 51), now.latest)

        val monday28 = LocalDate.of(2026, 12, 28)
        val phase = Schedule.phase(at(monday28, 17, 0), records(DayRecord(monday28, at(monday28, 7, 48), null)))
        phase as Phase.CheckOutDue
        assertEquals(at(monday28, 17, 0), phase.due)
        assertEquals(at(monday28, 17, 10), phase.latest)
    }

    @Test
    fun earlyCheckInCountsFromSeven() {
        val monday28 = LocalDate.of(2026, 12, 28)
        assertEquals(at(monday, 16, 36), Schedule.dueTime(at(monday, 6, 50)))
        assertEquals(at(monday, 16, 36), Schedule.dueTime(at(monday, 6, 58)))
        assertEquals(at(monday, 16, 37), Schedule.dueTime(at(monday, 7, 1)))
        assertEquals(at(monday28, 16, 12), Schedule.dueTime(at(monday28, 6, 50)))
    }

    @Test
    fun dayOffHasNoReminders() {
        val tuesday = monday.plusDays(1)
        val off = records(DayRecord(tuesday, null, null, dayOff = true))
        assertEquals(Phase.DayOff, Schedule.phase(at(tuesday, 8, 0), off))
        // Monday evening: the next reminder skips the day off and lands on Wednesday 7:00
        assertEquals(at(tuesday.plusDays(1), 7, 0), Schedule.nextReminder(at(monday, 18, 0), off))
    }

    @Test
    fun checkingInOnADayOffStillGetsCheckoutReminders() {
        // Checking in clears the day off (the app saves the record without the flag)
        val r = records(DayRecord(monday, at(monday, 8, 0), null, dayOff = false))
        assertTrue(Schedule.phase(at(monday, 17, 10), r) is Phase.CheckOutDue)
    }

    @Test
    fun remindersComeBackAfterALongVacation() {
        // Off Mon 21 Dec – Wed 30 Dec (weekdays only, as the app stores them)
        val off = generateSequence(LocalDate.of(2026, 12, 21)) { it.plusDays(1) }
            .takeWhile { it <= LocalDate.of(2026, 12, 30) }
            .filter(Schedule::isWorkday)
            .map { DayRecord(it, null, null, dayOff = true) }.toList()
        val recordOf: (LocalDate) -> DayRecord? = { d -> off.firstOrNull { it.date == d } }
        assertEquals(
            LocalDate.of(2026, 12, 31).atTime(7, 0),
            Schedule.nextReminder(at(friday, 19, 0), recordOf),
        )
    }

    @Test
    fun customReminderTimes() {
        val times = ReminderTimes(
            checkIn = listOf(LocalTime.of(8, 30), LocalTime.of(9, 50)),
            checkOut = listOf(-45L, 0L).map(Duration::ofMinutes),
        )
        val checkIns = generateSequence(Schedule.nextReminder(at(monday, 0, 0), records(), times)) {
            Schedule.nextReminder(it, records(), times)
        }.takeWhile { it < at(monday, 12, 0) }.toList()
        assertEquals(listOf(at(monday, 8, 30), at(monday, 9, 50)), checkIns)

        // Checked in 8:00, checkout 17:36: the notification goes up 45 min before
        val r = records(DayRecord(monday, at(monday, 8, 0), null))
        assertEquals(at(monday, 16, 51), Schedule.nextReminder(at(monday, 8, 0), r, times))
        assertTrue(Schedule.phase(at(monday, 16, 50), r, times) is Phase.Working)
        assertTrue(Schedule.phase(at(monday, 16, 51), r, times) is Phase.CheckOutDue)
    }

    @Test
    fun checkoutNotificationNeverLaterThanThirtyMinutesBefore() {
        // Only an "at checkout" reminder: the notification still goes up 30 min before
        val times = ReminderTimes(Schedule.CHECK_IN_REMINDERS, listOf(Duration.ZERO))
        assertEquals(Duration.ofMinutes(30), times.checkOutLead)
        assertEquals(Duration.ofMinutes(30), ReminderTimes.DEFAULT.checkOutLead)
    }
}
