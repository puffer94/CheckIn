package com.example.check_in.shared

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/*
 * The iPhone app's view of the rules. Swift only deals in plain values: times are seconds since
 * 1970 (Swift's Date.timeIntervalSince1970), dates are "2026-12-15" strings, and the records are
 * the same "checkIn|checkOut|off" strings per date that the Android app keeps in SharedPreferences.
 * All the decisions (validation, phases, which notifications to schedule) are made here, in
 * common code, so they are unit tested on any computer.
 */

/** What the main screen shows. Times are epoch seconds; null when they don't apply. */
enum class PhaseKind { OFF, DAY_OFF, BEFORE_WINDOW, AWAITING_CHECK_IN, WORKING, CHECK_OUT_DUE, DONE }

class Status(
    val kind: PhaseKind,
    val today: String,
    /** Today's earliest allowed check-in (6:45, or 6:50 from 28 December). */
    val earliestCheckIn: Long,
    /** Start of the check-in window (7:00) and its end (10:00) for today. */
    val windowStart: Long,
    val windowEnd: Long,
    val checkIn: Long?,
    val checkOut: Long?,
    /** When the shift is counted from: 7:00 for an earlier check-in. */
    val shiftStart: Long?,
    val due: Long?,
    val latest: Long?,
    val workedMinutes: Long?,
    val nextReminder: Long?,
)

enum class ReminderKind { CHECK_IN, CHECK_OUT }

/**
 * One local notification to schedule. [isNag] marks the iPhone-only repeats after a window's last
 * reminder (see [Tracker.NAG_EVERY]). [deadline] is 10:00 for check-in; [due] and [latest] are the
 * checkout times; [nextAt] is the following reminder of the same window, if any.
 */
class PlannedReminder(
    val identifier: String,
    val kind: ReminderKind,
    val date: String,
    val at: Long,
    val isNag: Boolean,
    val deadline: Long?,
    val due: Long?,
    val latest: Long?,
    val nextAt: Long?,
)

class Plan(val reminders: List<PlannedReminder>, val truncated: Boolean)

class DaysOffRange(val dates: List<String>, val first: Long, val last: Long)

class HistoryRow(
    val date: String,
    val day: Long,
    val checkIn: Long?,
    val checkOut: Long?,
    val dayOff: Boolean,
    val workedMinutes: Long?,
)

class InfoSection(val title: String, val lines: List<String>)

@OptIn(ExperimentalTime::class)
class Tracker(records: Map<String, String>, private val zone: TimeZone) {
    constructor(records: Map<String, String>) : this(records, TimeZone.currentSystemDefault())

    private val byDate: MutableMap<LocalDate, DayRecord> = records.mapNotNull { (key, value) ->
        runCatching { RecordCodec.decode(LocalDate.parse(key), value) }.getOrNull()?.let { it.date to it }
    }.toMap().toMutableMap()

    /** The records to save, in the same format as they came in. */
    val records: Map<String, String>
        get() = byDate.values.associate { it.date.toString() to RecordCodec.encode(it) }

    private fun get(date: LocalDate): DayRecord? = byDate[date]

    private fun save(record: DayRecord) {
        if (record.checkIn == null && record.checkOut == null && !record.dayOff) byDate.remove(record.date)
        else byDate[record.date] = record
    }

    private fun local(epochSeconds: Long): LocalDateTime =
        Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(zone)

    private fun epoch(at: LocalDateTime): Long = at.toInstant(zone).epochSeconds

    private fun thisMinute(now: Long): LocalDateTime =
        local(now).let { LocalDateTime(it.date, LocalTime(it.hour, it.minute)) }

    // ---- What the screen shows ----

