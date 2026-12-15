package com.example.check_in.shared

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/*
 * The rules for when reminders go off, shared by the Android and iPhone apps.
 * Pure Kotlin with no platform code, so it is unit tested once (commonTest) for both.
 *
 * Times are wall-clock local times (LocalDateTime), the same as java.time.LocalDateTime on
 * Android: adding 9h36m to 8:00 gives 17:36 even across a daylight-saving change.
 */

/**
 * One work day: when the user checked in and out, keyed by the date of the check-in.
 * [dayOff] marks a vacation day or permit: no reminders for it unless the user checks in anyway.
 */
data class DayRecord(
    val date: LocalDate,
    val checkIn: LocalDateTime?,
    val checkOut: LocalDateTime?,
    val dayOff: Boolean = false,
) {
    val isOpen: Boolean get() = checkIn != null && checkOut == null
    val isSkipped: Boolean get() = dayOff && checkIn == null
}

/** Where the user is in their day, which decides what the app and notifications show. */
sealed interface Phase {
    /** Weekend and nothing open. */
    data object Off : Phase

    /** A workday the user marked as a day off (vacation, permit). */
    data object DayOff : Phase

    /** Workday, before the check-in window opens. */
    data class BeforeWindow(val opensAt: LocalDateTime) : Phase

    /** Workday, not checked in yet. [deadline] is the end of the tolerance window. */
    data class AwaitingCheckIn(val deadline: LocalDateTime) : Phase

    /** Checked in, more than 30 minutes left in the shift. */
    data class Working(val checkIn: LocalDateTime, val due: LocalDateTime) : Phase {
        val latest: LocalDateTime get() = Schedule.latestCheckOut(checkIn)
    }

    /** Checked in, 30 minutes or less left (or past due): checkout notification is up. */
    data class CheckOutDue(val checkIn: LocalDateTime, val due: LocalDateTime) : Phase {
        val latest: LocalDateTime get() = Schedule.latestCheckOut(checkIn)
    }

    /** Checked in and out today. */
    data class Done(val checkIn: LocalDateTime, val checkOut: LocalDateTime) : Phase
}

/** The rules for when reminders go off. */
object Schedule {
    val WINDOW_START: LocalTime = LocalTime(7, 0)
    val WINDOW_END: LocalTime = LocalTime(10, 0)

    val CHECK_IN_REMINDERS: List<LocalTime> = listOf(
        LocalTime(7, 0),
        LocalTime(8, 0),
        LocalTime(8, 30),
        LocalTime(9, 0),
        LocalTime(9, 30),
        LocalTime(9, 45),
        LocalTime(9, 55),
    )

    /** Shift length up to Sunday 27 December 2026. */
    val OLD_SHIFT: Duration = 9.hours + 36.minutes

    /** Shift length from Monday 28 December 2026 on. */
    val NEW_SHIFT: Duration = 9.hours + 12.minutes
    val NEW_SHIFT_FROM: LocalDate = LocalDate(2026, 12, 28)

    /**
     * The tolerance works both ways: how early before 7:00 a check-in is allowed, and how long
     * after the checkout time a checkout still counts. 15 minutes now, 10 with the new shift.
     */
    val OLD_TOLERANCE: Duration = 15.minutes
    val NEW_TOLERANCE: Duration = 10.minutes

    fun toleranceFor(date: LocalDate): Duration = if (date < NEW_SHIFT_FROM) OLD_TOLERANCE else NEW_TOLERANCE

    fun shiftFor(date: LocalDate): Duration = if (date < NEW_SHIFT_FROM) OLD_SHIFT else NEW_SHIFT

    /** Relative to the mandatory checkout time. */
    val CHECK_OUT_REMINDERS: List<Duration> = listOf(-30, -15, -5, 0, 5).map { it.minutes }

    private val CHECK_OUT_LEAD: Duration = 30.minutes

    fun isWorkday(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY

    /** The shift is counted from 7:00 even when the check-in was earlier (6:50 at the earliest). */
    fun shiftStart(checkIn: LocalDateTime): LocalDateTime =
        maxOf(checkIn, checkIn.date.atTime(WINDOW_START))

    fun dueTime(checkIn: LocalDateTime): LocalDateTime =
        shiftStart(checkIn) + shiftFor(checkIn.date)

    fun latestCheckOut(checkIn: LocalDateTime): LocalDateTime =
        dueTime(checkIn) + toleranceFor(checkIn.date)

    /** No check-in can be registered before this (6:45, or 6:50 from 28 December), though reminders start at 7:00. */
    fun earliestCheckIn(date: LocalDate): LocalDateTime = date.atTime(WINDOW_START) - toleranceFor(date)

    fun canCheckInAt(at: LocalDateTime): Boolean = at >= earliestCheckIn(at.date)

    /**
     * The shift still waiting for a checkout: today's, or yesterday's if it ran past midnight.
     * An open shift from yesterday is given up once today's check-in opens.
     */
    fun openShift(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): DayRecord? {
        val today = now.date
        recordOf(today)?.let { if (it.isOpen) return it }
        val yesterday = recordOf(today.minus(1, DateTimeUnit.DAY))
        return yesterday?.takeIf { it.isOpen && now < earliestCheckIn(today) }
    }

    fun phase(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): Phase {
        openShift(now, recordOf)?.let { shift ->
            val checkIn = shift.checkIn!!
            val due = dueTime(checkIn)
            return if (now < due - CHECK_OUT_LEAD) Phase.Working(checkIn, due)
            else Phase.CheckOutDue(checkIn, due)
        }
        val today = now.date
        val record = recordOf(today)
        if (record?.checkIn != null && record.checkOut != null) {
            return Phase.Done(record.checkIn, record.checkOut)
        }
        if (record?.isSkipped == true) return Phase.DayOff
        if (!isWorkday(today)) return Phase.Off
        if (now.time < WINDOW_START) return Phase.BeforeWindow(today.atTime(WINDOW_START))
        return Phase.AwaitingCheckIn(today.atTime(WINDOW_END))
    }

    /**
     * The first reminder strictly after [now], or null if there is none within a year.
     * Looks as far ahead as it takes, so a long vacation doesn't stop the reminders coming back.
     */
    fun nextReminder(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): LocalDateTime? {
        val today = now.date
        var best: LocalDateTime? = null
        for (offset in -1..366) {
            val date = today.plus(offset, DateTimeUnit.DAY)
            // A day's reminders never start before that day, so nothing later can beat [best].
            if (best != null && date.atTime(LocalTime(0, 0)) > best) break
            val record = recordOf(date)
            val times = when {
                record != null && record.isOpen -> {
                    val due = dueTime(record.checkIn!!)
                    val givenUpAt = earliestCheckIn(date.plus(1, DateTimeUnit.DAY))
                    CHECK_OUT_REMINDERS.map { due + it }.filter { it < givenUpAt }
                }
                record?.checkIn != null -> emptyList() // done for that day
                record?.isSkipped == true -> emptyList() // day off
                offset >= 0 && isWorkday(date) -> CHECK_IN_REMINDERS.map { date.atTime(it) }
                else -> emptyList()
            }
            times.filter { it > now }.minOrNull()?.let { if (best == null || it < best) best = it }
        }
        return best
    }
}
