package com.example.check_in

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun alarmOffersWhatCanBeDoneNow() {
        fun at(h: Int, m: Int) = day.atTime(h, m)
        val waiting = Phase.AwaitingCheckIn(at(10, 0))
        val alarm = Notifications.alarmText(waiting, at(9, 45), at(9, 55))!!
        assertEquals(Answer.CHECK_IN, alarm.answer)
        assertEquals("Closes at " + formatTime(at(10, 0)), alarm.text)
        assertEquals("Next reminder " + formatTime(at(9, 55)), alarm.note)
        // Tomorrow's reminder isn't worth a mention
        assertNull(Notifications.alarmText(waiting, at(9, 55), day.plusDays(1).atTime(7, 0))!!.note)

        // Check in at 7:00: checkout 16:12, latest 16:22
        val leaving = Phase.CheckOutDue(at(7, 0), at(16, 12))
        val before = Notifications.alarmText(leaving, at(16, 7), at(16, 12))!!
        assertNull(before.answer) // checking out now would be leaving early
        assertEquals("Check out at " + formatTime(at(16, 12)), before.title)
        assertEquals("Latest checkout " + formatTime(at(16, 22)), before.text)
        for (m in listOf(12, 17, 30)) assertEquals(Answer.CHECK_OUT, Notifications.alarmText(leaving, at(16, m), null)!!.answer)
        assertNull(Notifications.alarmText(Phase.DayOff, at(9, 45), null))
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
