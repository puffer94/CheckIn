package com.example.check_in

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.location.LocationManagerCompat
import java.time.LocalDate
import java.time.LocalDateTime

internal const val WORK_RADIUS = 150f
private const val RECENT_FIX_NANOS = 10 * 60 * 1_000_000_000L

private fun Context.granted(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.canMonitor() = granted(ACCESS_FINE_LOCATION) &&
    (Build.VERSION.SDK_INT < 29 || granted(ACCESS_BACKGROUND_LOCATION))

private fun Context.arrivalIntent() = PendingIntent.getBroadcast(
    this, 31, Intent(this, ArrivalReceiver::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
)

private fun Context.workplace(): Pair<Double, Double>? {
    val lat = workPrefs().getString("lat", null)?.toDoubleOrNull() ?: return null
    val lon = workPrefs().getString("lon", null)?.toDoubleOrNull() ?: return null
    return lat to lon
}

/** The area this process registered. Registering again would make Android report another arrival. */
private var registered: Pair<Double, Double>? = null

/**
 * Android keeps one alert per area, so a new pin would leave the old one active.
 * Cancelling the intent as well makes any alert that couldn't be removed harmless.
 */
@SuppressLint("MissingPermission")
private fun Context.stopMonitoring() {
    registered = null
    val pending = arrivalIntent()
    runCatching { getSystemService(LocationManager::class.java).removeProximityAlert(pending) }
    pending.cancel()
}

@SuppressLint("MissingPermission")
internal fun restoreWorkplace(context: Context): Boolean {
    val area = context.workplace() ?: return false
    if (!context.canMonitor()) return false
    if (registered == area) return true
    context.stopMonitoring()
    return runCatching {
        context.getSystemService(LocationManager::class.java)
            .addProximityAlert(area.first, area.second, WORK_RADIUS, -1L, context.arrivalIntent())
        registered = area
    }.isSuccess
}

/** Tries each provider in turn until one gives a fix within [maxAccuracy] metres, or null. */
@SuppressLint("MissingPermission")
private fun Context.currentFix(
    providers: List<String>, maxAccuracy: Float, signal: CancellationSignal, onFix: (Location?) -> Unit,
) {
    val provider = providers.firstOrNull() ?: return onFix(null)
    runCatching {
        LocationManagerCompat.getCurrentLocation(getSystemService(LocationManager::class.java), provider, signal,
            ContextCompat.getMainExecutor(this)) { fix ->
            when {
                signal.isCanceled -> Unit
                fix != null && fix.hasAccuracy() && fix.accuracy <= maxAccuracy -> onFix(fix)
                else -> currentFix(providers.drop(1), maxAccuracy, signal, onFix)
            }
        }
    }.onFailure { currentFix(providers.drop(1), maxAccuracy, signal, onFix) }
}

/** An accurate fix from the last few minutes, such as the one that triggered the arrival. */
@SuppressLint("MissingPermission")
private fun Context.recentFix(): Location? {
    val manager = getSystemService(LocationManager::class.java)
    return locationProviders().firstNotNullOfOrNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()?.takeIf {
            it.hasAccuracy() && it.accuracy <= WORK_RADIUS &&
                SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos <= RECENT_FIX_NANOS
        }
    }
}

private fun near(area: Pair<Double, Double>, fix: Location): Boolean {
    val distance = FloatArray(1)
    Location.distanceBetween(area.first, area.second, fix.latitude, fix.longitude, distance)
    return distance[0] <= WORK_RADIUS
}

/** GPS is the most precise but often fails indoors, where the network provider still works. */
private fun Context.locationProviders(): List<String> {
    val manager = getSystemService(LocationManager::class.java)
    fun on(name: String) = runCatching { manager.isProviderEnabled(name) }.getOrDefault(false)
    if (Build.VERSION.SDK_INT >= 31 && on("fused")) return listOf("fused")
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter(::on)
}

private fun Context.arrivalAlertsOn(): Boolean {
    val manager = getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(ArrivalReceiver.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

/**
 * Android's proximity alert can fire on a rough fix, or before check-in opens. So it only starts a
 * check: an accurate fix inside the area alerts, anything else is checked again until noon.
 */
class ArrivalReceiver : BroadcastReceiver() {
    companion object {
        internal const val CHANNEL = "arrival"
        private const val ID = 31
        private const val ACTION_CHECK = "com.example.check_in.ARRIVAL_CHECK"
        private const val FIX_TIMEOUT_MS = 20_000L

        fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)

        internal fun scheduleCheck(context: Context, at: LocalDateTime?) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val pending = PendingIntent.getBroadcast(
                context, 32, Intent(context, ArrivalReceiver::class.java).setAction(ACTION_CHECK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (at == null) alarms.cancel(pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Reminders.toMillis(at), pending)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHECK) {
            if (!intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) return
            if (!intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)) {
                return scheduleCheck(context, null) // left the area
            }
        }
        val area = context.workplace()
        if (area == null || !context.canMonitor()) return scheduleCheck(context, null)
        val now = LocalDateTime.now()
        val record = Store(context).get(now.toLocalDate())
        val last = context.workPrefs().getString("last", null)
        // Set first, so a check that is cut short is still repeated.
        scheduleCheck(context, nextArrivalCheck(now, record, last))
        if (!arrivalDue(now, record, last) || !context.arrivalAlertsOn()) return

        // Android slows down new fixes for apps in the background, so use one it already has.
        context.recentFix()?.takeIf { near(area, it) }?.let { return arrived(context, area, it) }
        val result = goAsync()
        val signal = CancellationSignal()
        val handler = Handler(Looper.getMainLooper())
        var finished = false
        fun finish(fix: Location?) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            signal.cancel()
            try {
                if (fix != null) arrived(context, area, fix)
            } finally {
                result.finish()
            }
        }
        handler.postDelayed({ finish(null) }, FIX_TIMEOUT_MS)
        // The network provider answers quickest, and there is little time here.
        context.currentFix(context.locationProviders().reversed(), WORK_RADIUS, signal, ::finish)
    }

    private fun arrived(context: Context, area: Pair<Double, Double>, fix: Location) {
        val now = LocalDateTime.now()
        val prefs = context.workPrefs()
        // Things may have changed while waiting for the fix.
        if (!near(area, fix) || context.workplace() != area ||
            !arrivalDue(now, Store(context).get(now.toLocalDate()), prefs.getString("last", null))) return
        scheduleCheck(context, null)
        if (MainActivity.visible) return // already looking at the check-in button

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Workplace arrival", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val body = "Use your badge at the workplace reader, then check in here in the app."
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_check_in).setContentTitle("Near work? Remember both check-ins")
            .setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(30 * 60_000L).build()
        manager.notify(ID, notification)
        prefs.edit { putString("last", now.toLocalDate().toString()) }
    }
}