    fun status(now: Long): Status {
        val at = local(now)
        val today = at.date
        val phase = Schedule.phase(at, ::get)
        val (kind, checkIn, checkOut) = when (phase) {
            Phase.Off -> Triple(PhaseKind.OFF, null, null)
            Phase.DayOff -> Triple(PhaseKind.DAY_OFF, null, null)
            is Phase.BeforeWindow -> Triple(PhaseKind.BEFORE_WINDOW, null, null)
            is Phase.AwaitingCheckIn -> Triple(PhaseKind.AWAITING_CHECK_IN, null, null)
            is Phase.Working -> Triple(PhaseKind.WORKING, phase.checkIn, null)
            is Phase.CheckOutDue -> Triple(PhaseKind.CHECK_OUT_DUE, phase.checkIn, null)
            is Phase.Done -> Triple(PhaseKind.DONE, phase.checkIn, phase.checkOut)
        }
        return Status(
            kind = kind,
            today = today.toString(),
            earliestCheckIn = epoch(Schedule.earliestCheckIn(today)),
            windowStart = epoch(today.atTime(Schedule.WINDOW_START)),
            windowEnd = epoch(today.atTime(Schedule.WINDOW_END)),
            checkIn = checkIn?.let(::epoch),
            checkOut = checkOut?.let(::epoch),
            shiftStart = checkIn?.let { epoch(Schedule.shiftStart(it)) },
            due = checkIn?.let { epoch(Schedule.dueTime(it)) },
            latest = checkIn?.let { epoch(Schedule.latestCheckOut(it)) },
            workedMinutes = if (checkIn != null && checkOut != null) minutesBetween(checkIn, checkOut) else null,
            nextReminder = Schedule.nextReminder(at, ::get)?.let(::epoch),
        )
    }

    // ---- Registering times. Each returns an error message to show, or null when it worked. ----

    fun checkInNow(now: Long): String? = checkInAt(thisMinute(now), now)

    /** "I checked in at another time": a time of day, today. */
    fun checkInAtTimeOfDay(hour: Int, minute: Int, now: Long): String? =
        checkInAt(local(now).date.atTime(hour, minute), now)

    private fun checkInAt(at: LocalDateTime, now: Long): String? {
        if (at > local(now) + 1.minutes) return "That time hasn't happened yet"
        if (!Schedule.canCheckInAt(at)) return "Check-in opens at ${hhmm(Schedule.earliestCheckIn(at.date))}"
        val existing = get(at.date)
        if (existing?.checkOut != null && existing.checkOut <= at) return "Check-in must be before your checkout"
        save(DayRecord(at.date, at, existing?.checkOut))
        return null
    }

    fun checkOutNow(now: Long): String? = checkOutAt(thisMinute(now), now)

    /** "I checked out at another time": on the shift's date, or the next day if that is before the check-in. */
    fun checkOutAtTimeOfDay(hour: Int, minute: Int, now: Long): String? {
        val shift = Schedule.openShift(local(now), ::get) ?: return null
        var at = shift.date.atTime(hour, minute)
        if (at <= shift.checkIn!!) at = at.date.plus(1, DateTimeUnit.DAY).atTime(at.time)
        return checkOutAt(at, now)
    }

    private fun checkOutAt(at: LocalDateTime, now: Long): String? {
        val shift = Schedule.openShift(local(now), ::get) ?: return null
        if (at <= shift.checkIn!!) return "Checkout must be after your check-in"
        if (at > local(now) + 1.minutes) return "That time hasn't happened yet"
        save(shift.copy(checkOut = at))
        return null
    }

    fun undoCheckIn(now: Long) {
        Schedule.openShift(local(now), ::get)?.let { byDate.remove(it.date) }
    }

    /** Marks a day off, or clears it. Never touches a day that already has a check-in. */
    fun setDayOff(date: String, off: Boolean) {
        val day = LocalDate.parse(date)
        if (get(day)?.checkIn != null) return
        save(DayRecord(day, null, null, dayOff = off))
    }

    fun setTodayOff(now: Long, off: Boolean) = setDayOff(local(now).date.toString(), off)

