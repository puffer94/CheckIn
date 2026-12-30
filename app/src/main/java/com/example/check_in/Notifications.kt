package com.example.check_in

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.ProgressStyle
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * One countdown notification at a time: the check-in one while waiting for a check-in,
 * the checkout one from 30 minutes before checkout until the user checks out.
 * Both are ongoing, and come back if swiped away.
 *
 * On Android 16+ they are Live Updates: a segmented progress bar with a dot per reminder,
 * and a countdown chip in the status bar. Older Android shows a plain progress bar.
 */
object Notifications {
    private const val CHANNEL_ALERT = "reminders"
    private const val CHANNEL_QUIET = "status"
    private const val ID_CHECK_IN = 1
    private const val ID_CHECK_OUT = 2

    @ColorInt private const val CALM = 0xFF3F51B5.toInt() // indigo: plenty of time
    @ColorInt private const val WORK = 0xFF2E7D32.toInt() // green: shift under way
    @ColorInt private const val SOON = 0xFFF9A825.toInt() // amber: getting close
    @ColorInt private const val LATE = 0xFFC62828.toInt() // red: last minutes, or past it

    /** How the notification looks; built per phase, posted by [post]. */
    private class Look(
        val title: String,
        val text: String,
        val countdownTo: LocalDateTime,
        @ColorInt val color: Int,
        @DrawableRes val icon: Int,
        val chip: String,
        val progress: ProgressStyle,
        /** Offers a "Day off" button that skips this date's reminders. */
        val dayOffDate: LocalDate? = null,
    )

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Rings at each check-in and checkout reminder time"
                enableVibration(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_QUIET, "Pending check-in/out", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The countdown between reminders, without sound"
            },
        )
    }

    /** Whether one of the countdown notifications is up for this phase. */
    fun isShown(phase: Phase) = phase is Phase.AwaitingCheckIn || phase is Phase.CheckOutDue

    /** What an alarm for this phase says: the same words as its notification. */
    fun alarmText(
        context: Context,
        phase: Phase,
        now: LocalDateTime,
        next: LocalDateTime?,
        times: ReminderTimes,
    ): AlarmText? = when (phase) {
        is Phase.AwaitingCheckIn -> checkInLook(context, phase, now, next, times)
        is Phase.CheckOutDue -> checkOutLook(context, phase, now, next, times)
        else -> null
    }?.let { AlarmText(it.title, it.text) }

    fun show(
        context: Context,
        phase: Phase,
        now: LocalDateTime,
        next: LocalDateTime?,
        alert: Boolean,
        times: ReminderTimes,
    ) {
        val manager = NotificationManagerCompat.from(context)
        when (phase) {
            is Phase.AwaitingCheckIn -> {
                manager.cancel(ID_CHECK_OUT)
                post(context, ID_CHECK_IN, alert, checkInLook(context, phase, now, next, times))
            }
            is Phase.CheckOutDue -> {
                manager.cancel(ID_CHECK_IN)
                post(context, ID_CHECK_OUT, alert, checkOutLook(context, phase, now, next, times))
            }
            else -> {
                manager.cancel(ID_CHECK_IN)
                manager.cancel(ID_CHECK_OUT)
            }
        }
    }

    /** Bar across 7:00–10:00, indigo then amber from 9:00 and red from 9:45, a dot per reminder. */
    private fun checkInLook(
        context: Context,
        phase: Phase.AwaitingCheckIn,
        now: LocalDateTime,
        next: LocalDateTime?,
        times: ReminderTimes,
    ): Look {
        val day = phase.deadline.toLocalDate()
        val start = day.atTime(Schedule.WINDOW_START)
        fun pos(t: LocalTime) = minutes(start, day.atTime(t))
        val total = minutes(start, phase.deadline)
        val late = now >= phase.deadline

        val amberFrom = pos(LocalTime.of(9, 0))
        val redFrom = pos(LocalTime.of(9, 45))
        fun colorAt(p: Int) = when {
            p >= redFrom -> LATE
            p >= amberFrom -> SOON
            else -> CALM
        }
        val elapsed = minutes(start, now).coerceIn(0, total)
        val progress = ProgressStyle()
            .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_tracker_in))
            .setProgress(elapsed)
        if (late) {
            progress.addProgressSegment(ProgressStyle.Segment(total).setColor(LATE))
        } else {
            progress
                .addProgressSegment(ProgressStyle.Segment(amberFrom).setColor(CALM))
                .addProgressSegment(ProgressStyle.Segment(redFrom - amberFrom).setColor(SOON))
                .addProgressSegment(ProgressStyle.Segment(total - redFrom).setColor(LATE))
            times.checkIn.map(::pos).filter { it in 1 until total }.forEach {
                progress.addProgressPoint(ProgressStyle.Point(it).setColor(colorAt(it)))
            }
        }

        val closes = formatTime(phase.deadline)
        return Look(
            title = if (late) "You haven't checked in" else "Time to check in",
            text = when {
                late -> "Check-in closed at $closes. Tap to register your time."
                next != null && next < phase.deadline -> "Closes at $closes · next reminder ${formatTime(next)}"
                else -> "Closes at $closes · last reminder"
            },
            countdownTo = phase.deadline,
            color = if (late) LATE else colorAt(elapsed),
            icon = R.drawable.ic_check_in,
            chip = "Check in",
            progress = progress,
            dayOffDate = day,
        )
    }

    /**
     * Bar across the whole shift up to the latest checkout: green, amber from when the checkout
     * notification goes up (30 min before by default), red for the tolerance after the checkout
     * time. A dot per reminder.
     */
    private fun checkOutLook(
        context: Context,
        phase: Phase.CheckOutDue,
        now: LocalDateTime,
        next: LocalDateTime?,
        times: ReminderTimes,
    ): Look {
        val start = Schedule.shiftStart(phase.checkIn)
        val total = minutes(start, phase.latest)
        val dueAt = minutes(start, phase.due)
        val warnFrom = (dueAt - times.checkOutLead.toMinutes().toInt()).coerceAtLeast(0)
        val pastDue = now >= phase.due
        val pastLatest = now >= phase.latest
        val progress = ProgressStyle()
            .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_tracker_out))
            .setProgress(minutes(start, now).coerceIn(0, total))
        if (pastLatest) {
            progress.addProgressSegment(ProgressStyle.Segment(total).setColor(LATE))
        } else {
            // Segments must have a length, so skip any that are empty
            listOf(warnFrom to WORK, dueAt - warnFrom to SOON, total - dueAt to LATE)
                .filter { (length, _) -> length > 0 }
                .forEach { (length, color) -> progress.addProgressSegment(ProgressStyle.Segment(length).setColor(color)) }
            times.checkOut.map { dueAt + it.toMinutes().toInt() }
                .filter { it in 1 until total }
                .forEach { progress.addProgressPoint(ProgressStyle.Point(it).setColor(if (it < dueAt) SOON else LATE)) }
        }

        val due = formatTime(phase.due)
        val latest = formatTime(phase.latest)
        return Look(
            title = when {
                pastLatest -> "Past latest checkout"
                pastDue -> "Check out now"
                else -> "Check out at $due"
            },
            text = when {
                pastLatest -> "The latest checkout was $latest. Tap to register your checkout."
                pastDue -> "Latest checkout $latest. Tap to register."
                next != null && next <= phase.due -> "Latest $latest · next reminder ${formatTime(next)}"
                else -> "Latest checkout $latest"
            },
            // Counts down to the checkout time, then to the latest checkout.
            countdownTo = if (pastDue) phase.latest else phase.due,
            color = if (pastDue) LATE else SOON,
            icon = R.drawable.ic_check_out,
            chip = "Check out",
            progress = progress,
        )
    }

    private fun minutes(from: LocalDateTime, to: LocalDateTime) = Duration.between(from, to).toMinutes().toInt()

    private fun post(context: Context, id: Int, alert: Boolean, look: Look) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        createChannels(context) // cheap, and a no-op once they exist

        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val dismissed = PendingIntent.getBroadcast(
            context, id,
            Intent(context, AlarmReceiver::class.java).setAction(Reminders.ACTION_DISMISSED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // A quiet refresh (app opened, clock changed) keeps a reminder that already rang where it
        // is, at the top of the shade; only a re-post after a swipe or a reboot goes quiet.
        val showing = context.getSystemService(NotificationManager::class.java)
            .activeNotifications.firstOrNull { it.id == id }?.notification?.channelId
        val channel = if (alert) CHANNEL_ALERT else showing ?: CHANNEL_QUIET
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(look.icon)
            .setColor(look.color)
            .setContentTitle(look.title)
            .setContentText(look.text)
            .setStyle(look.progress)
            // Android 16+: status-bar chip and a pinned spot on the lock screen
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(look.chip)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (alert) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!alert)
            // Live countdown in the header; goes negative once the time has passed.
            .setWhen(Reminders.toMillis(look.countdownTo))
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(open)
            .setDeleteIntent(dismissed)
        look.dayOffDate?.let { date ->
            val skip = PendingIntent.getBroadcast(
                context, 10 + id,
                Intent(context, AlarmReceiver::class.java).setAction(Reminders.ACTION_DAY_OFF)
                    .putExtra(Reminders.EXTRA_DATE, date.toString()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(R.drawable.ic_day_off, "Not working today", skip)
        }
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }
}
