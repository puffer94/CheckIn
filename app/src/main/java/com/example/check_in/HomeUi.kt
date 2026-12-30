package com.example.check_in

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.check_in.ui.theme.Status
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// ---------------------------------------------------------------- header

@Composable
internal fun HomeHeader(now: LocalDateTime, onOpenReminders: () -> Unit, onOpenInfo: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                formatDay(now),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(greeting(now.toLocalTime()), style = MaterialTheme.typography.headlineMedium)
        }
        FilledTonalIconButton(onClick = onOpenReminders) {
            Icon(painterResource(R.drawable.ic_reminders), contentDescription = "Reminder times")
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalIconButton(onClick = onOpenInfo) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = "Schedule information")
        }
    }
}

private fun greeting(time: LocalTime) = when {
    time.hour < 12 -> "Good morning"
    time.hour < 18 -> "Good afternoon"
    else -> "Good evening"
}

// ---------------------------------------------------------------- hero card

/** What the big card shows for the current phase. */
private class Hero(
    val pill: String,
    val color: Color,
    val progress: Float,
    /** Countdown or hours in the ring; null shows [icon] instead. */
    val big: String?,
    val caption: String,
    val late: Boolean = false,
    @DrawableRes val icon: Int = R.drawable.ic_schedule,
)

private fun fraction(from: LocalDateTime, to: LocalDateTime, now: LocalDateTime): Float {
    val total = Duration.between(from, to).seconds.toFloat()
    if (total <= 0f) return 1f
    return (Duration.between(from, now).seconds / total).coerceIn(0f, 1f)
}

@Composable
private fun heroFor(phase: Phase, now: LocalDateTime): Hero {
    val s = Status.colors
    return when (phase) {
        Phase.Off -> Hero("Weekend", s.neutral, 0f, null, "No reminders on weekends", icon = R.drawable.ic_schedule)
        Phase.DayOff -> Hero("Day off", s.neutral, 0f, null, "No reminders today", icon = R.drawable.ic_day_off)
        is Phase.BeforeWindow -> {
            val day = phase.opensAt.toLocalDate()
            val allowedAt = Schedule.earliestCheckIn(day)
            if (now < allowedAt) {
                Hero("Before check-in", s.calm, 0f, formatCountdown(Duration.between(now, allowedAt)), "until check-in opens")
            } else {
                val closes = day.atTime(Schedule.WINDOW_END)
                Hero("Check-in open", s.calm, 0f, formatCountdown(Duration.between(now, closes)), "left to check in")
            }
        }
        is Phase.AwaitingCheckIn -> {
            val day = phase.deadline.toLocalDate()
            val start = day.atTime(Schedule.WINDOW_START)
            if (now >= phase.deadline) {
                Hero("Check-in closed", s.late, 1f, "+" + formatCountdown(Duration.between(phase.deadline, now)), "since check-in closed", late = true)
            } else {
                val color = when {
                    now.toLocalTime() >= LocalTime.of(9, 45) -> s.late
                    now.toLocalTime() >= LocalTime.of(9, 0) -> s.soon
                    else -> s.calm
                }
                Hero("Check-in open", color, fraction(start, phase.deadline, now), formatCountdown(Duration.between(now, phase.deadline)), "left to check in")
            }
        }
        is Phase.Working, is Phase.CheckOutDue -> {
            val checkIn = if (phase is Phase.Working) phase.checkIn else (phase as Phase.CheckOutDue).checkIn
            val due = Schedule.dueTime(checkIn)
            val latest = Schedule.latestCheckOut(checkIn)
            val start = Schedule.shiftStart(checkIn)
            when {
                now >= latest -> Hero("Past checkout", s.late, 1f, "+" + formatCountdown(Duration.between(latest, now)), "past the latest checkout", late = true)
                now >= due -> Hero("Time to check out", s.late, 1f, formatCountdown(Duration.between(now, latest)), "to the latest checkout")
                phase is Phase.CheckOutDue -> Hero("Checkout soon", s.soon, fraction(start, due, now), formatCountdown(Duration.between(now, due)), "left in your shift")
                else -> Hero("On shift", s.work, fraction(start, due, now), formatCountdown(Duration.between(now, due)), "left in your shift")
            }
        }
        is Phase.Done -> Hero(
            "Done for today", s.work, 1f,
            formatHours(Duration.between(phase.checkIn, phase.checkOut)), "worked today",
        )
    }
}

