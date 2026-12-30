package com.example.check_in

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.check_in.ui.theme.LightStatus

/** What a reminder's button does, once CheckIn is open. Every reminder that can be answered has it. */
enum class Answer(val label: String, @param:DrawableRes val icon: Int) {
    CHECK_IN("Check in now", R.drawable.ic_check_in),
    CHECK_OUT("Check out now", R.drawable.ic_check_out);

    /** For a notification's button. */
    fun pending(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 20 + ordinal, AlarmActivity.intent(context, this),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/**
 * What the alarm says while it rings. [accent] is only a small dot on the alarm screen.
 * Without an [answer] there is nothing to do yet, so it only offers Stop.
 */
data class AlarmText(
    val title: String,
    val text: String,
    val accent: Color,
    val answer: Answer? = null,
    val note: String? = null,
)

/**
 * Rings a reminder like the phone's alarm clock: the alarm sound at alarm volume, which vibrate
 * and silent mode don't mute, with vibration, over the lock screen, until it is stopped.
 *
 * It is a foreground service because Android only lets an app keep playing sound in the
 * background from one. Its notification stands in for the countdown meanwhile.
 */
class AlarmService : Service() {
    companion object {
        const val CHANNEL = "alarm"
        private const val ID = 3
        private const val TAG = "AlarmService"

        /** Stops by itself after this, so a phone left on a desk doesn't disturb everyone. */
        const val MAX_RING_MS = 60_000L
        private val VIBRATION = longArrayOf(0, 600, 600)

        /** The alarm that is ringing or about to, or null. The alarm screen closes when it clears. */
        var current by mutableStateOf<AlarmText?>(null)
            private set
        private var service: AlarmService? = null

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shown while a reminder rings like an alarm, with the Stop button"
                    // The service makes the sound and vibration, so they last until stopped.
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }

        /**
         * Whether an alarm could ring with a way to stop it. Without exact alarms Android refuses
         * to start the service, and without the notification there would be no Stop button.
         */
        fun canRing(context: Context): Boolean {
            createChannel(context)
            return Reminders.canScheduleExact(context) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                context.getSystemService(NotificationManager::class.java)
                    .getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        /** Returns false if it can't ring, so the caller can fall back to a normal notification. */
        fun start(context: Context, text: AlarmText): Boolean {
            if (!canRing(context)) return false
            val before = current
            current = text
            return try {
                ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java))
                Notifications.hide(context) // one notification at a time
                true
            } catch (e: IllegalStateException) { // Android refused a start from the background
                Log.w(TAG, "Could not start the alarm", e)
                current = before
                false
            }
        }

        /**
         * Clearing [current] also covers a service that was asked for but hasn't started yet:
         * stopping that one directly would crash the app.
         */
        fun stop() {
            current = null
            service?.stopSelf()
        }

        /**
         * Whether the alarm screen may open by itself while the phone is locked. Android 14 and newer
         * can refuse this, and then the user only hears the alarm.
         */
        fun canShowOverLockScreen(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

        /** Opens the phone's setting for [canShowOverLockScreen]. */
        fun openLockScreenSetting(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")),
                )
            } catch (_: ActivityNotFoundException) { // no page of its own on this phone
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stop() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var listening = false
    private var ringing: AlarmText? = null

    /** Unlocked while ringing: show the banner again, in case the alarm screen could not open. */
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val alarm = current ?: return
            if (!AlarmActivity.visible && !MainActivity.visible) show(alarm)
        }
    }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                // A phone call, for example
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player?.pause()
                AudioManager.AUDIOFOCUS_GAIN -> player?.start()
            }
        }
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        service = this
        val alarm = current
        // Always go to the foreground first: Android crashes the app if a started service doesn't.
        show(alarm ?: AlarmText("CheckIn", "", Color.Black))
        ringing = alarm
        if (alarm == null) { // stopped before it got going
            stopSelf()
            return START_NOT_STICKY
        }
        // CheckIn is open: go straight to the alarm screen instead of a banner over it.
        if (MainActivity.visible) startActivity(AlarmActivity.intent(this))
        if (!listening) {
            listening = true
            // Exported because the lock screen, a separate app, sends this. No other app is allowed to.
            ContextCompat.registerReceiver(
                this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED,
            )
        }
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, MAX_RING_MS)
        wakeLock?.release()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CheckIn:alarm")
            .apply { setReferenceCounted(false); acquire(MAX_RING_MS + 5_000) }
        // During a call only vibrate, rather than ring into the user's ear.
        val inCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
        if (player == null && !inCall) {
            audio.requestAudioFocus(focus)
            player = play()
        }
        vibrate()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        if (listening) unregisterReceiver(unlocked)
        player?.release()
        player = null
        audio.abandonAudioFocusRequest(focus)
        getSystemService(Vibrator::class.java).cancel()
        wakeLock?.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (service === this) service = null
        if (current === ringing) current = null // ended by Android rather than by stop()
        Reminders.refresh(this, alert = false, afterAlarm = true) // brings back the countdown it stood in for
        super.onDestroy()
    }

    /** The sound the user picked, else the phone's alarm sound, or the next best one that can be played. */
    private fun play(): MediaPlayer? {
        val types = listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION)
        val sounds = listOfNotNull(ReminderSettings(this).alarmSound) + types.mapNotNull { RingtoneManager.getDefaultUri(it) }
        for (uri in sounds) {
            val candidate = MediaPlayer()
            try {
                candidate.setAudioAttributes(attributes)
                candidate.setDataSource(this, uri)
                candidate.isLooping = true
                candidate.prepare()
                candidate.start()
                return candidate
            } catch (e: Exception) {
                Log.w(TAG, "Could not play this alarm sound: ${e.javaClass.simpleName}")
                candidate.release()
            }
        }
        return null
    }

    private fun vibrate() {
        val vibrator = getSystemService(Vibrator::class.java)
        val effect = VibrationEffect.createWaveform(VIBRATION, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attributes)
        }
    }

    private fun show(alarm: AlarmText) = ServiceCompat.startForeground(
        this, ID, notification(alarm),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else 0,
    )

    private fun notification(alarm: AlarmText): android.app.Notification {
        createChannel(this)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val screen = PendingIntent.getActivity(this, ID, AlarmActivity.intent(this), flags)
        val stop = PendingIntent.getBroadcast(
            this, ID, Intent(this, AlarmReceiver::class.java).setAction(Reminders.ACTION_STOP_ALARM), flags,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminders)
            .setColor(LightStatus.calm.toArgb())
            .setContentTitle(alarm.title)
            .setContentText(alarm.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(alarm.text, alarm.note).joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            // Android 16+: opened up on the lock screen, so Stop shows even if the alarm screen can't
            .setRequestPromotedOngoing(true)
            .setShortCriticalText("Alarm")
            // No banner over the alarm screen, which also opens by itself when CheckIn is in front
            .setSilent(MainActivity.visible || AlarmActivity.visible)
            // Opens over the lock screen; while the phone is in use it shows as a banner instead.
            .setFullScreenIntent(screen, true)
            .setContentIntent(screen)
            .setDeleteIntent(stop) // Android 14+ lets it be swiped away
            .apply { if (alarm.answer != null) addAction(alarm.answer.icon, alarm.answer.label, alarm.answer.pending(this@AlarmService)) }
            .addAction(R.drawable.ic_close, "Stop", stop)
            .build()
    }
}
