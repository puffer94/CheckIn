package com.example.check_in

import android.content.Context
import androidx.core.content.edit
import java.time.Duration
import java.time.LocalTime

/** A reminder on the Reminders screen: its time and whether it's switched on. */
data class Toggle<T>(val value: T, val on: Boolean)

/**
 * The reminders the user picked, in SharedPreferences. Nothing saved means the defaults,
 * so "Reset to default" just removes what was saved.
 *   checkIn  = "07:00=1;08:00=0;…"   (time of day = on/off)
 *   checkOut = "-30=1;0=1;5=0;…"     (minutes around the checkout time = on/off)
 */
class ReminderSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun checkIn(): List<Toggle<LocalTime>> =
        read(KEY_IN, LocalTime::parse) ?: Schedule.CHECK_IN_REMINDERS.map { Toggle(it, true) }

    fun checkOut(): List<Toggle<Int>> =
        read(KEY_OUT, String::toInt) ?: Schedule.CHECK_OUT_REMINDERS.map { Toggle(it.toMinutes().toInt(), true) }

    fun saveCheckIn(list: List<Toggle<LocalTime>>) = write(KEY_IN, list.sortedBy { it.value })

    fun saveCheckOut(list: List<Toggle<Int>>) = write(KEY_OUT, list.sortedBy { it.value })

    fun reset() = prefs.edit { remove(KEY_IN); remove(KEY_OUT) }

    /** The switched-on reminders, as the schedule uses them. */
    fun times(): ReminderTimes = ReminderTimes(
        checkIn = checkIn().filter { it.on }.map { it.value }.sorted(),
        checkOut = checkOut().filter { it.on }.map { Duration.ofMinutes(it.value.toLong()) }.sorted(),
    )

    private fun <T> read(key: String, parse: (String) -> T): List<Toggle<T>>? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            raw.split(';').filter { it.isNotBlank() }.map {
                val (value, on) = it.split('=')
                Toggle(parse(value), on == "1")
            }
        }.getOrNull()
    }

    private fun <T> write(key: String, list: List<Toggle<T>>) = prefs.edit {
        putString(key, list.joinToString(";") { "${it.value}=${if (it.on) 1 else 0}" })
    }

    private companion object {
        const val KEY_IN = "checkIn"
        const val KEY_OUT = "checkOut"
    }
}
