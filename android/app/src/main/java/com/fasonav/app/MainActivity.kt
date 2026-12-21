package com.fasonav.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.fasonav.app.ui.theme.FasoNavTheme
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.util.Locale

// Day 1 uses an online style. Offline tiles come with the signed packages (see docs/adr).
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

// Ouagadougou, used as the initial camera until the first fix.
private val OUAGADOUGOU = LatLng(12.3714, -1.5197)

// A fix older than this is shown as "stale" instead of being presented as live.
private const val STALE_AFTER_S = 30L

// Window used to compare fixes coming from different providers.
private const val FIX_WINDOW_MS = 30_000L

class MainActivity : ComponentActivity() {

    private var mapView: MapView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        enableEdgeToEdge()

        // Forward the activity lifecycle to the MapView.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { mapView?.onStart() }
            override fun onResume(owner: LifecycleOwner) { mapView?.onResume() }
            override fun onPause(owner: LifecycleOwner) { mapView?.onPause() }
            override fun onStop(owner: LifecycleOwner) { mapView?.onStop() }
            override fun onDestroy(owner: LifecycleOwner) {
                mapView?.onDestroy()
                mapView = null
            }
        })

        setContent {
            FasoNavTheme {
                NavScreen(attachMapView = ::attachMapView)
            }
        }
    }

    /** Called when Compose creates the MapView: bring it up to the activity's current state. */
    private fun attachMapView(view: MapView) {
        view.onCreate(null)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        mapView = view
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView?.onLowMemory()
    }
}

private fun hasFineLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

/** Age of a fix in milliseconds, based on the monotonic clock (immune to date changes). */
private fun fixAgeMs(location: Location): Long =
    SystemClock.elapsedRealtime() - location.elapsedRealtimeNanos / 1_000_000

/**
 * Decides whether [candidate] should replace [current].
 * Same idea as the classic Android "better location" rule, with a 30 s window:
 * a clearly newer fix always wins, otherwise a more accurate one wins.
 */
private fun isBetterFix(candidate: Location, current: Location?): Boolean {
    if (current == null) return true
    val deltaMs = (candidate.elapsedRealtimeNanos - current.elapsedRealtimeNanos) / 1_000_000
    if (deltaMs > FIX_WINDOW_MS) return true
    if (deltaMs < -FIX_WINDOW_MS) return false
    val accuracyDelta = candidate.accuracy - current.accuracy
    val sameProvider = candidate.provider == current.provider
    return when {
        accuracyDelta < 0 -> true
        deltaMs > 0 && accuracyDelta == 0f -> true
        deltaMs > 0 && sameProvider && accuracyDelta <= 200 -> true
        else -> false
    }
}

private fun sourceLabel(provider: String?): String = when (provider) {
    LocationManager.GPS_PROVIDER -> "GPS"
    LocationManager.NETWORK_PROVIDER -> "Réseau (Wi-Fi/mobile)"
    "fused" -> "Google (GPS + Wi-Fi + réseau)"
    else -> provider ?: "inconnue"
}

