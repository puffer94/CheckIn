package com.example.check_in

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.check_in.ui.theme.CheckinTheme
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.LocalTime
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    /** Bumped on every resume so the screen re-reads records and permissions. */
    private var resumeTick by mutableIntStateOf(0)

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            Reminders.refresh(this, alert = false)
            resumeTick++
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsAllowed(this)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            CheckinTheme {
                var showingReminders by rememberSaveable { mutableStateOf(false) }
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    if (showingReminders) {
                        RemindersScreen(
                            onBack = { showingReminders = false; resumeTick++ },
                            modifier = Modifier.padding(padding),
                        )
                    } else {
                        CheckInScreen(
                            resumeTick,
                            onOpenReminders = { showingReminders = true },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Reminders.refresh(this, alert = false)
        resumeTick++
    }
}

private fun notificationsAllowed(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Registered times are whole minutes, so reminders land on the minute shown on screen. */
private fun thisMinute(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

internal fun pickTime(context: Context, initial: LocalTime, onPicked: (LocalTime) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(LocalTime.of(hour, minute)) },
        initial.hour, initial.minute, DateFormat.is24HourFormat(context),
    ).show()
}

@Composable
fun CheckInScreen(resumeTick: Int, onOpenReminders: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var version by remember { mutableIntStateOf(0) }
    val records = remember(resumeTick, version) { store.all() }
    val byDate = remember(records) { records.associateBy { it.date } }
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(1000)
        }
    }
    val times = remember(resumeTick) { ReminderSettings(context).times() }
    val phase = Schedule.phase(now, byDate::get, times)
    val next = Schedule.nextReminder(now, byDate::get, times)

    fun changed() {
        Reminders.refresh(context, alert = false)
        version++
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun checkInAt(at: LocalDateTime) {
        if (at > LocalDateTime.now().plusMinutes(1)) return toast("That time hasn't happened yet")
        if (!Schedule.canCheckInAt(at)) {
            return toast("Check-in opens at ${formatTime(Schedule.earliestCheckIn(at.toLocalDate()))}")
        }
        val existing = store.get(at.toLocalDate())
        if (existing?.checkOut != null && existing.checkOut <= at) {
            return toast("Check-in must be before your checkout")
        }
        store.save(DayRecord(at.toLocalDate(), at, existing?.checkOut))
        changed()
    }

    fun checkOutAt(at: LocalDateTime) {
        val shift = Schedule.openShift(LocalDateTime.now(), store::get) ?: return
        if (at <= shift.checkIn!!) return toast("Checkout must be after your check-in")
        if (at > LocalDateTime.now().plusMinutes(1)) return toast("That time hasn't happened yet")
        store.save(shift.copy(checkOut = at))
        changed()
    }

    /** Checkout picked as a time of day, on the shift's date or the next one if earlier. */
    fun pickCheckOut() {
        val shift = Schedule.openShift(LocalDateTime.now(), store::get) ?: return
        pickTime(context, LocalTime.now()) { t ->
            var at = shift.date.atTime(t)
            if (at <= shift.checkIn) at = at.plusDays(1)
            checkOutAt(at)
        }
    }

    fun pickCheckIn(initial: LocalTime = LocalTime.now()) =
        pickTime(context, initial) { checkInAt(LocalDateTime.now().toLocalDate().atTime(it)) }

    fun setDayOff(date: LocalDate, off: Boolean) {
        store.setDayOff(date, off)
        changed()
    }

    var pickingDaysOff by remember { mutableStateOf(false) }
    if (pickingDaysOff) {
        DaysOffPicker(
            onDismiss = { pickingDaysOff = false },
            onPicked = { start, end ->
                pickingDaysOff = false
                // Weekends have no reminders anyway; days already checked in are left alone.
                val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }
                    .filter { Schedule.isWorkday(it) && store.get(it)?.checkIn == null }.toList()
                days.forEach { store.setDayOff(it, true) }
                changed()
                toast(if (days.size == 1) "1 day off added" else "${days.size} days off added")
            },
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        var showingInfo by remember { mutableStateOf(false) }
        if (showingInfo) ScheduleInfoDialog(times, onDismiss = { showingInfo = false })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CheckIn", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(formatDay(now), style = MaterialTheme.typography.bodyLarge)
            }
            IconButton(onClick = onOpenReminders) {
                Icon(painterResource(R.drawable.ic_reminders), contentDescription = "Reminder times")
            }
            IconButton(onClick = { showingInfo = true }) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = "Schedule information")
            }
        }

        StatusCard(
            phase = phase,
            now = now,
            onCheckIn = { checkInAt(thisMinute()) },
            onCheckInAt = { pickCheckIn() },
            onCheckOut = { checkOutAt(thisMinute()) },
            onCheckOutAt = ::pickCheckOut,
            onEditCheckIn = { checkIn -> pickCheckIn(checkIn.toLocalTime()) },
            onUndoCheckIn = {
                Schedule.openShift(LocalDateTime.now(), store::get)?.let { store.delete(it.date); changed() }
            },
            onSkipToday = { setDayOff(LocalDate.now(), true) },
            onWorkToday = { setDayOff(LocalDate.now(), false) },
        )

        Text(
            if (next != null) "Next reminder: ${formatShortDay(next)} at ${formatTime(next)}"
            else "No reminders scheduled",
            style = MaterialTheme.typography.bodyMedium,
        )

        SetupWarnings(context, resumeTick)

        DaysOffCard(
            records = records,
            today = now.toLocalDate(),
            onAdd = { pickingDaysOff = true },
            onRemove = { dates -> dates.forEach { store.setDayOff(it, false) }; changed() },
        )

        val past = records.filter { it.date <= now.toLocalDate() && (it.checkIn != null || it.dayOff) }
        if (past.isNotEmpty()) HistoryCard(past)
    }
}

