package com.example.check_in

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.LocalDateTime

/** Check-in/out records, one SharedPreferences entry per day: "2026-12-15" -> see [encodeRecord]. */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("records", Context.MODE_PRIVATE)

    fun get(date: LocalDate): DayRecord? =
        prefs.getString(date.toString(), null)?.let { parse(date, it) }

    fun all(): List<DayRecord> = prefs.all.mapNotNull { (key, value) ->
        runCatching { parse(LocalDate.parse(key), value as String) }.getOrNull()
    }.sortedByDescending { it.date }

    fun save(record: DayRecord) = prefs.edit {
        if (record.checkIn == null && record.checkOut == null && !record.dayOff) {
            remove(record.date.toString())
        } else {
            putString(record.date.toString(), encodeRecord(record))
        }
    }

    /** Saves a checkout the user was asked about, unless the shift changed while the question was open. */
    fun finish(done: DayRecord): Boolean {
        val shift = Schedule.openShift(LocalDateTime.now(), ::get)
        if (shift?.date != done.date || shift.checkIn != done.checkIn) return false
        save(done)
        return true
    }

    /** Marks a day off, or clears it. Never touches a day that already has a check-in. */
    fun setDayOff(date: LocalDate, off: Boolean) {
        val existing = get(date)
        if (existing?.checkIn != null) return
        save(DayRecord(date, null, null, dayOff = off))
    }

    fun delete(date: LocalDate) = prefs.edit { remove(date.toString()) }

    private fun parse(date: LocalDate, value: String) = decodeRecord(date, value)
}

/** "checkIn|checkOut|mark|left~back,left~": older versions read the first three and ignore the rest. */
internal fun encodeRecord(record: DayRecord): String {
    val mark = if (record.dayOff) "off" else if (record.earlyPermission) "early" else ""
    val away = record.away.joinToString(",") { "${it.left}~${it.back ?: ""}" }
    return "${record.checkIn ?: ""}|${record.checkOut ?: ""}|$mark" + if (away.isEmpty()) "" else "|$away"
}

internal fun decodeRecord(date: LocalDate, value: String): DayRecord {
    val parts = value.split('|')
    fun time(text: String?) = text?.takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse)
    val mark = parts.getOrNull(2)
    val away = parts.getOrNull(3).orEmpty().split(',').filter { it.isNotEmpty() }.map {
        Away(LocalDateTime.parse(it.substringBefore('~')), time(it.substringAfter('~')))
    }
    return DayRecord(date, time(parts.getOrNull(0)), time(parts.getOrNull(1)), mark == "off", mark == "early", away)
}
