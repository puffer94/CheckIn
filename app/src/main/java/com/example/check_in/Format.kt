package com.example.check_in

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TIME = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d MMM")
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM")

fun formatTime(at: LocalDateTime): String = at.format(TIME)
fun formatTimeOfDay(at: LocalTime): String = at.format(TIME)
fun formatDay(at: LocalDateTime): String = at.format(DAY)
fun formatShortDay(at: LocalDateTime): String = at.format(SHORT_DAY)
fun formatDayMonth(at: LocalDateTime): String = at.format(DAY_MONTH)

/** 1:05:09, ignoring sign. */
fun formatCountdown(d: Duration): String {
    val s = d.abs().seconds
    return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}

/** 9h 36m */
fun formatHours(d: Duration): String = "${d.toHours()}h ${d.toMinutes() % 60}m"
