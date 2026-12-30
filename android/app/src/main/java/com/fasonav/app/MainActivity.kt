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
import androidx.compose.material3.OutlinedButton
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
import com.fasonav.app.routing.GraphBounds
import com.fasonav.app.routing.GraphCatalog
import com.fasonav.app.routing.RoadGraph
import com.fasonav.app.routing.RouteFormat
import com.fasonav.app.routing.Router
import com.fasonav.app.ui.theme.FasoNavTheme
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Locale

// Day 1 uses an online style. Offline tiles come with the signed packages (see docs/adr).
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

// Ouagadougou, used as the initial camera until the first fix.
private val OUAGADOUGOU = LatLng(12.3714, -1.5197)

// A fix older than this is shown as "stale" instead of being presented as live.
private const val STALE_AFTER_S = 30L

// Offline road graphs bundled as assets for now (later: downloaded signed packages).
// Every file named *.graph.json.gz in app/src/main/assets is a selectable area.
private const val GRAPH_SUFFIX = ".graph.json.gz"

// A point farther than this from the road network is outside the covered area.
private const val MAX_SNAP_M = 500.0

private const val ROUTE_SOURCE = "route-source"
private const val ROUTE_LAYER = "route-layer"
private const val DEST_SOURCE = "dest-source"
private const val DEST_LAYER = "dest-layer"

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

    var router by remember { mutableStateOf<Router?>(null) }
    var graphInfo by remember { mutableStateOf("Recherche des zones hors-ligne…") }
    var catalog by remember { mutableStateOf<List<Pair<String, GraphBounds>>>(emptyList()) }
    var activeGraph by remember { mutableStateOf<String?>(null) }
    var destination by remember { mutableStateOf<LatLng?>(null) }
    var routeInfo by remember { mutableStateOf<String?>(null) }
    var routeError by remember { mutableStateOf<String?>(null) }

    fun clearRoute() {
        destination = null
        routeInfo = null
        routeError = null
        style?.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(ArrayList<Feature>()))
        style?.getSourceAs<GeoJsonSource>(DEST_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(ArrayList<Feature>()))
    }

    // Offline route from the current position to the tapped point.
    fun computeRoute(dest: LatLng) {
        val r = router
        val l = location
        val s = style
        destination = dest
        routeInfo = null
        routeError = null
        s?.getSourceAs<GeoJsonSource>(DEST_SOURCE)
            ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(dest.longitude, dest.latitude)))
        s?.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(ArrayList<Feature>()))
        if (r == null) {
            routeError = "Aucune zone hors-ligne chargée pour votre position."
            return
        }
        if (l == null) {
            routeError = "Position inconnue : attendez le signal GPS."
            return
        }
        val from = r.snap(l.latitude, l.longitude)
        val to = r.snap(dest.latitude, dest.longitude)
        if (from == null || to == null) {
            routeError = "Graphe routier vide."
            return
        }
        if (from.distanceM > MAX_SNAP_M) {
            routeError = "Vous êtes hors de la zone couverte (${from.distanceM.toInt()} m de la route la plus proche)."
            return
        }
        if (to.distanceM > MAX_SNAP_M) {
            routeError = "Destination hors de la zone couverte (${to.distanceM.toInt()} m de la route la plus proche)."
            return
        }
        // Put the destination marker on the road, where the route really ends.
        s?.getSourceAs<GeoJsonSource>(DEST_SOURCE)
            ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(to.lon, to.lat)))
        val t0 = SystemClock.elapsedRealtimeNanos()
        val result = r.routeBetween(from, to)
        val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
        if (result == null) {
            routeError = "Aucun itinéraire : ces deux points ne sont pas reliés dans les données."
            return
        }
        val points = ArrayList<Point>()
        val bounds = ArrayList<LatLng>()
        for (i in result.geometry.indices step 2) {
            points.add(Point.fromLngLat(result.geometry[i + 1], result.geometry[i]))
            bounds.add(LatLng(result.geometry[i], result.geometry[i + 1]))
        }
        if (points.size >= 2) {
            s?.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)
                ?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(points)))
            map?.let { m ->
                if (m.locationComponent.isLocationComponentActivated) {
                    m.locationComponent.cameraMode = CameraMode.NONE
                }
                m.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(
                        LatLngBounds.Builder().includes(bounds).build(), 120
                    )
                )
            }
        }
        val notes = ArrayList<String>()
        if (from.distanceM > 30) notes.add("Départ sur la route à ${from.distanceM.toInt()} m de vous.")
        if (to.distanceM > 30) notes.add("Arrivée sur la route à ${to.distanceM.toInt()} m du point touché.")
        routeInfo = "Itinéraire : ${RouteFormat.distance(result.distanceM)} · " +
            "${RouteFormat.duration(result.durationS)} · calculé hors-ligne en " +
            "%.1f ms".format(Locale.US, ms) +
            notes.joinToString(separator = "") { "\n$it" }
    }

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

    // Read only the bounding box of each bundled graph. When nothing usable is found, the
    // message says exactly which files the app contains and why each one was rejected.
    LaunchedEffect(Unit) {
        val scan = withContext(Dispatchers.IO) {
            val all = ctx.assets.list("")?.toList().orEmpty()
            val errors = ArrayList<String>()
            val found = all.filter { it.endsWith(GRAPH_SUFFIX) || it.endsWith(".graph.json") }
                .mapNotNull { name ->
                    try {
                        val bounds = ctx.assets.open(name).use { GraphCatalog.peekBounds(it) }
                        if (bounds == null) errors.add("$name : pas de zone (bbox) dans le fichier")
                        bounds?.let { name to it }
                    } catch (e: Exception) {
                        errors.add("$name : ${e.javaClass.simpleName} ${e.message}")
                        null
                    }
                }
            Triple(found, all, errors)
        }
        catalog = scan.first
        graphInfo = if (catalog.isEmpty()) {
            "Aucun graphe hors-ligne reconnu. Fichiers dans l'application : " +
                (scan.second.joinToString().ifEmpty { "aucun" }) +
                (if (scan.third.isEmpty()) "" else ". Problèmes : ${scan.third.joinToString("; ")}")
        } else {
            "En attente de la position pour choisir la zone hors-ligne…"
        }
    }

    // Load the graph that covers the current position (re-evaluated when moving about 2 km).
    val cell = location?.let { Pair((it.latitude * 50).toInt(), (it.longitude * 50).toInt()) }
    LaunchedEffect(cell, catalog) {
        val l = location ?: return@LaunchedEffect
        if (catalog.isEmpty()) return@LaunchedEffect
        val current = catalog.firstOrNull { it.first == activeGraph }
        if (current != null && current.second.contains(l.latitude, l.longitude)) {
            return@LaunchedEffect
        }
        val target = GraphCatalog.pick(catalog, l.latitude, l.longitude)
        if (target == null) {
            router = null
            activeGraph = null
            graphInfo = "Aucune zone hors-ligne pour votre position. Zones disponibles : " +
                catalog.joinToString { it.first.removeSuffix(GRAPH_SUFFIX) }
            return@LaunchedEffect
        }
        if (target == activeGraph) return@LaunchedEffect
        try {
            val t0 = SystemClock.elapsedRealtime()
            val graph = withContext(Dispatchers.IO) {
                ctx.assets.open(target).use { RoadGraph.load(it) }
            }
            router = Router(graph)
            activeGraph = target
            graphInfo = "Zone hors-ligne : ${target.removeSuffix(GRAPH_SUFFIX)} · " +
                "${graph.nodeCount} jonctions, ${graph.edgeCount} tronçons " +
                "(chargé en ${SystemClock.elapsedRealtime() - t0} ms)"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            graphInfo = "Graphe routier indisponible : ${e.message}"
        }
    }

    // Route and destination layers, added once the style is loaded.
    LaunchedEffect(style) {
        val s = style ?: return@LaunchedEffect
        if (s.getSource(ROUTE_SOURCE) == null) {
            s.addSource(GeoJsonSource(ROUTE_SOURCE))
            s.addLayer(
                LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                    PropertyFactory.lineColor("#1565C0"),
                    PropertyFactory.lineWidth(6f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            s.addSource(GeoJsonSource(DEST_SOURCE))
            s.addLayer(
                CircleLayer(DEST_LAYER, DEST_SOURCE).withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor("#D32F2F"),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeWidth(2f),
                )
            )
        }
    }

    // Tap on the map = choose a destination.
    LaunchedEffect(map) {
        map?.addOnMapClickListener { point ->
            computeRoute(point)
            true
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
                Text(graphInfo, style = MaterialTheme.typography.bodySmall)
                if (destination == null && routeError == null) {
                    Text("Touchez la carte pour choisir une destination.")
                }
                routeInfo?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                routeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (destination != null) {
                    OutlinedButton(
                        onClick = { clearRoute() },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text("Effacer l'itinéraire") }
                }
            }
        }
    }
}
