package com.example.check_in

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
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
    companion object {
        /** True while the app is in front, when an arrival alert would only repeat the screen. */
        internal var visible = false
            private set

        /** A reminder's "Check in now" or "Check out now", to do as soon as the home screen shows. */
        internal var answer by mutableStateOf<Answer?>(null)
    }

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
        val settings = ReminderSettings(this)
        // Say why before Android asks. Only once: after a refusal the home screen offers it instead.
        val asks = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        var welcoming by mutableStateOf(asks && !notificationsAllowed(this) && !settings.isHidden("welcome"))
        setContent {
            CheckinTheme {
                if (welcoming) WelcomeDialog(onContinue = {
                    welcoming = false
                    settings.hide("welcome")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                })
                // Keeps the home screen's state, such as badge test mode, while Reminders is open.
                val screens = rememberSaveableStateHolder()
                var showingReminders by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(answer) { if (answer != null) showingReminders = false }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.surface,
                ) { padding ->
                    if (showingReminders) {
                        RemindersScreen(
                            onBack = { showingReminders = false; resumeTick++ },
                            modifier = Modifier.padding(padding),
                        )
                    } else {
                        screens.SaveableStateProvider("home") {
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
    }

    override fun onResume() {
        super.onResume()
        visible = true
        // Still ringing: show the alarm with its Stop button, rather than just going quiet.
        if (AlarmService.current != null) startActivity(AlarmActivity.intent(this))
        Reminders.refresh(this, alert = false)
        resumeTick++
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }
}

private fun notificationsAllowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Registered times are whole minutes, so reminders land on the minute shown on screen. */
private fun thisMinute(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

internal fun pickTime(context: Context, initial: LocalTime, question: String? = null, onPicked: (LocalTime) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(LocalTime.of(hour, minute)) },
        initial.hour, initial.minute, DateFormat.is24HourFormat(context),
    ).apply {
        // As a message, because the clock's theme hides titles.
        if (question != null) setMessage(question)
    }.show()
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
        val day = existing ?: DayRecord(at.toLocalDate(), null, null)
        store.save(day.copy(checkIn = at, dayOff = false, away = day.away.filter { it.left >= at }))
        changed()
    }

    var confirmingOut by remember { mutableStateOf<DayRecord?>(null) }

    /** Why [shift] can't have ended at [at], or null if it can. */
    fun problemWith(shift: DayRecord, at: LocalDateTime): String? {
        val moved = shift.away.lastOrNull()?.let { it.back ?: it.left }
        return when {
            at <= shift.checkIn!! -> "Checkout must be after your check-in"
            at > LocalDateTime.now().plusMinutes(1) -> "That time hasn't happened yet"
            moved != null && at < moved -> "Checkout must be after ${formatTime(moved)}, when you last left or came back"
            else -> null
        }
    }

    fun checkOutAt(at: LocalDateTime) {
        val shift = Schedule.openShift(LocalDateTime.now(), store::get) ?: return
        problemWith(shift, at)?.let { return toast(it) }
        val done = shift.copy(checkOut = at)
        if (done.leftEarly || done.leftNextDay) confirmingOut = done // ask first: it can't be undone
        else {
            store.save(done)
            changed()
        }
    }
    confirmingOut?.let { asked ->
        CheckOutDialog(
            asked,
            onDismiss = { confirmingOut = null },
            onConfirm = { done ->
                confirmingOut = null
                if (store.finish(done)) changed() else toast("Nothing changed. Try again.")
            },
        )
    }

    // A reminder's button does the same as the one here.
    LaunchedEffect(MainActivity.answer) {
        val answer = MainActivity.answer ?: return@LaunchedEffect
        MainActivity.answer = null
        val at = thisMinute()
        if (answer == Answer.CHECK_IN) {
            if (store.get(at.toLocalDate())?.checkIn != null) return@LaunchedEffect
            checkInAt(at)
            if (store.get(at.toLocalDate())?.checkIn == at) toast("Checked in at ${formatTime(at)}")
        } else {
            val shift = Schedule.openShift(at, store::get) ?: return@LaunchedEffect
            checkOutAt(at)
            store.get(shift.date)?.checkOut?.let { toast("Checked out at ${formatTime(it)}") }
        }
    }

    fun toggleAway() {
        val shift = Schedule.openShift(LocalDateTime.now(), store::get) ?: return
        val at = thisMinute()
        val now = if (shift.isAway) shift.comeBack(at) else shift.leave(at)
        store.save(now)
        changed()
        val due = "Your checkout time is still ${formatTime(Schedule.dueTime(shift.checkIn!!))}."
        toast(when {
            now.isAway -> "Left at ${formatTime(at)}. $due"
            now.away.size < shift.away.size -> "Nothing noted. $due"
            else -> "Back at ${formatTime(at)}. $due"
        })
    }

    var undoing by remember { mutableStateOf<DayRecord?>(null) }
    undoing?.let { shift ->
        AlertDialog(
            onDismissRequest = { undoing = null },
            title = { Text("Remove your check-in?") },
            text = { Text("Your ${formatTime(shift.checkIn!!)} check-in will be deleted. To correct the time instead, use Change check-in.") },
            confirmButton = { TextButton(onClick = { undoing = null; store.delete(shift.date); changed() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { undoing = null }) { Text("Keep it") } },
        )
    }

    fun pickCheckOut() {
        val shift = Schedule.openShift(LocalDateTime.now(), store::get) ?: return
        pickTime(context, LocalTime.now(), "When did you check out?") {
            checkOutAt(Schedule.pickedCheckOut(shift.checkIn!!, it, LocalDateTime.now()))
        }
    }

    /** A checkout forgotten on an earlier day, starting from when that shift ended. */
    fun addCheckOut(shift: DayRecord) {
        val checkIn = shift.checkIn ?: return
        pickTime(context, Schedule.dueTime(checkIn).toLocalTime(), "When did you check out on ${formatDayMonth(checkIn)}?") {
            val done = shift.copy(checkOut = Schedule.pickedCheckOut(checkIn, it, LocalDateTime.now()))
            val problem = if (done.leftNextDay) "Checkout must be after your check-in. Check AM and PM."
                else problemWith(shift, done.checkOut!!)
            if (problem != null) return@pickTime toast(problem)
            store.save(done)
            changed()
        }
    }

    fun pickCheckIn(initial: LocalTime = LocalTime.now(), date: LocalDate = LocalDate.now()) =
        pickTime(context, initial, "When did you check in?") { checkInAt(date.atTime(it)) }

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
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        var showingInfo by remember { mutableStateOf(false) }
        if (showingInfo) ScheduleInfoDialog(times, onDismiss = { showingInfo = false })
        HomeHeader(now, onOpenReminders = onOpenReminders, onOpenInfo = { showingInfo = true })

        SetupCards(
            context, resumeTick,
            notifications = remember(resumeTick) { notificationsAllowed(context) },
            battery = remember(resumeTick) { batteryUnrestricted(context) },
        )

        HeroCard(
            phase = phase,
            away = (Schedule.openShift(now, byDate::get) ?: byDate[now.toLocalDate()])?.away.orEmpty(),
            now = now,
            next = next,
            onCheckIn = { checkInAt(thisMinute()) },
            onCheckInAt = { pickCheckIn() },
            onCheckOut = { checkOutAt(thisMinute()) },
            onCheckOutAt = ::pickCheckOut,
            onEditCheckIn = { checkIn -> pickCheckIn(checkIn.toLocalTime(), checkIn.toLocalDate()) },
            onUndoCheckIn = { undoing = Schedule.openShift(LocalDateTime.now(), store::get) },
            onToggleAway = ::toggleAway,
            onSkipToday = { setDayOff(LocalDate.now(), true) },
            onWorkToday = { setDayOff(LocalDate.now(), false) },
        )

        NextReminderChip(next, now)
        WorkplaceCard(context as ComponentActivity, resumeTick, byDate[now.toLocalDate()], ::changed) { checkOutAt(thisMinute()) }

        DaysOffCard(
            records = records,
            today = now.toLocalDate(),
            onAdd = { pickingDaysOff = true },
            onRemove = { dates -> dates.forEach { store.setDayOff(it, false) }; changed() },
        )

        val past = records.filter { it.date <= now.toLocalDate() && (it.checkIn != null || it.dayOff) }
        if (past.isNotEmpty()) HistoryCard(past, Schedule.openShift(now, byDate::get)?.date, ::addCheckOut)
    }
}