@SuppressLint("MissingPermission")
@Composable
internal fun ArrivalSettings(activity: ComponentActivity, tick: Int) {
    val manager = remember { activity.getSystemService(LocationManager::class.java) }
    val prefs = remember { activity.workPrefs() }
    var saved by remember { mutableStateOf(prefs.contains("lat")) }
    var setup by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var picking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var notice by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revision++
    }
    // Also refreshed after the quick settings close, which doesn't resume the app.
    val focused = LocalWindowInfo.current.isWindowFocused
    val fine = remember(tick, revision) { activity.granted(ACCESS_FINE_LOCATION) }
    val background = remember(tick, revision) { activity.canMonitor() }
    val alerts = remember(tick, revision, focused) { activity.arrivalAlertsOn() }
    val locationOn = remember(tick, focused) { LocationManagerCompat.isLocationEnabled(manager) }
    fun settings() = activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:" + activity.packageName)))

    fun alertSettings() {
        val app = activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        if (!app) return settings()
        activity.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, ArrivalReceiver.CHANNEL))
    }

    fun savePoint(lat: Double, lon: Double) {
        // Also when the new area can't be registered yet: the old one must not stay active.
        if (activity.workplace() != lat to lon) {
            activity.stopMonitoring()
            ArrivalReceiver.scheduleCheck(activity, null)
        }
        prefs.edit {
            putString("lat", lat.toString())
            putString("lon", lon.toString())
        }
        saved = true
        setup = false
        picking = false
        error = ""
        revision++
    }
    if (notice) AlertDialog(
        onDismissRequest = { notice = false },
        title = { Text("Before the map opens") },
        text = {
            Text("The map comes from OpenStreetMap, which sees your IP address and the area you view. " +
                "Addresses you search go to your phone's address lookup service, usually Google. " +
                "The workplace you save stays on this phone.")
        },
        confirmButton = {
            TextButton(onClick = {
                prefs.edit { putBoolean("mapNotice", true) }
                notice = false
                picking = true
            }) { Text("Open map") }
        },
        dismissButton = { TextButton(onClick = { notice = false }) { Text("Cancel") } },
    )
    if (picking) WorkplaceMap(
        prefs.getString("lat", null)?.toDoubleOrNull(),
        prefs.getString("lon", null)?.toDoubleOrNull(),
        onDismiss = { picking = false }, onSave = ::savePoint,
    )
    LaunchedEffect(tick, saved, background, revision) {
        if (saved && background) error = if (restoreWorkplace(activity)) "" else "Could not start monitoring. Try saving again."
    }
    if (locating) {
        DisposableEffect(Unit) {
            val signal = CancellationSignal()
            activity.currentFix(activity.locationProviders(), 100f, signal) { fix ->
                locating = false
                if (fix != null) savePoint(fix.latitude, fix.longitude)
                else error = "No accurate fix. Try again near a window, or pick your workplace on the map."
            }
            onDispose { signal.cancel() }
        }
    }
    Text("Arrival reminder", style = MaterialTheme.typography.titleMedium)
    Text("Reminds you to check in when you get within 150 m of work. Once per workday, from " +
        "${formatTime(Schedule.earliestCheckIn(LocalDate.now()))} to noon.",
        style = MaterialTheme.typography.bodyMedium)
    if (!locating) OutlinedButton(onClick = {
        if (prefs.getBoolean("mapNotice", false)) picking = true else notice = true
    }) {
        Text(if (saved) "View or change on map" else "Pick on map")
    }
    if (!saved && !setup) {
        TextButton(onClick = { setup = true }) { Text("Use current location") }
        return
    }
    Text("Why location? To notice that you've arrived, Android needs your precise location all the time, even when " +
        "CheckIn is closed. It's used for nothing else. Only your workplace is saved, on this phone, and no route.",
        style = MaterialTheme.typography.bodySmall)
    if (saved) Text("Workplace saved" + if (!alerts || !locationOn || !background || error.isNotEmpty())
        " · Arrival reminders paused" else "")
    when {
        !alerts -> TextButton(onClick = { alertSettings() }) { Text("Allow notifications in settings") }
        !locationOn -> TextButton(onClick = { activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Turn on location") }
        !fine -> {
            TextButton(onClick = { request.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)) }) { Text("Allow precise location") }
            TextButton(onClick = { settings() }) { Text("App permissions") }
        }
        !background -> {
            Text("In Permissions → Location, choose “Allow all the time”.")
            TextButton(onClick = {
                if (Build.VERSION.SDK_INT == 29) request.launch(arrayOf(ACCESS_BACKGROUND_LOCATION)) else settings()
            }) { Text("Allow background location") }
            // Android 10 stops asking after a second refusal; settings still work.
            if (Build.VERSION.SDK_INT == 29) TextButton(onClick = { settings() }) { Text("App permissions") }
        }
        saved -> Unit
        locating -> Text("Finding your location…")
        else -> Button(onClick = { error = ""; locating = true }) { Text("Save current location as work") }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    TextButton(onClick = {
        locating = false
        setup = false
        error = ""
        if (saved) {
            prefs.edit { remove("lat"); remove("lon"); remove("last") }
            activity.stopMonitoring()
            ArrivalReceiver.scheduleCheck(activity, null)
            ArrivalReceiver.clear(activity)
            clearMapCache(activity)
            saved = false
        }
    }) { Text(if (saved) "Forget workplace" else "Cancel") }
}
