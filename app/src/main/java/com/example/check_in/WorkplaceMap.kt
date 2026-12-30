package com.example.check_in

import android.content.Context
import android.location.Geocoder
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.io.File
import kotlin.concurrent.thread

private fun mapCache(context: Context) = File(context.cacheDir, "osm")

private fun configureMap(context: Context) = Configuration.getInstance().run {
    userAgentValue = "CheckIn/1.2.1 (https://github.com/puffer94/CheckIn)"
    osmdroidBasePath = mapCache(context)
    osmdroidTileCache = File(osmdroidBasePath, "tiles")
}

/** Saved map tiles show which area was viewed, so they go when the workplace is forgotten. */
internal fun clearMapCache(context: Context) {
    val app = context.applicationContext
    if (!mapCache(app).exists()) return
    configureMap(app)
    thread {
        runCatching {
            // osmdroid keeps the database open for the life of the app: close it before deleting.
            SqlTileWriter.setCleanupOnStart(false)
            SqlTileWriter().apply { purgeCache(); refreshDb() }
        }
        SqlTileWriter.setCleanupOnStart(true)
        mapCache(app).deleteRecursively()
    }
}

@Composable
internal fun WorkplaceMap(
    lat: Double?, lon: Double?, onDismiss: () -> Unit, onSave: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by rememberSaveable {
        mutableStateOf(if (lat != null && lon != null) doubleArrayOf(lat, lon) else null)
    }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val map = remember {
        configureMap(context)
        MapView(context).apply {
            setTileSource(XYTileSource("OSM", 0, 19, 256, ".png",
                arrayOf("https://tile.openstreetmap.org/")))
            setMultiTouchControls(true)
            isHorizontalMapRepetitionEnabled = true
            isVerticalMapRepetitionEnabled = false
            controller.setZoom(if (pin == null) 2.0 else 16.0)
            controller.setCenter(pin?.let { GeoPoint(it[0], it[1]) } ?: GeoPoint(20.0, 0.0))
        }
    }
    DisposableEffect(map) {
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun longPressHelper(p: GeoPoint) = false
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (p.latitude !in -85.05113..85.05113 || p.longitude !in -180.0..180.0) return false
                pin = doubleArrayOf(p.latitude, p.longitude)
                if (map.zoomLevelDouble < 15) map.controller.animateTo(p, 16.0, 500L)
                return true
            }
        }))
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    DisposableEffect(pin) {
        val overlays = pin?.let {
            val point = GeoPoint(it[0], it[1])
            listOf(
                Polygon(map).apply {
                    points = Polygon.pointsAsCircle(point, WORK_RADIUS.toDouble())
                    fillPaint.color = 0x334F46E5
                    outlinePaint.color = 0xFF4338CA.toInt()
                    outlinePaint.strokeWidth = 4f
                    infoWindow = null
                    setOnClickListener { _, _, _ -> false }
                },
                Marker(map).apply {
                    position = point
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    infoWindow = null
                    setOnMarkerClickListener { _, _ -> false }
                }
            )
        }.orEmpty()
        map.overlays.addAll(overlays)
        map.invalidate()
        onDispose { map.overlays.removeAll(overlays.toSet()) }
    }
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = LocalFocusManager.current
        val uri = LocalUriHandler.current
        fun search() {
            if (query.isBlank() || searching) return
            focus.clearFocus()
            searching = true
            val term = query.trim()
            val pinBefore = pin
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    runCatching { Geocoder(context).getFromLocationName(term, 1)?.firstOrNull() }
                        .getOrNull()?.takeIf { it.hasLatitude() && it.hasLongitude() }
                }
                searching = false
                failed = result == null
                // A pin placed while searching is the user's newest choice: keep it and the view.
                if (result != null && pin === pinBefore) {
                    pin = null
                    map.controller.animateTo(GeoPoint(result.latitude, result.longitude), 16.0, 500L)
                }
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.weight(1f))
                    Button(enabled = pin != null && !searching, onClick = {
                        pin?.let { onSave(it[0], it[1]) }
                    }) { Text("Save pin") }
                }
                if (Geocoder.isPresent()) OutlinedTextField(
                    value = query, onValueChange = { query = it; failed = false },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    label = { Text("Address or city") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = { TextButton(onClick = ::search, enabled = !searching) {
                        Text(if (searching) "Looking…" else "Search")
                    } },
                )
                Text(if (failed) "Search unavailable or no match. Pan and zoom to find work."
                    else "Tap to place or move the pin. The circle shows the 150 m reminder area.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { map }, modifier = Modifier.fillMaxSize().clipToBounds())
                    Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomStart)
                        .background(Color.White).clickable { uri.openUri("https://www.openstreetmap.org/copyright") }
                        .padding(4.dp), color = Color.Black, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
