package com.example.check_in

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.time.toJavaDuration
import com.example.check_in.shared.DayRecord as SharedRecord
import com.example.check_in.shared.Phase as SharedPhase
import com.example.check_in.shared.Schedule as Rules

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

/**
 * The rules for when reminders go off. They live in the shared module (shared/src/commonMain,
 * also used by the iPhone app); this object hands them to the Android code in java.time types,
 * so the rest of the app is unchanged.
 */
object Schedule {
    val WINDOW_START: LocalTime = Rules.WINDOW_START.toJavaLocalTime()
    val WINDOW_END: LocalTime = Rules.WINDOW_END.toJavaLocalTime()

    val CHECK_IN_REMINDERS: List<LocalTime> = Rules.CHECK_IN_REMINDERS.map { it.toJavaLocalTime() }

    /** Shift length up to Sunday 27 December 2026. */
    val OLD_SHIFT: Duration = Rules.OLD_SHIFT.toJavaDuration()

    /** Shift length from Monday 28 December 2026 on. */
    val NEW_SHIFT: Duration = Rules.NEW_SHIFT.toJavaDuration()
    val NEW_SHIFT_FROM: LocalDate = Rules.NEW_SHIFT_FROM.toJavaLocalDate()

    val OLD_TOLERANCE: Duration = Rules.OLD_TOLERANCE.toJavaDuration()
    val NEW_TOLERANCE: Duration = Rules.NEW_TOLERANCE.toJavaDuration()

    fun toleranceFor(date: LocalDate): Duration = Rules.toleranceFor(date.toKotlinLocalDate()).toJavaDuration()

    fun shiftFor(date: LocalDate): Duration = Rules.shiftFor(date.toKotlinLocalDate()).toJavaDuration()

    /** Relative to the mandatory checkout time. */
    val CHECK_OUT_REMINDERS: List<Duration> = Rules.CHECK_OUT_REMINDERS.map { it.toJavaDuration() }

    fun isWorkday(date: LocalDate): Boolean = Rules.isWorkday(date.toKotlinLocalDate())

    fun shiftStart(checkIn: LocalDateTime): LocalDateTime =
        Rules.shiftStart(checkIn.toKotlinLocalDateTime()).toJavaLocalDateTime()

    fun dueTime(checkIn: LocalDateTime): LocalDateTime =
        Rules.dueTime(checkIn.toKotlinLocalDateTime()).toJavaLocalDateTime()

    fun latestCheckOut(checkIn: LocalDateTime): LocalDateTime =
        Rules.latestCheckOut(checkIn.toKotlinLocalDateTime()).toJavaLocalDateTime()

    fun earliestCheckIn(date: LocalDate): LocalDateTime =
        Rules.earliestCheckIn(date.toKotlinLocalDate()).toJavaLocalDateTime()

    fun canCheckInAt(at: LocalDateTime): Boolean = Rules.canCheckInAt(at.toKotlinLocalDateTime())

    fun openShift(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): DayRecord? =
        Rules.openShift(now.toKotlinLocalDateTime(), recordOf.shared())?.android()

    fun phase(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): Phase =
        when (val p = Rules.phase(now.toKotlinLocalDateTime(), recordOf.shared())) {
            SharedPhase.Off -> Phase.Off
            SharedPhase.DayOff -> Phase.DayOff
            is SharedPhase.BeforeWindow -> Phase.BeforeWindow(p.opensAt.toJavaLocalDateTime())
            is SharedPhase.AwaitingCheckIn -> Phase.AwaitingCheckIn(p.deadline.toJavaLocalDateTime())
            is SharedPhase.Working -> Phase.Working(p.checkIn.toJavaLocalDateTime(), p.due.toJavaLocalDateTime())
            is SharedPhase.CheckOutDue -> Phase.CheckOutDue(p.checkIn.toJavaLocalDateTime(), p.due.toJavaLocalDateTime())
            is SharedPhase.Done -> Phase.Done(p.checkIn.toJavaLocalDateTime(), p.checkOut.toJavaLocalDateTime())
        }

    /** The first reminder strictly after [now], or null if there is none within a year. */
    fun nextReminder(now: LocalDateTime, recordOf: (LocalDate) -> DayRecord?): LocalDateTime? =
        Rules.nextReminder(now.toKotlinLocalDateTime(), recordOf.shared())?.toJavaLocalDateTime()

    private fun ((LocalDate) -> DayRecord?).shared(): (kotlinx.datetime.LocalDate) -> SharedRecord? =
        { date -> this(date.toJavaLocalDate())?.shared() }

    private fun DayRecord.shared() = SharedRecord(
        date.toKotlinLocalDate(), checkIn?.toKotlinLocalDateTime(), checkOut?.toKotlinLocalDateTime(), dayOff,
    )

    private fun SharedRecord.android() = DayRecord(
        date.toJavaLocalDate(), checkIn?.toJavaLocalDateTime(), checkOut?.toJavaLocalDateTime(), dayOff,
    )
}