@Composable
private fun StatusCard(
    phase: Phase,
    now: LocalDateTime,
    onCheckIn: () -> Unit,
    onCheckInAt: () -> Unit,
    onCheckOut: () -> Unit,
    onCheckOutAt: () -> Unit,
    onEditCheckIn: (LocalDateTime) -> Unit,
    onUndoCheckIn: () -> Unit,
    onSkipToday: () -> Unit,
    onWorkToday: () -> Unit,
) {
    val urgent = phase is Phase.AwaitingCheckIn || phase is Phase.CheckOutDue
    Card(
        Modifier.fillMaxWidth(),
        colors = if (urgent) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (phase) {
                Phase.Off -> {
                    Heading("No work today")
                    Text("Reminders run Monday to Friday.")
                    TextButton(onClick = onCheckIn) { Text("Check in anyway") }
                }

                Phase.DayOff -> {
                    Heading("Day off")
                    Text("No check-in or checkout reminders today.")
                    TextButton(onClick = onWorkToday) { Text("I'm working today after all") }
                }

                is Phase.BeforeWindow -> {
                    val allowedAt = Schedule.earliestCheckIn(phase.opensAt.toLocalDate())
                    if (now < allowedAt) {
                        Heading("Check-in opens at ${formatTime(allowedAt)}")
                        Countdown(Duration.between(now, allowedAt))
                        Text("Reminders start at ${formatTime(phase.opensAt)}")
                        OutlinedButton(onClick = {}, Modifier.fillMaxWidth(), enabled = false) {
                            Text("Check in early")
                        }
                    } else {
                        Heading("Check-in is open")
                        Countdown(Duration.between(now, phase.opensAt.toLocalDate().atTime(Schedule.WINDOW_END)))
                        Text("Reminders start at ${formatTime(phase.opensAt)}")
                        Button(onClick = onCheckIn, Modifier.fillMaxWidth()) { Text("Check in now") }
                    }
                    TextButton(onClick = onSkipToday) { Text("Not working today") }
                }

                is Phase.AwaitingCheckIn -> {
                    val left = Duration.between(now, phase.deadline)
                    if (!left.isNegative) {
                        Heading("Time left to check in")
                        Countdown(left)
                        Text("Check-in closes at ${formatTime(phase.deadline)}")
                    } else {
                        Heading("Check-in window closed")
                        Countdown(left, late = true)
                        Text("Closed at ${formatTime(phase.deadline)}. You can still register your time.")
                    }
                    Button(onClick = onCheckIn, Modifier.fillMaxWidth()) { Text("Check in now") }
                    OutlinedButton(onClick = onCheckInAt, Modifier.fillMaxWidth()) { Text("I checked in at another time…") }
                    TextButton(onClick = onSkipToday) { Text("Not working today") }
                }

                is Phase.Working, is Phase.CheckOutDue -> {
                    val (checkIn, due) = when (phase) {
                        is Phase.Working -> phase.checkIn to phase.due
                        is Phase.CheckOutDue -> phase.checkIn to phase.due
                        else -> error("unreachable")
                    }
                    val latest = Schedule.latestCheckOut(checkIn)
                    when {
                        now < due -> {
                            Heading("Time left in shift")
                            Countdown(Duration.between(now, due))
                        }
                        now < latest -> {
                            Heading("Check out now")
                            Countdown(Duration.between(now, latest))
                        }
                        else -> {
                            Heading("Past latest checkout")
                            Countdown(Duration.between(now, latest), late = true)
                        }
                    }
                    Text("Checked in at ${formatTime(checkIn)} · Check out at ${formatTime(due)}")
                    val start = Schedule.shiftStart(checkIn)
                    if (start != checkIn) Text("Shift counted from ${formatTime(start)}")
                    Text("Latest checkout ${formatTime(latest)}")
                    if (phase is Phase.CheckOutDue) {
                        Button(onClick = onCheckOut, Modifier.fillMaxWidth()) { Text("Check out now") }
                    } else {
                        OutlinedButton(onClick = onCheckOut, Modifier.fillMaxWidth()) { Text("Check out early") }
                    }
                    OutlinedButton(onClick = onCheckOutAt, Modifier.fillMaxWidth()) { Text("I checked out at another time…") }
                    Row {
                        TextButton(onClick = { onEditCheckIn(checkIn) }) { Text("Change check-in time") }
                        TextButton(onClick = onUndoCheckIn) { Text("Undo check-in") }
                    }
                }

                is Phase.Done -> {
                    Heading("Done for today")
                    Text(
                        "Checked in ${formatTime(phase.checkIn)} · Checked out ${formatTime(phase.checkOut)}",
                    )
                    Text("Worked ${formatHours(Duration.between(phase.checkIn, phase.checkOut))}")
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

@Composable
private fun Countdown(d: Duration, late: Boolean = false) = Text(
    (if (late) "+" else "") + formatCountdown(d),
    style = MaterialTheme.typography.displayMedium,
    fontFamily = FontFamily.Monospace,
    color = if (late) MaterialTheme.colorScheme.error else Color.Unspecified,
)

/** Things that would stop reminders from arriving on time. */
@Composable
private fun SetupWarnings(context: Context, resumeTick: Int) {
    val notifications = remember(resumeTick) { notificationsAllowed(context) }
    val exact = remember(resumeTick) { Reminders.canScheduleExact(context) }
    val battery = remember(resumeTick) { batteryUnrestricted(context) }
    if (notifications && exact && battery) return

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Reminders may not arrive", fontWeight = FontWeight.SemiBold)
            if (!notifications) {
                Text("Notifications are turned off for CheckIn.")
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }) { Text("Turn on notifications") }
            }
            if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Text("Exact alarms aren't allowed, so reminders can be late.")
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                    )
                }) { Text("Allow alarms") }
            }
            if (!battery) {
                Text("Battery optimisation can delay reminders. Set CheckIn to Unrestricted.")
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }) { Text("Open battery settings") }
            }
        }
    }
}

