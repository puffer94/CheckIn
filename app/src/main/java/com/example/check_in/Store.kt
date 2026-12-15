package com.example.check_in

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.LocalDateTime

/** Check-in/out records, one SharedPreferences entry per day: "2026-12-15" -> "checkIn|checkOut|off". */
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
            val off = if (record.dayOff) "off" else ""
            putString(record.date.toString(), "${record.checkIn ?: ""}|${record.checkOut ?: ""}|$off")
        }
    }

    /** Marks a day off, or clears it. Never touches a day that already has a check-in. */
    fun setDayOff(date: LocalDate, off: Boolean) {
        val existing = get(date)
        if (existing?.checkIn != null) return
        save(DayRecord(date, null, null, dayOff = off))
    }

    fun delete(date: LocalDate) = prefs.edit { remove(date.toString()) }

    private fun parse(date: LocalDate, value: String): DayRecord {
        val parts = value.split('|')
        fun at(i: Int) = parts.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse)
        return DayRecord(date, at(0), at(1), dayOff = parts.getOrNull(2) == "off")
    }
}
