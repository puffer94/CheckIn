package com.example.check_in

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Time away during a shift, such as moving between home and the office. [back] is null until the return. */
data class Away(val left: LocalDateTime, val back: LocalDateTime?)

/**
 * One work day: when the user checked in and out, keyed by the date of the check-in.
 * [dayOff] marks a vacation day or permit: no reminders for it unless the user checks in anyway.
 */
data class DayRecord(
    val date: LocalDate,
    val checkIn: LocalDateTime?,
    val checkOut: LocalDateTime?,
    val dayOff: Boolean = false,
    /** The user had permission to check out before the checkout time. */
    val earlyPermission: Boolean = false,
    /** Only a note: the shift stays open, so the checkout time and reminders don't move. */
    val away: List<Away> = emptyList(),
) {
    val isAway: Boolean get() = isOpen && away.lastOrNull()?.let { it.back == null } == true

    fun leave(at: LocalDateTime): DayRecord = if (!isOpen || isAway) this else copy(away = away + Away(at, null))

    /** Back within a minute counts as a mistaken tap, and leaves no note. */
    fun comeBack(at: LocalDateTime): DayRecord {
        if (!isAway) return this
        val left = away.last().left
        return copy(away = away.dropLast(1) + if (at > left.plusMinutes(1)) listOf(Away(left, at)) else emptyList())
    }

    val isOpen: Boolean get() = checkIn != null && checkOut == null
    val leftEarly: Boolean get() = checkIn != null && checkOut != null && checkOut < Schedule.dueTime(checkIn)

    /** Checked out on a later day than the shift ended, so the checkout was probably forgotten. */
    val leftNextDay: Boolean get() = checkIn != null && checkOut != null &&
        checkOut.toLocalDate() > Schedule.dueTime(checkIn).toLocalDate()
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

    /** Checked in, before the checkout notification goes up (30 min before checkout by default). */
    data class Working(val checkIn: LocalDateTime, val due: LocalDateTime) : Phase {
        val latest: LocalDateTime get() = Schedule.latestCheckOut(checkIn)
    }

    /** Checked in, checkout notification is up: from the earliest checkout reminder on. */
    data class CheckOutDue(val checkIn: LocalDateTime, val due: LocalDateTime) : Phase {
        val latest: LocalDateTime get() = Schedule.latestCheckOut(checkIn)
    }

    /** Checked in and out today. */
    data class Done(
        val checkIn: LocalDateTime,
        val checkOut: LocalDateTime,
        val earlyPermission: Boolean = false,
    ) : Phase
}

/**
 * The reminders that are switched on. The user picks them on the Reminders screen;
 * [DEFAULT] is the original schedule, which Reset brings back.
 */
data class ReminderTimes(
    /** Times of day, between 7:00 and 10:00. */
    val checkIn: List<LocalTime>,
    /** Relative to the checkout time: negative is before, positive after. */
    val checkOut: List<Duration>,
) {
    /**
     * How long before the checkout time the checkout notification goes up: at the earliest
     * checkout reminder, and never later than 30 minutes before.
     */
    val checkOutLead: Duration
        get() = maxOf(MIN_LEAD, checkOut.minOrNull()?.negated() ?: Duration.ZERO)

    companion object {
        private val MIN_LEAD: Duration = Duration.ofMinutes(30)
        val DEFAULT = ReminderTimes(Schedule.CHECK_IN_REMINDERS, Schedule.CHECK_OUT_REMINDERS)
    }
}

/** The rules for when reminders go off. Pure logic, no Android, so it can be unit tested. */
object Schedule {
    val WINDOW_START: LocalTime = LocalTime.of(7, 0)
    val WINDOW_END: LocalTime = LocalTime.of(10, 0)

    /** Default check-in reminders. */
    val CHECK_IN_REMINDERS: List<LocalTime> = listOf(
        LocalTime.of(7, 0),
        LocalTime.of(8, 0),
        LocalTime.of(8, 30),
        LocalTime.of(9, 0),
        LocalTime.of(9, 30),
        LocalTime.of(9, 45),
        LocalTime.of(9, 55),
    )

    /** Shift length up to Sunday 27 December 2026. */
    val OLD_SHIFT: Duration = Duration.ofHours(9).plusMinutes(36)

    /** Shift length from Monday 28 December 2026 on. */
    val NEW_SHIFT: Duration = Duration.ofHours(9).plusMinutes(12)
    val NEW_SHIFT_FROM: LocalDate = LocalDate.of(2026, 12, 28)

    /**
     * The tolerance works both ways: how early before 7:00 a check-in is allowed, and how long
     * after the checkout time a checkout still counts. 15 minutes now, 10 with the new shift.
     */
    val OLD_TOLERANCE: Duration = Duration.ofMinutes(15)
    val NEW_TOLERANCE: Duration = Duration.ofMinutes(10)

    fun toleranceFor(date: LocalDate): Duration = if (date < NEW_SHIFT_FROM) OLD_TOLERANCE else NEW_TOLERANCE

    fun shiftFor(date: LocalDate): Duration = if (date < NEW_SHIFT_FROM) OLD_SHIFT else NEW_SHIFT