@SuppressLint("MissingPermission")
@Composable
fun NavScreen(attachMapView: (MapView) -> Unit) {
    val ctx = LocalContext.current

    var granted by remember { mutableStateOf(hasFineLocation(ctx)) }
    var locationEnabled by remember { mutableStateOf(true) }
    var location by remember { mutableStateOf<Location?>(null) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var centered by remember { mutableStateOf(false) }
    var nowTick by remember { mutableStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
    }

    // Ask for the permission once at startup.
    LaunchedEffect(Unit) {
        if (!granted) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
        }
    }

    // Refresh the "age of the fix" display every second.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            nowTick++
        }
    }

    // Location updates. Preferred: Google's fused provider (GPS + Wi-Fi + cell + sensors),
    // the same engine as Google Maps. Fallback without Google Play services:
    // Android's own GPS and network providers, best fix wins (see ADR 0008).
    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        locationEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

        val gmsAvailable = GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS

        if (gmsAvailable) {
            val client = LocationServices.getFusedLocationProviderClient(ctx)
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .build()
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { location = it }
                }
            }
            try {
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                client.lastLocation.addOnSuccessListener { last ->
                    if (last != null && location == null) location = last
                }
            } catch (_: SecurityException) {
                granted = false
            }
            onDispose { client.removeLocationUpdates(callback) }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(l: Location) {
                    if (isBetterFix(l, location)) location = l
                }
            }
            try {
                listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                    .filter { lm.isProviderEnabled(it) }
                    .forEach { p ->
                        lm.requestLocationUpdates(p, 1000L, 0f, listener)
                        lm.getLastKnownLocation(p)?.let { last ->
                            if (isBetterFix(last, location)) location = last
                        }
                    }
            } catch (_: SecurityException) {
                granted = false
            }
            onDispose { lm.removeUpdates(listener) }
        }
    }

    // Show the position marker once map, style and permission are all ready.
    LaunchedEffect(map, style, granted) {
        val m = map
        val s = style
        if (m != null && s != null && granted) {
            val lc = m.locationComponent
            if (!lc.isLocationComponentActivated) {
                lc.activateLocationComponent(
                    LocationComponentActivationOptions.builder(ctx, s)
                        .useDefaultLocationEngine(false)
                        .build()
                )
            }
            lc.isLocationComponentEnabled = true
            lc.cameraMode = CameraMode.TRACKING
            lc.renderMode = RenderMode.NORMAL
            location?.let { lc.forceLocationUpdate(it) }
        }
    }

    // Feed every new fix to the map and zoom in on the first one.
    LaunchedEffect(location) {
        val l = location ?: return@LaunchedEffect
        val m = map ?: return@LaunchedEffect
        if (m.locationComponent.isLocationComponentActivated) {
            m.locationComponent.forceLocationUpdate(l)
        }
        if (!centered) {
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(l.latitude, l.longitude), 16.0))
            centered = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                MapView(context).also { mv ->
                    attachMapView(mv)
                    mv.getMapAsync { m ->
                        map = m
                        m.cameraPosition = CameraPosition.Builder()
                            .target(OUAGADOUGOU)
                            .zoom(11.0)
                            .build()
                        m.setStyle(STYLE_URL) { s -> style = s }
                    }
                }
            },
        )

        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("FasoNav", style = MaterialTheme.typography.titleMedium)
                val l = location
                // Reading nowTick makes this block recompose every second.
                @Suppress("UNUSED_VARIABLE") val tick = nowTick
                when {
                    !granted -> {
                        Text("Autorisation de localisation requise.")
                        Button(
                            onClick = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    )
                                )
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) { Text("Autoriser la localisation") }
                    }
                    !locationEnabled ->
                        Text("Localisation désactivée : activez-la dans les réglages du téléphone.")
                    l == null ->
                        Text("En attente d'une position… (placez-vous près d'une fenêtre ou dehors)")
                    else -> {
                        val ageS = (fixAgeMs(l) / 1000).coerceAtLeast(0)
                        Text("Latitude : ${"%.5f".format(Locale.US, l.latitude)}")
                        Text("Longitude : ${"%.5f".format(Locale.US, l.longitude)}")
                        Text("Précision : ±${l.accuracy.toInt()} m")
                        Text("Source : ${sourceLabel(l.provider)} · il y a $ageS s")
                        if (ageS > STALE_AFTER_S) {
                            Text(
                                "Position ancienne : le signal est perdu. " +
                                        "Sortez ou approchez-vous d'une fenêtre.",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            onClick = {
                                val m = map
                                if (m != null && m.locationComponent.isLocationComponentActivated) {
                                    m.locationComponent.cameraMode = CameraMode.TRACKING
                                    m.animateCamera(
                                        CameraUpdateFactory.newLatLngZoom(
                                            LatLng(l.latitude, l.longitude), 17.0
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) { Text("Recentrer") }
                    }
                }
            }
        }
    }
}