/** The big card at the top: status, a progress ring with the countdown, key times and actions. */
@Composable
internal fun HeroCard(
    phase: Phase,
    away: List<Away>,
    now: LocalDateTime,
    next: LocalDateTime?,
    onCheckIn: () -> Unit,
    onCheckInAt: () -> Unit,
    onCheckOut: () -> Unit,
    onCheckOutAt: () -> Unit,
    onEditCheckIn: (LocalDateTime) -> Unit,
    onUndoCheckIn: () -> Unit,
    onToggleAway: () -> Unit,
    onSkipToday: () -> Unit,
    onWorkToday: () -> Unit,
) {
    val hero = heroFor(phase, now)
    val isAway = away.lastOrNull()?.let { it.back == null } == true
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box(
            Modifier.background(
                Brush.verticalGradient(listOf(hero.color.copy(alpha = 0.16f), Color.Transparent)),
            ),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                StatusPill(if (isAway && phase is Phase.Working) "Away" else hero.pill, hero.color)

                ProgressRing(hero.progress, hero.color) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (hero.big != null) {
                            Text(
                                hero.big,
                                style = MaterialTheme.typography.displayMedium,
                                color = if (hero.late) hero.color else MaterialTheme.colorScheme.onSurface,
                            )
                        } else {
                            Icon(
                                painterResource(hero.icon), contentDescription = null,
                                tint = hero.color, modifier = Modifier.size(56.dp),
                            )
                        }
                        Text(
                            hero.caption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }

                Facts(phase, now, next, away)

                if (phase !is Phase.Done) Actions(
                    phase, now, hero.color, isAway,
                    onCheckIn, onCheckInAt, onCheckOut, onCheckOutAt,
                    onEditCheckIn, onUndoCheckIn, onToggleAway, onSkipToday, onWorkToday,
                )
            }
        }
    }
}

private fun awayText(away: Away) =
    if (away.back == null) "Left at ${formatTime(away.left)}"
    else "Away ${formatTime(away.left)} – ${formatTime(away.back)}"

/** Confirms [asked]'s checkout time: before the shift ends, or on a later day if it was forgotten. */
@Composable
internal fun CheckOutDialog(asked: DayRecord, onDismiss: () -> Unit, onConfirm: (DayRecord) -> Unit) {
    var permitted by remember(asked) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Check out at ${formatTime(asked.checkOut!!)}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (asked.leftEarly) {
                    Text("Your checkout time is ${formatTime(Schedule.dueTime(asked.checkIn!!))}.")
                    Row(
                        Modifier.fillMaxWidth().toggleable(permitted, role = Role.Checkbox) { permitted = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = permitted, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("I have permission to leave early")
                    }
                }
                if (asked.leftNextDay) Text(
                    "You didn't check out of your last shift, which ended at ${formatTime(Schedule.dueTime(asked.checkIn!!))}. " +
                        "To enter that time, tap Not yet, then Checked out at another time.",
                )
                Text("This ends your shift and can't be undone here. Use the reader at work separately.")
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(asked.copy(earlyPermission = asked.leftEarly && permitted)) }) { Text("Check out") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not yet") } },
    )
}

