package com.example.check_in

import android.content.Context
import android.nfc.NfcAdapter
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.widget.Toast
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.security.KeyStore
import java.security.SecureRandom
import java.time.LocalDateTime
import javax.crypto.KeyGenerator
import javax.crypto.Mac

internal fun Context.workPrefs() = getSharedPreferences("workplace", Context.MODE_PRIVATE)

private const val PROTECTED = "k1:"

/** A badge found this soon after the reader starts was already there, as in a phone case. */
private const val RESTING_MS = 1000L

/**
 * Badge IDs are short enough to guess from a plain hash, so it is keyed with a secret that
 * never leaves the Android Keystore. Null if the Keystore isn't working.
 */
private fun protect(hash: String): String? = runCatching {
    val alias = "badge"
    val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null)
        ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    val mac = Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(hash.toByteArray())
    PROTECTED + mac.joinToString("") { "%02x".format(it) }
}.getOrNull()

private enum class Scan { HOME, FIRST, LIFT, SECOND, TEST }

@Composable
internal fun WorkplaceCard(
    activity: ComponentActivity, tick: Int, today: DayRecord?,
    changed: () -> Unit,
    /** The checkout button's own action, so a badge tap does exactly the same. It may ask first. */
    checkOut: () -> Unit,
) {
    val prefs = remember { activity.workPrefs() }
    val adapter = remember { NfcAdapter.getDefaultAdapter(activity) }
    val window = LocalWindowInfo.current
    // Focus changes too when NFC is switched in the quick settings, which doesn't pause the app.
    val enabled = remember(tick, window.isWindowFocused) { adapter?.isEnabled == true }
    var saved by remember { mutableStateOf(prefs.getString("badge", null)?.let { stored ->
        // A badge paired before the Keystore was used: protect it in place, no new pairing needed.
        if (stored.startsWith(PROTECTED)) stored
        else protect(stored)?.also { prefs.edit { putString("badge", it) } } ?: stored
    }) }
    var first by remember { mutableStateOf<String?>(null) }
    var testing by rememberSaveable { mutableStateOf(false) }
    var mode by remember { mutableStateOf(if (testing && saved != null) Scan.TEST else Scan.HOME) }
    var message by remember { mutableStateOf("") }
    val salt = remember {
        val value = prefs.getString("salt", null) ?: SecureRandom().nextLong().toString().also {
            prefs.edit { putString("salt", it) }
        }
        value.toByteArray()
    }
    // An old result, such as "Checked in at 8:05", must not outlive an undo or a new visit.
    LaunchedEffect(tick) { if (mode == Scan.HOME) message = "" }
    LaunchedEffect(today == null) { if (mode == Scan.HOME && today == null) message = "" }

    /**
     * The answer to a tap, also shown on top because this card is often scrolled out of view.
     * Android cuts it after two lines, so keep it short.
     */
    val toast = remember { arrayOfNulls<Toast>(1) }
    fun answer(text: String) {
        message = text
        toast[0]?.cancel() // repeated taps replace the last answer instead of queuing
        toast[0] = Toast.makeText(activity, text, Toast.LENGTH_LONG).apply { show() }
    }

    fun read(id: ByteArray, resting: Boolean) {
        // Ignore taps while a dialog covers this screen. The reader stays on: restarting it when the
        // dialog closes would read a badge that is still against the phone.
        if (!window.isWindowFocused) return
        if (mode == Scan.HOME && resting) return answer("Move the badge away, then tap again.")
        val hash = badgeFingerprint(id, salt) ?: return answer("No usable ID. This badge cannot be paired.")
        val fingerprint = protect(hash) ?: return answer("Secure storage unavailable. Try again.")
        when (mode) {
            Scan.FIRST -> {
                first = fingerprint
                mode = Scan.LIFT
                message = "Badge detected. Move it away from the phone."
            }
            Scan.LIFT -> return
            Scan.SECOND -> {
                if (first == fingerprint) {
                    prefs.edit { putString("badge", fingerprint) }
                    saved = fingerprint
                    message = "Paired. Remove your badge before ending the test."
                    testing = true
                    mode = Scan.TEST
                } else message = "IDs differ. The badge may change IDs. Nothing saved."
                first = null
                if (saved == null) mode = Scan.HOME
            }
            Scan.TEST -> message = if (saved == fingerprint) "Match. No time recorded."
                else "Different badge. No time recorded."
            Scan.HOME -> {
                val now = LocalDateTime.now()
                val store = Store(activity)
                val existing = store.get(now.toLocalDate())
                val record = badgeRecord(saved, fingerprint, now, existing)
                // Today's shift, or yesterday's if it ran past midnight
                val shift = Schedule.openShift(now, store::get)
                if (shift != null && badgeChecksOut(saved, fingerprint, now, shift)) {
                    message = ""
                    checkOut()
                    store.get(shift.date)?.checkOut?.let { answer("Checked out at " + formatTime(it)) }
                    return
                }
                answer(when {
                    saved != fingerprint -> "Different badge. No time recorded."
                    shift != null -> "Already checked in. Check out at " + formatTime(Schedule.dueTime(shift.checkIn!!)) + "."
                    existing?.checkOut != null -> "Already checked out at " + formatTime(existing.checkOut) + "."
                    record == null -> "Check-in unavailable now. Check your schedule."
                    else -> {
                        store.save(record)
                        changed()
                        "Checked in at " + formatTime(record.checkIn!!)
                    }
                })
            }
        }
    }

    val latestRead by rememberUpdatedState<(ByteArray, Boolean) -> Unit>(::read)
    // Also on while waiting for the badge to be lifted: a restart would read it again without lifting.
    if (enabled && adapter != null && (saved != null || mode != Scan.HOME)) {
        DisposableEffect(activity) {
            var active = false
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            fun stop() {
                if (active) adapter.disableReaderMode(activity)
                active = false
            }
            fun start() {
                active = true
                val startedAt = SystemClock.elapsedRealtime()
                adapter.enableReaderMode(activity, { tag ->
                    val id = tag.id ?: byteArrayOf()
                    val resting = SystemClock.elapsedRealtime() - startedAt < RESTING_MS
                    activity.runOnUiThread { if (active) latestRead(id, resting) }
                }, flags, null)
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> start()
                    Lifecycle.Event.ON_PAUSE -> stop()
                    else -> Unit
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose {
                activity.lifecycle.removeObserver(observer)
                stop()
            }
        }
    }

    // Folded away until the user wants or uses one of them: CheckIn works without.
    var open by rememberSaveable { mutableStateOf(saved != null || prefs.contains("lat")) }
    SectionCard(
        "Optional extras", R.drawable.ic_add,
        subtitle = if (adapter == null) "A reminder when you arrive at work" else "Tap in with your work badge, or get a reminder when you arrive",
    ) {
        if (!open) {
            FilledTonalButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Set up") }
            return@SectionCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (adapter != null) Text("Work badge", style = MaterialTheme.typography.titleMedium)
            when {
                adapter == null -> Unit
                !enabled -> TextButton(onClick = { activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }) {
                    Text("Turn on NFC")
                }
                else -> {
                    Text(when (mode) {
                        Scan.FIRST, Scan.SECOND -> "Hold your badge against the back of your phone."
                        Scan.LIFT -> "Start the second scan once the badge is away."
                        Scan.TEST -> "Test mode. Tap any badge to compare without checking in."
                        Scan.HOME -> if (saved != null) "Tap your paired badge on this screen to check in, and again when your shift ends to check out. Use the reader at work separately."
                            else "Pair one badge in two scans. Only a fingerprint of its NFC ID is saved on this phone."
                    }, style = MaterialTheme.typography.bodyMedium)
                    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
                    Row {
                        when {
                            mode == Scan.LIFT -> Button(onClick = { mode = Scan.SECOND; message = "" }) { Text("Scan again") }
                            mode != Scan.HOME -> Unit
                            saved == null -> OutlinedButton(onClick = { mode = Scan.FIRST; message = "" }) { Text("Pair badge") }
                            else -> OutlinedButton(onClick = { testing = true; mode = Scan.TEST; message = "" }) { Text("Test badge") }
                        }
                        if (mode != Scan.HOME) TextButton(onClick = {
                            first = null
                            testing = false
                            message = ""
                            mode = Scan.HOME
                        }) { Text(if (mode == Scan.TEST) "End test" else "Cancel") }
                        else if (saved != null) TextButton(onClick = {
                            prefs.edit { remove("badge") }
                            saved = null
                            message = ""
                        }) { Text("Forget badge") }
                    }
                }
            }
            if (adapter != null) HorizontalDivider()
            ArrivalSettings(activity, tick)
            if (mode == Scan.HOME) TextButton(onClick = { open = false }) { Text("Hide") }
        }
    }
}
