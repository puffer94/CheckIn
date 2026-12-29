package com.example.check_in

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalTime

/** "30 min before", "At checkout time", "5 min after". */
internal fun reminderOffsetLabel(minutes: Int): String = when {
    minutes < 0 -> "${-minutes} min before"
    minutes == 0 -> "At checkout time"
    else -> "$minutes min after"
}

/**
 * Pick when CheckIn rings: switch each reminder on or off, add your own, or go back to the
 * original schedule. Every change re-plans the alarms straight away.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { ReminderSettings(context) }
    var checkIn by remember { mutableStateOf(settings.checkIn()) }
    var checkOut by remember { mutableStateOf(settings.checkOut()) }
    var addingCheckOut by remember { mutableStateOf(false) }
    var confirmingReset by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun applied() {
        checkIn = settings.checkIn()
        checkOut = settings.checkOut()
        Reminders.refresh(context, alert = false)
    }

    fun saveCheckIn(list: List<Toggle<LocalTime>>) {
        if (list.none { it.on }) return toast("Keep at least one check-in reminder on")
        settings.saveCheckIn(list)
        applied()
    }

    fun saveCheckOut(list: List<Toggle<Int>>) {
        if (list.none { it.on }) return toast("Keep at least one checkout reminder on")
        settings.saveCheckOut(list)
        applied()
    }

    fun addCheckIn() = pickTime(context, LocalTime.of(9, 50)) { time ->
        when {
            time < Schedule.WINDOW_START || time > Schedule.WINDOW_END ->
                toast("Check-in reminders go between ${formatTimeOfDay(Schedule.WINDOW_START)} and ${formatTimeOfDay(Schedule.WINDOW_END)}")
            checkIn.any { it.value == time } -> toast("There's already a reminder at ${formatTimeOfDay(time)}")
            else -> saveCheckIn(checkIn + Toggle(time, true))
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("Settings", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("Reminders", style = MaterialTheme.typography.headlineMedium)
            }
        }
        Text(
            "Choose when CheckIn rings. Reminders stop as soon as you register.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ReminderSection(
            title = "Check-in",
            icon = R.drawable.ic_check_in,
            hint = "Between ${formatTimeOfDay(Schedule.WINDOW_START)} and ${formatTimeOfDay(Schedule.WINDOW_END)}",
            items = checkIn,
            label = ::formatTimeOfDay,
            onToggle = { item, on -> saveCheckIn(checkIn.map { if (it == item) it.copy(on = on) else it }) },
            onDelete = { item -> saveCheckIn(checkIn - item) },
            addLabel = "Add check-in reminder",
            onAdd = ::addCheckIn,
        )

        ReminderSection(
            title = "Checkout",
            icon = R.drawable.ic_check_out,
            hint = "Before or after your checkout time",
            items = checkOut,
            label = ::reminderOffsetLabel,
            onToggle = { item, on -> saveCheckOut(checkOut.map { if (it == item) it.copy(on = on) else it }) },
            onDelete = { item -> saveCheckOut(checkOut - item) },
            addLabel = "Add checkout reminder",
            onAdd = { addingCheckOut = true },
        )

        OutlinedButton(
            onClick = { confirmingReset = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(painterResource(R.drawable.ic_history), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Reset to default")
        }
    }

    if (addingCheckOut) {
        CheckOutOffsetDialog(
            onDismiss = { addingCheckOut = false },
            onPicked = { minutes ->
                if (checkOut.any { it.value == minutes }) {
                    toast("That reminder is already in the list")
                } else {
                    addingCheckOut = false
                    saveCheckOut(checkOut + Toggle(minutes, true))
                }
            },
        )
    }

    if (confirmingReset) {
        AlertDialog(
            onDismissRequest = { confirmingReset = false },
            title = { Text("Reset reminders?") },
            text = {
                Text(
                    "Back to the original reminders: check-in at " +
                        Schedule.CHECK_IN_REMINDERS.joinToString(", ") { formatTimeOfDay(it) } +
                        ", and checkout 30, 15 and 5 min before, at checkout time, and 5 min after. " +
                        "Reminders you added are removed.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingReset = false
                    settings.reset()
                    applied()
                    toast("Reminders reset")
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmingReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun <T> ReminderSection(
    title: String,
    @androidx.annotation.DrawableRes icon: Int,
    hint: String,
    items: List<Toggle<T>>,
    label: (T) -> String,
    onToggle: (Toggle<T>, Boolean) -> Unit,
    onDelete: (Toggle<T>) -> Unit,
    addLabel: String,
    onAdd: () -> Unit,
) {
    SectionCard(title, icon, subtitle = "$hint · ${items.count { it.on }} on") {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                items.forEachIndexed { i, item ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label(item.value),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (item.on) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                        Switch(checked = item.on, onCheckedChange = { onToggle(item, it) })
                        IconButton(onClick = { onDelete(item) }) {
                            Icon(
                                painterResource(R.drawable.ic_close), contentDescription = "Remove ${label(item.value)}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        FilledTonalButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(addLabel)
        }
    }
}

/** Picks a checkout reminder as minutes before or after the checkout time. */
@Composable
private fun CheckOutOffsetDialog(onDismiss: () -> Unit, onPicked: (Int) -> Unit) {
    var minutes by remember { mutableIntStateOf(-10) }
    val range = Schedule.CHECK_OUT_RANGE
    fun step(by: Int) { minutes = (minutes + by).coerceIn(range) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Checkout reminder") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    reminderOffsetLabel(minutes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "From ${-range.first} min before to ${range.last} min after",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 12.dp)) {
                    listOf(-5, -1, 1, 5).forEach { by ->
                        OutlinedButton(onClick = { step(by) }) { Text(if (by < 0) "−${-by}" else "+$by") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPicked(minutes) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
