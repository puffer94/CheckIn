package com.example.check_in.shared

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class TrackerTest {
    private val zone = TimeZone.of("Europe/Madrid")
    private val monday = LocalDate(2026, 12, 14)

    private fun at(date: LocalDate, h: Int, m: Int) = date.atTime(h, m).toInstant(zone).epochSeconds
    private fun hhmm(epoch: Long) = Instant.fromEpochSeconds(epoch).toLocalDateTime(zone).time.toString()

    @Test
    fun checkInThenCheckOut() {
        val t = Tracker(emptyMap(), zone)
        assertEquals(PhaseKind.AWAITING_CHECK_IN, t.status(at(monday, 8, 0)).kind)
        assertNull(t.checkInNow(at(monday, 8, 0) + 42)) // seconds are dropped
        val working = t.status(at(monday, 9, 0))
        assertEquals(PhaseKind.WORKING, working.kind)
        assertEquals(at(monday, 17, 36), working.due)
        assertEquals(at(monday, 17, 51), working.latest)
        assertEquals("2026-12-14T08:00||", t.records["2026-12-14"])

        assertEquals(PhaseKind.CHECK_OUT_DUE, t.status(at(monday, 17, 10)).kind)
        assertNull(t.checkOutNow(at(monday, 17, 40)))
        val done = t.status(at(monday, 17, 41))
        assertEquals(PhaseKind.DONE, done.kind)
        assertEquals(9L * 60 + 40, done.workedMinutes)
    }

    @Test
    fun readsAndroidRecords() {
        val t = Tracker(mapOf("2026-12-14" to "2026-12-14T08:00|2026-12-14T17:40|", "2026-12-15" to "||off"), zone)
        assertEquals(PhaseKind.DONE, t.status(at(monday, 18, 0)).kind)
        assertEquals(PhaseKind.DAY_OFF, t.status(at(monday.plusDays(1), 8, 0)).kind)
        assertEquals("||off", t.records["2026-12-15"])
    }

    @Test
    fun validation() {
        val t = Tracker(emptyMap(), zone)
        assertEquals("Check-in opens at 06:45", t.checkInAtTimeOfDay(6, 40, at(monday, 6, 50)))
        assertEquals("That time hasn't happened yet", t.checkInAtTimeOfDay(9, 0, at(monday, 8, 0)))
        assertNull(t.checkInAtTimeOfDay(7, 30, at(monday, 8, 0)))
        // 7:30 is not after the 7:30 check-in, so it is taken as 7:30 tomorrow: not yet.
        assertEquals("That time hasn't happened yet", t.checkOutAtTimeOfDay(7, 30, at(monday, 8, 0)))
        assertNull(t.checkOutAtTimeOfDay(17, 0, at(monday, 17, 30)))
        assertEquals(PhaseKind.DONE, t.status(at(monday, 17, 30)).kind)
    }

    @Test
    fun daysOffSkipWeekendsAndGroup() {
        val t = Tracker(emptyMap(), zone)
        // Fri 18 – Tue 22 Dec: Fri, Mon, Tue
        assertEquals(3, t.addDaysOff("2026-12-18", "2026-12-22"))
        val ranges = t.upcomingDaysOff(at(monday, 9, 0))
        assertEquals(1, ranges.size)
        assertEquals(listOf("2026-12-18", "2026-12-21", "2026-12-22"), ranges[0].dates)
        t.removeDaysOff(ranges[0].dates)
        assertTrue(t.records.isEmpty())
    }

    @Test
    fun planHasCheckInRemindersAndNags() {
        val t = Tracker(emptyMap(), zone)
        val plan = t.plan(at(monday, 0, 0), 60)
        val monday = plan.reminders.filter { it.date == "2026-12-14" }
        assertEquals(
            listOf("07:00", "08:00", "08:30", "09:00", "09:30", "09:45", "09:55", "10:05", "10:15", "10:25"),
            monday.map { hhmm(it.at) },
        )
        assertEquals(7, monday.count { !it.isNag })
        assertTrue(monday.all { it.kind == ReminderKind.CHECK_IN })
        assertEquals(at(this.monday, 8, 0), monday[0].nextAt)
        assertNull(monday[6].nextAt) // 9:55 is the last reminder
        assertEquals(60, plan.reminders.size)
        assertTrue(plan.truncated)
        // Weekends have none
        assertTrue(plan.reminders.none { it.date == "2026-12-19" || it.date == "2026-12-20" })
        assertEquals(plan.reminders.size, plan.reminders.map { it.identifier }.toSet().size)
    }

    @Test
    fun planAfterCheckInHasCheckoutRemindersAndNags() {
        val t = Tracker(emptyMap(), zone)
        t.checkInNow(at(monday, 8, 0))
        val plan = t.plan(at(monday, 8, 1), 20)
        val today = plan.reminders.filter { it.date == "2026-12-14" }
        assertEquals(
            listOf("17:06", "17:21", "17:31", "17:36", "17:41", "17:51", "18:01", "18:11"),
            today.map { hhmm(it.at) },
        )
        assertTrue(today.all { it.kind == ReminderKind.CHECK_OUT })
        assertEquals(at(monday, 17, 36), today[0].due)
        assertNotNull(today[0].latest)
        // Then Tuesday's check-in reminders
        assertEquals("07:00", hhmm(plan.reminders[today.size].at))
        assertEquals(ReminderKind.CHECK_IN, plan.reminders[today.size].kind)
    }

    @Test
    fun noRemindersOnADayOff() {
        val t = Tracker(emptyMap(), zone)
        t.setTodayOff(at(monday, 6, 0), true)
        val plan = t.plan(at(monday, 6, 0), 10)
        assertTrue(plan.reminders.none { it.date == "2026-12-14" })
        assertEquals("2026-12-15", plan.reminders.first().date)
    }
}

private fun LocalDate.plusDays(n: Int) = plus(n, DateTimeUnit.DAY)
