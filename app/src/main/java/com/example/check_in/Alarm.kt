package com.example.check_in

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.check_in.ui.theme.CheckinTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

/** What the alarm says while it rings. */
data class AlarmText(val title: String, val text: String)

/**
 * Rings a reminder like the phone's alarm clock: the alarm sound at alarm volume, which vibrate
 * and silent mode don't mute, with vibration, over the lock screen, until it is stopped.
 *
 * It is a foreground service because Android only lets an app keep playing sound in the
 * background from one. The countdown notification stays separate and silent meanwhile.
 */
class AlarmService : Service() {
    companion object {
        const val CHANNEL = "alarm"
        private const val ID = 3
        private const val TAG = "AlarmService"

        /** Stops by itself after this, so a phone left on a desk doesn't disturb everyone. */
        const val MAX_RING_MS = 60_000L
        private val VIBRATION = longArrayOf(0, 600, 600)

        /** How long the alarm screen may take to show after an alarm turns the screen on. */
        private const val WAKE_MS = 5_000L
        private var wakingUntil = 0L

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
            val screenOn = context.getSystemService(PowerManager::class.java).isInteractive
            wakingUntil = if (screenOn) 0 else SystemClock.elapsedRealtime() + WAKE_MS
            return try {
                ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java))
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
         * CheckIn came to the front, which answers the alarm. But if the phone isn't locked, an alarm that
         * turns the screen on also brings CheckIn to the front for a moment, before the alarm screen covers
         * it. So that alarm only stops if CheckIn is [stillOpen] once the alarm screen had time to show.
         */
        fun appOpened(stillOpen: () -> Boolean) {
            val wait = wakingUntil - SystemClock.elapsedRealtime()
            if (current == null || wait <= 0) return stop()
            Handler(Looper.getMainLooper()).postDelayed({ if (stillOpen()) stop() }, wait)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stop() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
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
        val text = current
        // Always go to the foreground first: Android crashes the app if a started service doesn't.
        ServiceCompat.startForeground(
            this, ID, notification(text ?: AlarmText("CheckIn", "")),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            } else 0,
        )
        if (text == null) { // stopped before it got going
            stopSelf()
            return START_NOT_STICKY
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
        player?.release()
        player = null
        audio.abandonAudioFocusRequest(focus)
        getSystemService(Vibrator::class.java).cancel()
        wakeLock?.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (service === this) service = null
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
                Log.w(TAG, "Could not play $uri", e)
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

    private fun notification(text: AlarmText): android.app.Notification {
        createChannel(this)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val screen = PendingIntent.getActivity(
            this, ID, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags,
        )
        val open = PendingIntent.getActivity(
            this, 10 + ID,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val stop = PendingIntent.getBroadcast(
            this, ID, Intent(this, AlarmReceiver::class.java).setAction(Reminders.ACTION_STOP_ALARM), flags,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminders)
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            // Opens over the lock screen; while the phone is in use it shows as a banner instead.
            .setFullScreenIntent(screen, true)
            .setContentIntent(open)
            .setDeleteIntent(stop) // Android 14+ lets it be swiped away
            .addAction(R.drawable.ic_close, "Stop", stop)
            .build()
    }
}

/** The ringing screen, shown over the lock screen. */
class AlarmActivity : ComponentActivity() {
    /** Stopped to open the app: wait for the unlock instead of closing. */
    private var opening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        enableEdgeToEdge()
        setContent {
            val alarm = AlarmService.current
            LaunchedEffect(alarm) { if (alarm == null && !opening) finish() }
            BackHandler {} // like an alarm clock: only the buttons stop it
            if (alarm != null) CheckinTheme { AlarmScreen(alarm, onStop = AlarmService::stop, onOpen = ::openApp) }
        }
    }

    private fun openApp() {
        opening = true
        AlarmService.stop()
        fun open() {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return open()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = open()
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }
}

@Composable
internal fun AlarmScreen(alarm: AlarmText, onStop: () -> Unit, onOpen: () -> Unit) {
    val time by produceState(LocalTime.now()) {
        while (true) {
            delay(1000)
            value = LocalTime.now()
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                IconBadge(R.drawable.ic_reminders, MaterialTheme.colorScheme.primary, size = 72.dp)
                Spacer(Modifier.height(24.dp))
                Text(formatTimeOfDay(time), style = MaterialTheme.typography.displayLarge)
                Spacer(Modifier.height(16.dp))
                Text(alarm.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    alarm.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Button(onClick = onStop, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
                Text("Stop", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("Open CheckIn")
            }
        }
    }
}
