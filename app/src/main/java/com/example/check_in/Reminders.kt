package com.example.check_in

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.check_in.ui.theme.DarkStatus
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Keeps the notification and the next alarm in step with the stored records.
 * Only one alarm is ever pending: when it goes off, the next one is scheduled.
 */
object Reminders {
    const val ACTION_ALARM = "com.example.check_in.ALARM"
    const val ACTION_DISMISSED = "com.example.check_in.DISMISSED"
    const val ACTION_TICK = "com.example.check_in.TICK"
    const val ACTION_DAY_OFF = "com.example.check_in.DAY_OFF"
    const val ACTION_STOP_ALARM = "com.example.check_in.STOP_ALARM"
    const val ACTION_TEST_ALARM = "com.example.check_in.TEST_ALARM"
    const val EXTRA_DATE = "date"
    const val EXTRA_AT = "at"

    /**
     * @param alert true when a reminder time was reached: it rings like an alarm,
     *   or as a normal notification if the user chose that for it or Android doesn't allow alarms.
     * @param firedFor the reminder time the alarm was set for, so an alarm delivered a few
     *   milliseconds early still counts as that reminder.
     * @param afterAlarm an alarm just ended: the notification takes its place, without a sound.
     */
    fun refresh(context: Context, alert: Boolean, firedFor: LocalDateTime? = null, afterAlarm: Boolean = false) {
        val store = Store(context)
        val clock = LocalDateTime.now()
        if (store.get(clock.toLocalDate()) != null) ArrivalReceiver.clear(context)
        // Trust the alarm's own time only when it's a hair early. An alarm that is far ahead of
        // the clock (the clock was moved back) is stale: go by the clock and reschedule.
        val now = if (firedFor != null && firedFor > clock && firedFor <= clock.plusMinutes(1)) firedFor else clock
        val ring = alert && (firedFor == null || firedFor <= clock.plusMinutes(1))
        val settings = ReminderSettings(context)
        val times = settings.times()
        val phase = Schedule.phase(now, store::get, times)
        val next = Schedule.nextReminder(now, store::get, times)
        val alarm = Notifications.alarmText(phase, now, next)
        if (alarm == null) AlarmService.stop() // checked in or out, or a day off
        if (ring && alarm != null && ringsLikeAlarm(phase, firedFor ?: now, settings.checkIn(), settings.checkOut())) {
            AlarmService.start(context, alarm) // if it can't, the notification below rings instead
        }
        if (AlarmService.current == null) Notifications.show(context, phase, now, next, alert = ring, afterAlarm, times)
        schedule(context, next)
        scheduleTick(context, if (Notifications.isShown(phase)) now.plusMinutes(5) else null)
    }

    /**
     * Keeps the progress bar moving between reminders. Not a wake-up alarm: it waits for the
     * screen to come on, so it costs nothing while the phone sleeps in a pocket.
     */
    private fun scheduleTick(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 2,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) alarms.cancel(pending) else alarms.set(AlarmManager.RTC, toMillis(at), pending)
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun schedule(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM)
                .putExtra(EXTRA_AT, at?.let(::toMillis) ?: 0L),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) {
            alarms.cancel(pending)
            return
        }
        val millis = toMillis(at)
        if (canScheduleExact(context)) {
            // Alarm-clock alarms go off on time even in Doze, which the 5-minute gaps need.
            val show = PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    /** Rings a sample alarm at [at], the same way as a real reminder, so it can be tried locked. */
    fun scheduleTest(context: Context, at: LocalDateTime) {
        val pending = PendingIntent.getBroadcast(
            context, 3,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_TEST_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val show = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(toMillis(at), show), pending)
    }

    fun toMillis(at: LocalDateTime): Long = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun fromMillis(millis: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
}

/** Our own alarms and the "notification swiped away" signal. Not reachable by other apps. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminders.ACTION_ALARM -> {
                val at = intent.getLongExtra(Reminders.EXTRA_AT, 0L)
                Reminders.refresh(context, alert = true, firedFor = at.takeIf { it > 0 }?.let(Reminders::fromMillis))
            }
            // Swiped away: put it straight back, quietly. It only goes once the user registers.
            Reminders.ACTION_DISMISSED, Reminders.ACTION_TICK -> Reminders.refresh(context, alert = false)
            Reminders.ACTION_STOP_ALARM -> AlarmService.stop()
            Reminders.ACTION_TEST_ALARM ->
                AlarmService.start(context, AlarmText("Test alarm", "This is how your reminders will ring.", DarkStatus.calm))
            // "Not working today" on the check-in notification
            Reminders.ACTION_DAY_OFF -> {
                intent.getStringExtra(Reminders.EXTRA_DATE)?.let { date ->
                    Store(context).setDayOff(java.time.LocalDate.parse(date), true)
                }
                Reminders.refresh(context, alert = false)
            }
        }
    }
}

/** Reboots, app updates and clock changes wipe or shift alarms: set them again. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            restoreWorkplace(context)
        }
        Reminders.refresh(context, alert = false)
    }
}
