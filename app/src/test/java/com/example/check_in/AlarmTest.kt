package com.example.check_in

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AlarmTest {
    private val day = LocalDate.of(2026, 12, 29)

    @Test
    fun earlyRemindersAreGentleAndTheLastOnesRing() {
        assertEquals(
            listOf("09:45", "09:55"),
            Schedule.CHECK_IN_REMINDERS.filter { Schedule.alarmByDefault(it) }.map { it.toString() },
        )
        assertEquals(
            listOf(-5, 0, 5),
            Schedule.CHECK_OUT_REMINDERS.map { it.toMinutes().toInt() }.filter { Schedule.alarmByDefault(it) },
        )
    }

    @Test
    fun remindersSavedByOlderVersionsGetTheDefaults() {
        assertEquals(
            listOf(Toggle(LocalTime.of(7, 0), on = true, alarm = false), Toggle(LocalTime.of(9, 50), on = false, alarm = true)),
            decodeToggles("07:00=1;09:50=0", LocalTime::parse, Schedule::alarmByDefault),
        )
    }

    @Test
    fun alarmChoiceIsSaved() {
        val list = listOf(Toggle(-30, on = true, alarm = true), Toggle(0, on = true, alarm = false), Toggle(5, on = false, alarm = true))
        assertEquals("-30=1=1;0=1=0;5=0=1", encodeToggles(list))
        assertEquals(list, decodeToggles(encodeToggles(list), String::toInt, Schedule::alarmByDefault))
    }

    @Test
    fun eachReminderUsesItsOwnChoice() {
        val checkIn = listOf(Toggle(LocalTime.of(7, 0), on = true, alarm = false), Toggle(LocalTime.of(8, 0), on = true, alarm = true))
        val checkOut = listOf(Toggle(-30, on = true, alarm = false), Toggle(0, on = true, alarm = true))
        fun rings(phase: Phase, h: Int, m: Int) = ringsLikeAlarm(phase, day.atTime(h, m), checkIn, checkOut)

        val waiting = Phase.AwaitingCheckIn(day.atTime(10, 0))
        assertFalse(rings(waiting, 7, 0))
        assertTrue(rings(waiting, 8, 0))

        val leaving = Phase.CheckOutDue(day.atTime(8, 0), day.atTime(17, 12))
        assertFalse(rings(leaving, 16, 42))
        assertTrue(rings(leaving, 17, 12))

        assertFalse(rings(Phase.DayOff, 8, 0))
    }
}
