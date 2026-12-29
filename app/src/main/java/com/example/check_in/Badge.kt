package com.example.check_in

import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

internal fun badgeFingerprint(id: ByteArray, salt: ByteArray): String? {
    if (id.isEmpty()) return null
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(salt)
    return digest.digest(id).joinToString("") { "%02x".format(it) }
}

internal fun badgeRecord(saved: String?, scanned: String?, now: LocalDateTime, existing: DayRecord?): DayRecord? {
    val date = now.toLocalDate()
    if (saved == null || saved != scanned || existing != null ||
        !Schedule.isWorkday(date) || !Schedule.canCheckInAt(now)) return null
    return DayRecord(date, now.truncatedTo(ChronoUnit.MINUTES), null)
}

private const val BADGE_CHECK_OUT_LEAD_MINUTES = 30L

/** From when a badge tap offers to check out of [checkIn]'s shift. Fixed, whatever the reminders. */
internal fun badgeCheckOutFrom(checkIn: LocalDateTime): LocalDateTime =
    Schedule.dueTime(checkIn).minusMinutes(BADGE_CHECK_OUT_LEAD_MINUTES)

/** The checkout time to ask the user to confirm, or null when a tap must change nothing. */
internal fun badgeCheckOut(saved: String?, scanned: String?, now: LocalDateTime, shift: DayRecord?): LocalDateTime? {
    val checkIn = shift?.takeIf { it.isOpen }?.checkIn ?: return null
    if (saved == null || saved != scanned || now < badgeCheckOutFrom(checkIn)) return null
    return now.truncatedTo(ChronoUnit.MINUTES)
}

private const val ARRIVAL_RETRY_MINUTES = 10L

private fun arrivalPending(now: LocalDateTime, existing: DayRecord?, last: String?): Boolean =
    Schedule.isWorkday(now.toLocalDate()) && existing == null &&
        now.toLocalTime() < LocalTime.NOON && last != now.toLocalDate().toString()

/** Whether an arrival may alert now: once per workday, from when check-in opens until noon. */
internal fun arrivalDue(now: LocalDateTime, existing: DayRecord?, last: String?): Boolean =
    arrivalPending(now, existing, last) && Schedule.canCheckInAt(now)

/** When to look again after Android reports an arrival: when check-in opens, then every few minutes. */
internal fun nextArrivalCheck(now: LocalDateTime, existing: DayRecord?, last: String?): LocalDateTime? {
    if (!arrivalPending(now, existing, last)) return null
    if (!Schedule.canCheckInAt(now)) return Schedule.earliestCheckIn(now.toLocalDate())
    return now.plusMinutes(ARRIVAL_RETRY_MINUTES).takeIf { it.toLocalTime() < LocalTime.NOON }
}