/** The rules the reminders follow, behind the ⓘ button next to the title. */
@Composable
private fun ScheduleInfoDialog(times: ReminderTimes, onDismiss: () -> Unit) {
    val today = LocalDateTime.now().toLocalDate()
    val changeDay = formatShortDay(Schedule.NEW_SHIFT_FROM.atStartOfDay())
    val changing = today < Schedule.NEW_SHIFT_FROM
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
        title = { Text("Schedule (Mon–Fri)") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InfoSection(
                    "Check-in",
                    "Window 07:00 – 10:00. Earliest check-in " +
                        "${formatTime(Schedule.earliestCheckIn(today))}; the shift is counted from 07:00.",
                    "Reminders at " + times.checkIn.joinToString(", ") { formatTimeOfDay(it) } + ".",
                )
                InfoSection(
                    "Shift",
                    if (changing) "${formatHours(Schedule.OLD_SHIFT)}, then ${formatHours(Schedule.NEW_SHIFT)} from $changeDay."
                    else formatHours(Schedule.NEW_SHIFT) + ".",
                )
                InfoSection(
                    "Checkout",
                    "Latest checkout ${Schedule.toleranceFor(today).toMinutes()} min after the checkout time" +
                        (if (changing) " (${Schedule.NEW_TOLERANCE.toMinutes()} min from $changeDay, " +
                            "with earliest check-in ${formatTime(Schedule.earliestCheckIn(Schedule.NEW_SHIFT_FROM))})."
                        else "."),
                    "Reminders " + times.checkOut.joinToString(", ") {
                        reminderOffsetLabel(it.toMinutes().toInt()).lowercase()
                    } + ".",
                )
                InfoSection(
                    "Days off",
                    "Tap \"Not working today\" on the check-in reminder or in the app, " +
                        "or plan vacations under Days off. No reminders on those days.",
                )
                InfoSection(
                    "Your reminders",
                    "Change the times with the bell button next to the title.",
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun InfoSection(title: String, vararg lines: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun HistoryCard(records: List<DayRecord>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("History", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            records.take(14).forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatShortDay(r.date.atStartOfDay()))
                    Text(
                        if (r.isSkipped) "Day off"
                        else "${r.checkIn?.let(::formatTime) ?: "—"} → ${r.checkOut?.let(::formatTime) ?: "—"}" +
                            (if (r.checkIn != null && r.checkOut != null)
                                "  (${formatHours(Duration.between(r.checkIn, r.checkOut))})" else ""),
                    )
                }
            }
        }
    }
}

