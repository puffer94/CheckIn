package com.example.check_in

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.check_in.ui.theme.CheckinTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

/** The ringing screen. It opens over the lock screen, and over CheckIn when that is open. */
class AlarmActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_ANSWER = "answer"

        /** True while this screen is in front, when a banner would only repeat it. */
        var visible = false
            private set

        /** Opens the alarm screen or, with [answer], does what that button says without showing it. */
        fun intent(context: Context, answer: Answer? = null): Intent =
            Intent(context, AlarmActivity::class.java)
                .setAction(answer?.name) // so the two kinds of pending intents stay apart
                .putExtra(EXTRA_ANSWER, answer?.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private fun answerIn(intent: Intent) =
            intent.getStringExtra(EXTRA_ANSWER)?.let { name -> Answer.entries.firstOrNull { it.name == name } }
    }

    /** Stopped to open the app: wait for the unlock instead of closing. */
    private var opening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Also in the manifest, which some phones need to open it while locked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear)) // white icons on the colour
        if (savedInstanceState == null) answerIn(intent)?.let(::answer)
        if (isFinishing) return
        setContent {
            val alarm = AlarmService.current
            LaunchedEffect(alarm) { if (alarm == null && !opening) finish() }
            BackHandler {} // like an alarm clock: only the buttons stop it
            if (alarm != null) CheckinTheme { AlarmScreen(alarm, onStop = AlarmService::stop, onAnswer = ::answer) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        answerIn(intent)?.let(::answer)
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    /** Opens CheckIn, after unlocking, and lets it do what the button says. */
    private fun answer(answer: Answer) {
        opening = true
        AlarmService.stop()
        fun open() {
            MainActivity.answer = answer
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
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

// The alarm screen is always dark, like the phone's own alarm: calm, and not blinding in a dark room.
private val NIGHT = Color(0xFF0E1024)
private val GLOW = Color(0xFF4A5BD0)
private val INK = Color(0xFFECEDFF)
private val SOFT_INK = Color(0xFFB9BDE2)
private val STOP = Color(0xFFDDE1FF)
private val ON_STOP = Color(0xFF1A1F4D)
private val SECOND = Color(0xFF2B3063)

/** A quiet dark page in the app's indigo: what to do, the time, and one or two large buttons. */
@Composable
internal fun AlarmScreen(alarm: AlarmText, onStop: () -> Unit, onAnswer: (Answer) -> Unit) {
    CompositionLocalProvider(LocalContentColor provides INK) {
        BoxWithConstraints(Modifier.fillMaxSize().background(NIGHT)) {
            val wide = maxWidth > maxHeight
            Halo(wide)
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Message(alarm, Modifier.weight(1f).fillMaxHeight())
                        Buttons(alarm, onStop, onAnswer, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Message(alarm, Modifier.weight(1f).fillMaxWidth())
                        Buttons(alarm, onStop, onAnswer, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** A soft glow behind the clock, with thin rings moving slowly outwards. */
@Composable
private fun Halo(wide: Boolean) {
    val pulse by rememberInfiniteTransition(label = "halo").animateFloat(
        0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "pulse",
    )
    Canvas(Modifier.fillMaxSize()) {
        val center = Offset(size.width * (if (wide) 0.27f else 0.5f), size.height * (if (wide) 0.45f else 0.34f))
        val reach = size.minDimension * 0.85f
        drawCircle(Brush.radialGradient(listOf(GLOW.copy(alpha = 0.55f), Color.Transparent), center, reach), reach, center)
        for (start in listOf(0f, 1 / 3f, 2 / 3f)) {
            val p = (pulse + start) % 1f
            drawCircle(INK.copy(alpha = (1 - p) * 0.16f), reach * (0.45f + p * 0.5f), center, style = Stroke(1.5.dp.toPx()))
        }
    }
}

@Composable
private fun Message(alarm: AlarmText, modifier: Modifier) {
    val time by produceState(LocalTime.now()) {
        while (true) {
            delay(1000)
            value = LocalTime.now()
        }
    }
    // "9:45 AM" as large digits with a small AM; "09:45" stays as it is.
    val written = formatTimeOfDay(time)
    val digits = Regex("\\d+\\D\\d+").find(written)?.value ?: written
    val half = written.replace(digits, "").trim()
    BoxWithConstraints(modifier) {
        // Sized to the screen, not the text setting: always as large as fits on one line.
        val clock = with(LocalDensity.current) { min(maxWidth / 3.4f, 112.dp).toSp() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(alarm.title, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Row {
                Text(
                    digits, Modifier.alignByBaseline(), fontSize = clock, lineHeight = clock * 1.15f,
                    fontWeight = FontWeight.Normal, letterSpacing = (-0.03).em, maxLines = 1,
                )
                if (half.isNotEmpty()) Text(
                    half, Modifier.alignByBaseline().padding(start = 8.dp), fontSize = clock * 0.22f,
                    color = SOFT_INK, fontWeight = FontWeight.Medium, maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            // The only sign of urgency: a small dot in the colour the app uses for it
            Surface(shape = CircleShape, color = INK.copy(alpha = 0.1f), contentColor = INK) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).background(alarm.accent, CircleShape))
                    Text(alarm.text, fontSize = 17.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                }
            }
            if (alarm.note != null) {
                Spacer(Modifier.height(12.dp))
                Text(alarm.note, fontSize = 15.sp, lineHeight = 20.sp, color = SOFT_INK, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Stop is always there, in the same place: the brighter one and the lowest, within reach of a thumb. */
@Composable
private fun Buttons(alarm: AlarmText, onStop: () -> Unit, onAnswer: (Answer) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (alarm.answer != null) Button(
            onClick = { onAnswer(alarm.answer) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = SECOND, contentColor = INK),
        ) {
            Icon(painterResource(alarm.answer.icon), contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(alarm.answer.label, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
        Button(
            onClick = onStop,
            modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = STOP, contentColor = ON_STOP),
        ) {
            Text("Stop", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