/** The row of times under the ring. */
@Composable
private fun Facts(phase: Phase, now: LocalDateTime, next: LocalDateTime?, away: List<Away>) {
    val facts: List<Pair<String, String>> = when (phase) {
        is Phase.BeforeWindow -> {
            val day = phase.opensAt.toLocalDate()
            listOf(
                "Opens" to formatTime(Schedule.earliestCheckIn(day)),
                "First reminder" to (next?.takeIf { it.toLocalDate() == day }?.let(::formatTime) ?: "—"),
                "Closes" to formatTime(day.atTime(Schedule.WINDOW_END)),
            )
        }
        is Phase.AwaitingCheckIn -> listOf(
            "Opened" to formatTime(phase.deadline.toLocalDate().atTime(Schedule.WINDOW_START)),
            "Closes" to formatTime(phase.deadline),
        )
        is Phase.Working, is Phase.CheckOutDue -> {
            val checkIn = if (phase is Phase.Working) phase.checkIn else (phase as Phase.CheckOutDue).checkIn
            listOf(
                "Checked in" to formatTime(checkIn),
                "Check out" to formatTime(Schedule.dueTime(checkIn)),
                "Latest" to formatTime(Schedule.latestCheckOut(checkIn)),
            )
        }
        is Phase.Done -> listOf(
            "Checked in" to formatTime(phase.checkIn),
            "Checked out" to formatTime(phase.checkOut),
        )
        Phase.Off, Phase.DayOff -> emptyList()
    }
    if (facts.isEmpty()) return
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp)) {
            // With large text a time that doesn't fit moves to the next line instead of breaking up.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                facts.forEach { (label, value) -> Fact(label, value, Modifier.weight(1f)) }
            }
            val checkIn = when (phase) {
                is Phase.Working -> phase.checkIn
                is Phase.CheckOutDue -> phase.checkIn
                else -> null
            }
            away.forEach {
                Text(
                    awayText(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            if (phase is Phase.Done && phase.earlyPermission) {
                Text(
                    "Left early with permission",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            if (checkIn != null && Schedule.shiftStart(checkIn) != checkIn) {
                Text(
                    "Shift counted from ${formatTime(Schedule.shiftStart(checkIn))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PrimaryAction(text: String, @DrawableRes icon: Int, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Status.colors.onStatus),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SecondaryAction(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Actions(
    phase: Phase,
    now: LocalDateTime,
    color: Color,
    isAway: Boolean,
    onCheckIn: () -> Unit,
    onCheckInAt: () -> Unit,
    onCheckOut: () -> Unit,
    onCheckOutAt: () -> Unit,
    onEditCheckIn: (LocalDateTime) -> Unit,
    onUndoCheckIn: () -> Unit,
    onToggleAway: () -> Unit,
    onSkipToday: () -> Unit,
    onWorkToday: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (phase) {
            Phase.Off -> SecondaryAction("Check in anyway", Modifier.fillMaxWidth(), R.drawable.ic_check_in, onCheckIn)
            Phase.DayOff -> SecondaryAction("I'm working today after all", Modifier.fillMaxWidth(), R.drawable.ic_check_in, onWorkToday)
            is Phase.BeforeWindow -> {
                val allowedAt = Schedule.earliestCheckIn(phase.opensAt.toLocalDate())
                val open = now >= allowedAt
                PrimaryAction(
                    if (open) "Check in now" else "Opens at ${formatTime(allowedAt)}",
                    R.drawable.ic_check_in, color, enabled = open, onClick = onCheckIn,
                )
                SecondaryAction("Not working today", Modifier.fillMaxWidth(), R.drawable.ic_day_off, onSkipToday)
            }
            is Phase.AwaitingCheckIn -> {
                PrimaryAction("Check in now", R.drawable.ic_check_in, color, onClick = onCheckIn)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryAction("Other time", Modifier.weight(1f), R.drawable.ic_schedule, onCheckInAt)
                    SecondaryAction("Day off", Modifier.weight(1f), R.drawable.ic_day_off, onSkipToday)
                }
            }
            is Phase.Working, is Phase.CheckOutDue -> {
                val checkIn = if (phase is Phase.Working) phase.checkIn else (phase as Phase.CheckOutDue).checkIn
                if (phase is Phase.CheckOutDue) {
                    PrimaryAction("Check out now", R.drawable.ic_check_out, color, onClick = onCheckOut)
                    SecondaryAction("Checked out at another time", Modifier.fillMaxWidth(), R.drawable.ic_schedule, onCheckOutAt)
                } else {
                    // A forgotten early checkout can be entered once the shift is nearly over.
                    SecondaryAction("Check out early", Modifier.fillMaxWidth(), R.drawable.ic_check_out, onCheckOut)
                }
                if (isAway) SecondaryAction("I'm back", Modifier.fillMaxWidth(), R.drawable.ic_check_in, onToggleAway)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { onEditCheckIn(checkIn) }) { Text("Change check-in") }
                    TextButton(onClick = onUndoCheckIn) { Text("Undo check-in") }
                    if (!isAway) TextButton(onClick = onToggleAway) { Text("Leave and return") }
                }
            }
            is Phase.Done -> Unit
        }
    }
}

// ---------------------------------------------------------------- next reminder

@Composable
internal fun NextReminderChip(next: LocalDateTime?, now: LocalDateTime) {
    val text = when {
        next == null -> "No reminders scheduled"
        next.toLocalDate() == now.toLocalDate() -> "Next reminder · Today, ${formatTime(next)}"
        next.toLocalDate() == now.toLocalDate().plusDays(1) -> "Next reminder · Tomorrow, ${formatTime(next)}"
        else -> "Next reminder · ${formatShortDay(next)}, ${formatTime(next)}"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_reminders), contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

// ---------------------------------------------------------------- warnings

/**
 * Without these there are no reminders at all, so they stay first on the screen until they're fixed.
 * If nothing is missing, there may be a [Tip] instead.
 */
@Composable
internal fun SetupCards(context: Context, resumeTick: Int, notifications: Boolean, battery: Boolean) {
    val exact = remember(resumeTick) { Reminders.canScheduleExact(context) }
    if (notifications && exact) return SetupTip(context, resumeTick, battery)

    SetupCard("CheckIn can't remind you yet", R.drawable.ic_warning, Status.colors.soon) {
        if (!notifications) {
            Problem("Its notifications are turned off, and those are the reminders.", "Turn on notifications") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
        if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Problem("It isn't allowed to set alarms, so reminders would come late.", "Allow alarms") {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                )
            }
        }
    }
}

/** Advice that helps on some phones. Reminders work without it, so "Not now" is respected for good. */
private enum class Tip(val title: String, val text: String, val action: String) {
    ALARM_OFF("The alarm is turned off", "In your phone's settings. Alarms come as normal notifications instead.", "Turn it on"),
    LOCK_SCREEN(
        "Show the alarm on your lock screen?",
        "Your phone blocks this for now. You would hear the alarm, but only see a small notification.",
        "Show it on the lock screen",
    ),
    VOLUME("Your alarm volume is at zero", "Alarms will only vibrate.", "Open sound settings"),
    BATTERY(
        "Does your phone put apps to sleep?",
        "Optional. Reminders normally come on time, but some phones stop apps to save battery. " +
            "Setting CheckIn to Unrestricted prevents that.",
        "Open battery settings",
    ),
}

@Composable
private fun SetupTip(context: Context, resumeTick: Int, battery: Boolean) {
    var turnedDown by rememberSaveable { mutableStateOf(false) } // don't follow up with the next one
    val tip = remember(resumeTick) {
        val settings = ReminderSettings(context)
        val alarm = settings.anyAlarm()
        val silent = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0
        val off = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(AlarmService.CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        Tip.entries.firstOrNull {
            !settings.isHidden(it.name) && when (it) {
                Tip.ALARM_OFF -> alarm && off
                Tip.LOCK_SCREEN -> alarm && !AlarmService.canShowOverLockScreen(context)
                Tip.VOLUME -> alarm && silent
                Tip.BATTERY -> !battery
            }
        }
    }
    if (tip == null || turnedDown) return
    SetupCard(tip.title, R.drawable.ic_info, Status.colors.calm) {
        Text(tip.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                when (tip) {
                    Tip.ALARM_OFF -> context.startActivity(
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, AlarmService.CHANNEL),
                    )
                    Tip.LOCK_SCREEN -> AlarmService.openLockScreenSetting(context)
                    Tip.VOLUME -> context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                    Tip.BATTERY -> context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }) { Text(tip.action) }
            TextButton(onClick = { ReminderSettings(context).hide(tip.name); turnedDown = true }) { Text("Not now") }
        }
    }
}

@Composable
private fun SetupCard(title: String, @DrawableRes icon: Int, color: Color, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon, color)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun Problem(text: String, action: String, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = onClick) { Text(action) }
}

