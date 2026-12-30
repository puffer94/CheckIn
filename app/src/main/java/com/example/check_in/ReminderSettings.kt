package com.example.check_in

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * A reminder on the Reminders screen: its time, whether it's switched on, and whether it rings
 * like the phone's alarm clock (see [AlarmService]) or shows as a normal notification.
 */
data class Toggle<T>(val value: T, val on: Boolean, val alarm: Boolean)

/** "07:00=1=0;09:00=1=1": value, on, and rings like an alarm. Up to v1.2 the last part was missing. */
internal fun <T> encodeToggles(list: List<Toggle<T>>): String =
    list.joinToString(";") { "${it.value}=${if (it.on) 1 else 0}=${if (it.alarm) 1 else 0}" }

internal fun <T> decodeToggles(raw: String, parse: (String) -> T, alarmByDefault: (T) -> Boolean): List<Toggle<T>> =
    raw.split(';').filter { it.isNotBlank() }.map {
        val parts = it.split('=')
        val value = parse(parts[0])
        Toggle(value, on = parts[1] == "1", alarm = parts.getOrNull(2)?.let { a -> a == "1" } ?: alarmByDefault(value))
    }

/** Whether the reminder that went off at [at] is set to ring like an alarm. */
internal fun ringsLikeAlarm(
    phase: Phase,
    at: LocalDateTime,
    checkIn: List<Toggle<LocalTime>>,
    checkOut: List<Toggle<Int>>,
): Boolean = when (phase) {
    is Phase.AwaitingCheckIn -> checkIn.firstOrNull { it.on && it.value == at.toLocalTime() }?.alarm ?: true
    is Phase.CheckOutDue ->
        checkOut.firstOrNull { it.on && phase.due.plusMinutes(it.value.toLong()) == at }?.alarm ?: true
    else -> false
}

/**
 * The reminders the user picked, in SharedPreferences. Nothing saved means the defaults,
 * so "Reset to default" just removes what was saved. See [encodeToggles] for the format.
 *   checkIn  = "07:00=1;08:00=0;…"   (time of day = on/off)
 *   checkOut = "-30=1;0=1;5=0;…"     (minutes around the checkout time = on/off)
 */
class ReminderSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val tips = context.applicationContext.getSharedPreferences("tips", Context.MODE_PRIVATE)

    /** The alarm sound picked in Android's sound picker, or null for the phone's default alarm sound. */
    var alarmSound: Uri?
        get() = prefs.getString(KEY_SOUND, null)?.let(Uri::parse)
        set(value) = prefs.edit { if (value == null) remove(KEY_SOUND) else putString(KEY_SOUND, value.toString()) }

    /** Whether any reminder that is on rings like an alarm, so its phone settings matter. */
    fun anyAlarm(): Boolean = checkIn().any { it.on && it.alarm } || checkOut().any { it.on && it.alarm }

    fun checkIn(): List<Toggle<LocalTime>> =
        read(KEY_IN, LocalTime::parse, Schedule::alarmByDefault)
            ?: Schedule.CHECK_IN_REMINDERS.map { Toggle(it, true, Schedule.alarmByDefault(it)) }

    fun checkOut(): List<Toggle<Int>> =
        read(KEY_OUT, String::toInt, Schedule::alarmByDefault)
            ?: Schedule.CHECK_OUT_REMINDERS.map { it.toMinutes().toInt() }.map { Toggle(it, true, Schedule.alarmByDefault(it)) }

    fun saveCheckIn(list: List<Toggle<LocalTime>>) = write(KEY_IN, list.sortedBy { it.value })

    fun saveCheckOut(list: List<Toggle<Int>>) = write(KEY_OUT, list.sortedBy { it.value })

    fun reset() = prefs.edit { remove(KEY_IN); remove(KEY_OUT) }

    /** Something shown once: advice the user turned down, or the welcome. It doesn't come back on this phone. */
    fun isHidden(name: String): Boolean = tips.getBoolean(name, false)
    fun hide(name: String) = tips.edit { putBoolean(name, true) }

    /** The switched-on reminders, as the schedule uses them. */
    fun times(): ReminderTimes = ReminderTimes(
        checkIn = checkIn().filter { it.on }.map { it.value }.sorted(),
        checkOut = checkOut().filter { it.on }.map { Duration.ofMinutes(it.value.toLong()) }.sorted(),
    )

    private fun <T> read(key: String, parse: (String) -> T, alarmByDefault: (T) -> Boolean): List<Toggle<T>>? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { decodeToggles(raw, parse, alarmByDefault) }.getOrNull()
    }

    private fun <T> write(key: String, list: List<Toggle<T>>) = prefs.edit {
        putString(key, encodeToggles(list))
    }

    private companion object {
        const val KEY_SOUND = "alarmSound"
        const val KEY_IN = "checkIn"
        const val KEY_OUT = "checkOut"
    }
}