    /** Marks every workday from [start] to [end] off, leaving checked-in days alone. Returns how many. */
    fun addDaysOff(start: String, end: String): Int {
        val last = LocalDate.parse(end)
        val days = generateSequence(LocalDate.parse(start)) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= last }
            .filter { Schedule.isWorkday(it) && get(it)?.checkIn == null }.toList()
        days.forEach { setDayOff(it.toString(), true) }
        return days.size
    }

    fun removeDaysOff(dates: List<String>) = dates.forEach { setDayOff(it, false) }

    // ---- Lists ----

    /** Upcoming days off, consecutive workdays as one range (a vacation is one line). */
    fun upcomingDaysOff(now: Long): List<DaysOffRange> {
        val today = local(now).date
        val ranges = mutableListOf<MutableList<LocalDate>>()
        byDate.values.filter { it.isSkipped && it.date >= today }.map { it.date }.sorted().forEach { d ->
            val last = ranges.lastOrNull()?.last()
            if (last != null && nextWorkday(last) == d) ranges.last().add(d) else ranges.add(mutableListOf(d))
        }
        return ranges.map { days ->
            DaysOffRange(days.map(LocalDate::toString), epoch(days.first().atTime(12, 0)), epoch(days.last().atTime(12, 0)))
        }
    }

    fun history(now: Long, limit: Int): List<HistoryRow> {
        val today = local(now).date
        return byDate.values.filter { it.date <= today && (it.checkIn != null || it.dayOff) }
            .sortedByDescending { it.date }.take(limit).map { r ->
                HistoryRow(
                    date = r.date.toString(),
                    day = epoch(r.date.atTime(12, 0)),
                    checkIn = r.checkIn?.let(::epoch),
                    checkOut = r.checkOut?.let(::epoch),
                    dayOff = r.isSkipped,
                    workedMinutes = if (r.checkIn != null && r.checkOut != null) minutesBetween(r.checkIn, r.checkOut) else null,
                )
            }
    }

    /** The rules behind the ⓘ button, like the Android app's dialog. */
    fun scheduleInfo(now: Long): List<InfoSection> {
        val today = local(now).date
        val changeDay = "Mon 28 Dec"
        val changing = today < Schedule.NEW_SHIFT_FROM
        return listOf(
            InfoSection(
                "Check-in",
                listOf(
                    "Window 07:00 – 10:00. Earliest check-in ${hhmm(Schedule.earliestCheckIn(today))}; " +
                        "the shift is counted from 07:00.",
                    "Reminders at " + Schedule.CHECK_IN_REMINDERS.joinToString(", ") + ".",
                ),
            ),
            InfoSection(
                "Shift",
                listOf(
                    if (changing) "${hours(Schedule.OLD_SHIFT)}, then ${hours(Schedule.NEW_SHIFT)} from $changeDay."
                    else hours(Schedule.NEW_SHIFT) + ".",
                ),
            ),
            InfoSection(
                "Checkout",
                listOf(
                    "Latest checkout ${Schedule.toleranceFor(today).inWholeMinutes} min after the checkout time" +
                        (if (changing) " (${Schedule.NEW_TOLERANCE.inWholeMinutes} min from $changeDay, " +
                            "with earliest check-in ${hhmm(Schedule.earliestCheckIn(Schedule.NEW_SHIFT_FROM))})."
                        else "."),
                    "Reminders 30, 15 and 5 min before, at checkout time, and 5 min after.",
                ),
            ),
            InfoSection(
                "Days off",
                listOf(
                    "Tap \"Not working today\" on the 7:00 reminder or in the app, " +
                        "or plan vacations under Days off. No reminders on those days.",
                ),
            ),
            InfoSection(
                "On iPhone",
                listOf(
                    "iOS can't pin a notification that comes back when swiped away. Instead, if you still " +
                        "haven't registered after a window's last reminder, it reminds you again every " +
                        "${NAG_EVERY.inWholeMinutes} min, $NAG_COUNT times.",
                    "Reminders are scheduled ahead whenever you open the app. Open it at least once a week.",
                ),
            ),
        )
    }

    // ---- Notifications ----

    /**
     * The next [limit] local notifications, in time order. iOS keeps at most 64 pending per app,
     * so the app asks for fewer and plans again each time it opens or a time is registered.
     * [Plan.truncated] says the list was cut short and more reminders follow later.
     */
    fun plan(now: Long, limit: Int): Plan {
        val start = local(now)
        val horizon = start.date.plus(HORIZON_DAYS, DateTimeUnit.DAY).atTime(0, 0)

        // The rule reminders, as the Android app rings them, grouped by window.
        class Window(val kind: ReminderKind, val date: LocalDate, val times: MutableList<LocalDateTime>)
        val windows = mutableListOf<Window>()
        var t = Schedule.nextReminder(start, ::get)
        var count = 0
        while (t != null && t < horizon && count < limit + 1) {
            val shift = Schedule.openShift(t, ::get)
            val kind = if (shift != null) ReminderKind.CHECK_OUT else ReminderKind.CHECK_IN
            val date = shift?.date ?: t.date
            val window = windows.lastOrNull()?.takeIf { it.kind == kind && it.date == date }
                ?: Window(kind, date, mutableListOf()).also { windows += it }
            window.times += t
            count++
            t = Schedule.nextReminder(t, ::get)
        }

        val all = mutableListOf<PlannedReminder>()
        for (w in windows) {
            val record = get(w.date)
            val due = if (w.kind == ReminderKind.CHECK_OUT) Schedule.dueTime(record!!.checkIn!!) else null
            val latest = if (w.kind == ReminderKind.CHECK_OUT) Schedule.latestCheckOut(record!!.checkIn!!) else null
            val deadline = if (w.kind == ReminderKind.CHECK_IN) w.date.atTime(Schedule.WINDOW_END) else null
            val finalTime = if (due != null) due + Schedule.CHECK_OUT_REMINDERS.last()
            else w.date.atTime(Schedule.CHECK_IN_REMINDERS.last())
            val givenUpAt = Schedule.earliestCheckIn(w.date.plus(1, DateTimeUnit.DAY))

            val nags = if (w.times.last() == finalTime) {
                (1..NAG_COUNT).map { finalTime + NAG_EVERY * it }
                    .filter { w.kind == ReminderKind.CHECK_IN || it < givenUpAt }
            } else emptyList()
            val times = w.times + nags
            times.forEachIndexed { i, at ->
                all += PlannedReminder(
                    identifier = "${w.kind.name.lowercase()}-${w.date}-${hhmm(at)}",
                    kind = w.kind,
                    date = w.date.toString(),
                    at = epoch(at),
                    isNag = at in nags,
                    deadline = deadline?.let(::epoch),
                    due = due?.let(::epoch),
                    latest = latest?.let(::epoch),
                    nextAt = times.getOrNull(i + 1)?.takeIf { it !in nags }?.let(::epoch),
                )
            }
        }
        all.sortBy { it.at }
        return Plan(all.take(limit), truncated = all.size > limit || t != null)
    }

    companion object {
        /** iPhone only: after a window's last reminder, nag again this often… */
        val NAG_EVERY: Duration = 10.minutes

        /** …this many times, unless the time gets registered. */
        const val NAG_COUNT = 3

        /** How far ahead to plan. Well past a week, so a few days without opening the app is fine. */
        private const val HORIZON_DAYS = 21

        private fun nextWorkday(date: LocalDate): LocalDate =
            generateSequence(date.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }.first(Schedule::isWorkday)

        private fun minutesBetween(from: LocalDateTime, to: LocalDateTime): Long {
            fun abs(t: LocalDateTime) = t.date.toEpochDays() * 24 * 60 + t.hour * 60 + t.minute
            return abs(to) - abs(from)
        }

        private fun pad(n: Int) = n.toString().padStart(2, '0')

        private fun hhmm(t: LocalDateTime) = "${pad(t.hour)}:${pad(t.minute)}"

        private fun hours(d: Duration) = "${d.inWholeHours}h ${d.inWholeMinutes % 60}m"
    }
}

/** One record per date: "checkIn|checkOut|off", the format the Android app stores. */
object RecordCodec {
    fun encode(record: DayRecord): String =
        "${record.checkIn ?: ""}|${record.checkOut ?: ""}|${if (record.dayOff) "off" else ""}"

    fun decode(date: LocalDate, value: String): DayRecord {
        val parts = value.split('|')
        fun at(i: Int) = parts.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse)
        return DayRecord(date, at(0), at(1), dayOff = parts.getOrNull(2) == "off")
    }
}