// ---------------------------------------------------------------- days off

/** Upcoming days off, consecutive workdays shown as one range (a vacation is one line). */
@Composable
internal fun DaysOffCard(
    records: List<DayRecord>,
    today: LocalDate,
    onAdd: () -> Unit,
    onRemove: (List<LocalDate>) -> Unit,
) {
    val upcoming = records.filter { it.isSkipped && it.date >= today }.map { it.date }.sorted()
    val ranges = mutableListOf<MutableList<LocalDate>>()
    upcoming.forEach { d ->
        val last = ranges.lastOrNull()?.last()
        if (last != null && nextWorkday(last) == d) ranges.last().add(d) else ranges.add(mutableListOf(d))
    }
    SectionCard(
        "Days off", R.drawable.ic_day_off,
        subtitle = if (ranges.isEmpty()) "Vacation or a permit? No reminders on those days." else null,
    ) {
        ranges.forEach { days ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val first = formatShortDay(days.first().atStartOfDay())
                        Text(
                            if (days.size == 1) first else "$first – ${formatShortDay(days.last().atStartOfDay())}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            if (days.size == 1) "1 workday" else "${days.size} workdays",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onRemove(days) }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove these days off")
                    }
                }
            }
        }
        FilledTonalButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add days off")
        }
    }
}

