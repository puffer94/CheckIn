package com.example.check_in

import android.content.Context
import android.nfc.NfcAdapter
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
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
internal fun WorkplaceCard(activity: ComponentActivity, tick: Int, changed: () -> Unit) {
    val prefs = remember { activity.workPrefs() }
    val adapter = remember { NfcAdapter.getDefaultAdapter(activity) }
    val enabled = remember(tick) { adapter?.isEnabled == true }
    var saved by remember { mutableStateOf(prefs.getString("badge", null)?.let { stored ->
        // A badge paired before the Keystore was used: protect it in place, no new pairing needed.
        if (stored.startsWith(PROTECTED)) stored
        else protect(stored)?.also { prefs.edit { putString("badge", it) } } ?: stored
    }) }
    val window = LocalWindowInfo.current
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
    fun read(id: ByteArray) {
        // Ignore taps while a dialog covers this screen. The reader stays on: restarting it when the
        // dialog closes would read a badge that is still against the phone.
        if (!window.isWindowFocused) return
        val hash = badgeFingerprint(id, salt)
        if (hash == null) {
            message = "No usable ID. This badge cannot be paired."
            return
        }
        val fingerprint = protect(hash)
        if (fingerprint == null) {
            message = "Secure storage unavailable. Try again."
            return
        }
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
                message = when {
                    saved != fingerprint -> "Different badge. No time recorded."
                    existing?.checkIn != null -> "Already checked in. Your time is unchanged."
                    record == null -> "Check-in unavailable now. Check your schedule."
                    else -> {
                        store.save(record)
                        changed()
                        "Checked in at " + formatTime(record.checkIn!!)
                    }
                }
            }
        }
    }

    val latestRead by rememberUpdatedState<(ByteArray) -> Unit>(::read)
    if (enabled && adapter != null && mode != Scan.LIFT && (saved != null || mode != Scan.HOME)) {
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
                adapter.enableReaderMode(activity, { tag ->
                    val id = tag.id ?: byteArrayOf()
                    activity.runOnUiThread { if (active) latestRead(id) }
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

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Work badge", style = MaterialTheme.typography.titleMedium)
            when {
                adapter == null -> Text("This device has no NFC reader.")
                !enabled -> TextButton(onClick = { activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }) {
                    Text("Turn on NFC")
                }
                else -> {
                    Text(when (mode) {
                        Scan.FIRST, Scan.SECOND -> "Hold your badge against the back of your phone."
                        Scan.LIFT -> "Start the second scan once the badge is away."
                        Scan.TEST -> "Test mode. Tap any badge to compare without checking in."
                        Scan.HOME -> if (saved != null) "Tap your paired badge on this screen to check in here. Use the reader at work separately."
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
            HorizontalDivider()
            ArrivalSettings(activity, tick)
        }
    }
}