    /** Default checkout reminders, relative to the checkout time. */
    val CHECK_OUT_REMINDERS: List<Duration> = listOf(-30L, -15L, -5L, 0L, 5L).map(Duration::ofMinutes)

    /** Range the user can pick checkout reminders in, in minutes around the checkout time. */
    val CHECK_OUT_RANGE: IntRange = -60..30

    /**
     * Early reminders are normal notifications, since the user may still be on their way.
     * They ring like an alarm in the last 15 minutes of check-in, and from 5 minutes before checkout.
     */
    val CHECK_IN_ALARMS_FROM: LocalTime = WINDOW_END.minusMinutes(15)
    fun alarmByDefault(checkIn: LocalTime): Boolean = checkIn >= CHECK_IN_ALARMS_FROM
    fun alarmByDefault(checkOutMinutes: Int): Boolean = checkOutMinutes >= -5

    fun isWorkday(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY

    /** The shift is counted from 7:00 even when the check-in was earlier (6:50 at the earliest). */
    fun shiftStart(checkIn: LocalDateTime): LocalDateTime =
        maxOf(checkIn, checkIn.toLocalDate().atTime(WINDOW_START))

    fun dueTime(checkIn: LocalDateTime): LocalDateTime =
        shiftStart(checkIn).plus(shiftFor(checkIn.toLocalDate()))

    fun latestCheckOut(checkIn: LocalDateTime): LocalDateTime =
        dueTime(checkIn).plus(toleranceFor(checkIn.toLocalDate()))

    /** No check-in can be registered before this (6:45, or 6:50 from 28 December), though reminders start at 7:00. */
    fun earliestCheckIn(date: LocalDate): LocalDateTime = date.atTime(WINDOW_START).minus(toleranceFor(date))

    fun canCheckInAt(at: LocalDateTime): Boolean = at >= earliestCheckIn(at.toLocalDate())

    /**
     * A checkout picked as a time of day: on the check-in's date, or the next day if it is no later
     * than the check-in and the shift has run past midnight.
     */
    fun pickedCheckOut(checkIn: LocalDateTime, picked: LocalTime, now: LocalDateTime): LocalDateTime {
        val at = checkIn.toLocalDate().atTime(picked)
        return if (at <= checkIn && now.toLocalDate() > checkIn.toLocalDate()) at.plusDays(1) else at
    }

    /**
     * The shift still waiting for a checkout: today's, or yesterday's if it ran past midnight.
     * An open shift from yesterday is given up once today's check-in opens.
     */
    fun openShift(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): DayRecord? {
        val today = now.toLocalDate()
        recordOf(today)?.let { if (it.isOpen) return it }
        val yesterday = recordOf(today.minusDays(1))
        return yesterday?.takeIf { it.isOpen && now < earliestCheckIn(today) }
    }

    fun phase(
        now: LocalDateTime,
        recordOf: (LocalDate) -> DayRecord?,
        times: ReminderTimes = ReminderTimes.DEFAULT,
    ): Phase {
        openShift(now, recordOf)?.let { shift ->
            val checkIn = shift.checkIn!!
            val due = dueTime(checkIn)
            return if (now < due.minus(times.checkOutLead)) Phase.Working(checkIn, due)
            else Phase.CheckOutDue(checkIn, due)
        }
        val today = now.toLocalDate()
        val record = recordOf(today)
        if (record?.checkIn != null && record.checkOut != null) {
            return Phase.Done(record.checkIn, record.checkOut, record.earlyPermission)
        }
        if (record?.isSkipped == true) return Phase.DayOff
        if (!isWorkday(today)) return Phase.Off
        if (now.toLocalTime() < WINDOW_START) return Phase.BeforeWindow(today.atTime(WINDOW_START))
        return Phase.AwaitingCheckIn(today.atTime(WINDOW_END))
    }

    /**
     * The first reminder strictly after [now], or null if there is none within a year.
     * Looks as far ahead as it takes, so a long vacation doesn't stop the reminders coming back.
     */
    fun nextReminder(
        now: LocalDateTime,
        recordOf: (LocalDate) -> DayRecord?,
        times: ReminderTimes = ReminderTimes.DEFAULT,
    ): LocalDateTime? {
        val today = now.toLocalDate()
        var best: LocalDateTime? = null
        for (offset in -1L..366L) {
            val date = today.plusDays(offset)
            // A day's reminders never start before that day, so nothing later can beat [best].
            if (best != null && date.atStartOfDay() > best) break
            val record = recordOf(date)
            val times = when {
                record != null && record.isOpen -> {
                    val due = dueTime(record.checkIn!!)
                    val givenUpAt = earliestCheckIn(date.plusDays(1))
                    times.checkOut.map { due.plus(it) }.filter { it < givenUpAt }
                }
                record?.checkIn != null -> emptyList() // done for that day
                record?.isSkipped == true -> emptyList() // day off
                offset >= 0 && isWorkday(date) -> times.checkIn.map { date.atTime(it) }
                else -> emptyList()
            }
            times.filter { it > now }.minOrNull()?.let { if (best == null || it < best!!) best = it }
        }
        return best
    }
}