/** Upcoming days off, consecutive workdays shown as one range (a vacation is one line). */
@Composable
private fun DaysOffCard(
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Days off", fontWeight = FontWeight.SemiBold)
            if (ranges.isEmpty()) {
                Text("Vacation or a permit? Add the days and you won't get reminders on them.")
            }
            ranges.forEach { days ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val first = formatShortDay(days.first().atStartOfDay())
                    Text(
                        if (days.size == 1) first
                        else "$first – ${formatShortDay(days.last().atStartOfDay())} (${days.size} days)",
                        Modifier.weight(1f),
                    )
                    TextButton(onClick = { onRemove(days) }) { Text("Remove") }
                }
            }
            OutlinedButton(onClick = onAdd, Modifier.fillMaxWidth()) { Text("Add days off…") }
        }
    }
}

private fun nextWorkday(date: LocalDate): LocalDate =
    generateSequence(date.plusDays(1)) { it.plusDays(1) }.first(Schedule::isWorkday)

/** The date picker works in UTC midnight milliseconds. */
private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaysOffPicker(onDismiss: () -> Unit, onPicked: (LocalDate, LocalDate) -> Unit) {
    val today = remember { LocalDate.now() }
    val state = rememberDateRangePickerState(
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcDate(utcTimeMillis) >= today
            override fun isSelectableYear(year: Int) = year >= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = utcDate(state.selectedStartDateMillis!!)
                    onPicked(start, state.selectedEndDateMillis?.let(::utcDate) ?: start)
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DateRangePicker(
            state = state,
            title = { Text("Pick your days off", Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}