internal fun nextWorkday(date: LocalDate): LocalDate =
    generateSequence(date.plusDays(1)) { it.plusDays(1) }.first(Schedule::isWorkday)

// ---------------------------------------------------------------- history

@Composable
internal fun HistoryCard(records: List<DayRecord>, onShift: LocalDate?, onAddCheckOut: (DayRecord) -> Unit) {
    val shown = minOf(records.size, 14)
    SectionCard("History", R.drawable.ic_history, subtitle = if (shown == 1) "Last day" else "Last $shown days") {
        records.take(14).forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()),
                        style = MaterialTheme.typography.bodyLarge)
                    Text(
                        formatDayMonth(r.date.atStartOfDay()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (r.isSkipped) {
                    Tag("Day off", Status.colors.neutral)
                } else {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${r.checkIn?.let(::formatTime) ?: "—"} → ${r.checkOut?.let(::formatTime) ?: "—"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (r.checkIn != null && r.checkOut != null) {
                            Tag(formatHours(Duration.between(r.checkIn, r.checkOut)), Status.colors.work)
                        } else if (r.date == onShift) {
                            Tag("On shift", Status.colors.work)
                        } else if (r.checkIn != null) {
                            // Forgotten: it can still be entered, whenever the user notices
                            TextButton(onClick = { onAddCheckOut(r) }) { Text("Add checkout") }
                        }
                    }
                }
            }
            // Below the row, so long notes don't squeeze the day's name.
            val notes = r.away.map(::awayText) + if (r.earlyPermission) listOf("Early, with permission") else emptyList()
            if (notes.isNotEmpty()) Text(
                notes.joinToString("\n"),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f), modifier = Modifier.padding(top = 2.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }
}