/** Shown before Android's own question, which doesn't say what notifications are for. */
@Composable
private fun WelcomeDialog(onContinue: () -> Unit) = AlertDialog(
    onDismissRequest = {},
    title = { Text("Welcome to CheckIn") },
    text = {
        Text(
            "CheckIn reminds you to check in and out of work.\n\n" +
                "The reminders are notifications, so please allow those next. Anything else it may ask for is optional.",
        )
    },
    confirmButton = { TextButton(onClick = onContinue) { Text("Continue") } },
)

/** The rules the reminders follow and why permissions are needed, behind the ⓘ button next to the title. */
@Composable
private fun ScheduleInfoDialog(times: ReminderTimes, onDismiss: () -> Unit) {
    val today = LocalDateTime.now().toLocalDate()
    val changeDay = formatShortDay(Schedule.NEW_SHIFT_FROM.atStartOfDay())
    val changing = today < Schedule.NEW_SHIFT_FROM
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
        title = { Text("How CheckIn works") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InfoSection(
                    "Check-in",
                    "Monday to Friday, ${formatTimeOfDay(Schedule.WINDOW_START)} – ${formatTimeOfDay(Schedule.WINDOW_END)}. " +
                        "You can check in from ${formatTime(Schedule.earliestCheckIn(today))}, but the shift is counted from " +
                        "${formatTimeOfDay(Schedule.WINDOW_START)}.",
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
                InfoSection(
                    "What it asks for, and why",
                    "Notifications and alarms: needed. They are the reminders.",
                    "Lock screen: optional. Lets the alarm open while your phone is locked.",
                    "Battery, Unrestricted: optional. Only helps on phones that put apps to sleep.",
                    "Location: only if you turn on the arrival reminder. It is used to notice that you are at work, " +
                        "even when CheckIn is closed. No route is kept.",
                    "NFC: only to read your work badge, if you pair one.",
                    "Internet: only for the map where you pick your workplace.",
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
