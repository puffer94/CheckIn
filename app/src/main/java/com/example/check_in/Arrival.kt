package com.example.check_in

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.location.LocationManagerCompat
import java.time.LocalDateTime

internal const val WORK_RADIUS = 150f

private fun Context.granted(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.canMonitor() = granted(ACCESS_FINE_LOCATION) &&
    (Build.VERSION.SDK_INT < 29 || granted(ACCESS_BACKGROUND_LOCATION))

private fun Context.arrivalIntent() = PendingIntent.getBroadcast(
    this, 31, Intent(this, ArrivalReceiver::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
)

@SuppressLint("MissingPermission")
private fun Context.monitor(lat: Double, lon: Double): Boolean = canMonitor() && runCatching {
    getSystemService(LocationManager::class.java).addProximityAlert(lat, lon, WORK_RADIUS, -1L, arrivalIntent())
}.isSuccess

internal fun restoreWorkplace(context: Context): Boolean {
    val prefs = context.workPrefs()
    val lat = prefs.getString("lat", null)?.toDoubleOrNull() ?: return false
    val lon = prefs.getString("lon", null)?.toDoubleOrNull() ?: return false
    return context.monitor(lat, lon)
}

class ArrivalReceiver : BroadcastReceiver() {
    companion object {
        private const val ID = 31
        fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.workPrefs()
        if (!intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false) ||
            !prefs.contains("lat") || !context.canMonitor()) return
        val now = LocalDateTime.now()
        if (!arrivalDue(now, Store(context).get(now.toLocalDate()), prefs.getString("last", null))) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel("arrival", "Workplace arrival", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val body = "Use your badge at the workplace reader, then check in here in the app."
        val notification = Notification.Builder(context, "arrival")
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
    var error by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revision++
    }
    val fine = remember(tick, revision) { activity.granted(ACCESS_FINE_LOCATION) }
    val background = remember(tick, revision) { activity.canMonitor() }
    val alerts = remember(tick, revision) { activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    val locationOn = remember(tick) { LocationManagerCompat.isLocationEnabled(manager) }
    fun settings() = activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:" + activity.packageName)))

    fun savePoint(lat: Double, lon: Double) {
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
            val provider = when {
                Build.VERSION.SDK_INT >= 31 && manager.isProviderEnabled("fused") -> "fused"
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> LocationManager.NETWORK_PROVIDER
            }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal,
                    ContextCompat.getMainExecutor(activity)) { fix ->
                    if (signal.isCanceled) return@getCurrentLocation
                    locating = false
                    error = when {
                        fix == null || !fix.hasAccuracy() || fix.accuracy > 100f ->
                            "No accurate fix. Try again near a window or outdoors."
                        else -> {
                            savePoint(fix.latitude, fix.longitude)
                            ""
                        }
                    }
                }
            } catch (_: RuntimeException) {
                error = "Location unavailable. Check location settings."
                locating = false
            }
            onDispose { signal.cancel() }
        }
    }
    Text("Workplace arrival", style = MaterialTheme.typography.titleMedium)
    Text("Remind me to use the work reader and check in here when I arrive within 150 m, once on workdays from 6:30 to noon.",
        style = MaterialTheme.typography.bodyMedium)
    if (!locating) OutlinedButton(onClick = { picking = true }) {
        Text(if (saved) "View or change on map" else "Pick on map")
    }
    if (!saved && !setup) {
        TextButton(onClick = { setup = true }) { Text("Use current location") }
        return
    }
    Text("Android needs precise location even when CheckIn is closed. The app stores one workplace on this phone and keeps no route history.",
        style = MaterialTheme.typography.bodySmall)
    if (saved) Text("Workplace saved" + if (!alerts || !locationOn || !background || error.isNotEmpty())
        " · Arrival reminders paused" else "")
    when {
        !alerts -> TextButton(onClick = { settings() }) { Text("Allow notifications in settings") }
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
            val pending = activity.arrivalIntent()
            runCatching { manager.removeProximityAlert(pending) }
            pending.cancel()
            ArrivalReceiver.clear(activity)
            saved = false
        }
    }) { Text(if (saved) "Forget workplace" else "Cancel") }
}
