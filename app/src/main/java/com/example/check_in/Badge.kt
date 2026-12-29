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

internal fun arrivalDue(now: LocalDateTime, existing: DayRecord?, last: String?): Boolean =
    Schedule.isWorkday(now.toLocalDate()) && existing == null &&
        now.toLocalTime() >= LocalTime.of(6, 30) && now.toLocalTime() < LocalTime.NOON &&
        last != now.toLocalDate().toString()
