package com.juanjoprogram.airpodscontroller.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasScanPermission
import com.juanjoprogram.airpodscontroller.location.LocationAccess
import com.juanjoprogram.airpodscontroller.location.LocationSaver
import com.juanjoprogram.airpodscontroller.location.LocationStore
import com.juanjoprogram.airpodscontroller.location.Nearness
import com.juanjoprogram.airpodscontroller.location.PhoneLocator
import com.juanjoprogram.airpodscontroller.location.distanceMeters
import com.juanjoprogram.airpodscontroller.location.locationAccess
import com.juanjoprogram.airpodscontroller.location.placeName
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import java.util.Locale
import kotlinx.coroutines.delay

/** true mientras la actividad está en primer plano. */
@Composable
internal fun rememberResumed(): State<Boolean> {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return rememberUpdatedState(lifecycle.isAtLeast(Lifecycle.State.RESUMED))
}

/** Buscar: última ubicación conocida de los audífonos y cercanía. */
@Composable
internal fun FindTab(state: AirPodsUiState, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val store = remember { LocationStore.get(context) }
    val saved by store.data.collectAsStateWithLifecycle()
    val resumed by rememberResumed()
    var access by remember { mutableStateOf(locationAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = locationAccess(context) }

    val selected = state.candidates.firstOrNull { it.name == state.deviceName }
    val latest = saved.latest(selected?.address)
    val seen = latest?.second
    val address = selected?.address ?: latest?.first
    val name = (if (latest == null || latest.first == selected?.address) state.deviceName else saved.names[latest.first])
        ?: stringResource(R.string.find_default_name)
    val connected = when (state.connection) {
        ConnectionState.Conectado, ConnectionState.Limitado -> true
        ConnectionState.Conectando, is ConnectionState.Error -> selected?.isConnected == true
        else -> false
    }

    // Con la pestaña a la vista y conectados, se guarda aunque el permiso sea solo «mientras se usa».
    LaunchedEffect(resumed, connected, saved.enabled, access) {
        while (resumed && connected && saved.enabled && access != LocationAccess.NINGUNO) {
            LocationSaver.saveConnected(context)
            delay(2 * 60_000L)
        }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var me by remember { mutableStateOf<MapPoint?>(null) }
    LaunchedEffect(resumed, access) {
        if (access == LocationAccess.NINGUNO) me = null
        while (resumed) {
            now = System.currentTimeMillis()
            if (access != LocationAccess.NINGUNO) {
                PhoneLocator.current(context)?.let { me = MapPoint(it.latitude, it.longitude, it.accuracy) }
            }
            delay(30_000)
        }
    }

    var place by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(seen?.lat, seen?.lon) {
        place = null
        if (seen != null) place = placeName(context, seen.lat, seen.lon)
    }

    // Sonido.
    var ringing by remember { mutableStateOf(false) }
    val sound = remember { FindSound(context.applicationContext) { ringing = false } }
    var output by remember { mutableStateOf<AudioDeviceInfo?>(null) }
    DisposableEffect(address, state.deviceName) {
        val audio = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = update()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = update()
            private fun update() {
                output = airPodsOutput(context, address, state.deviceName)
            }
        }
        // Al registrarse ya avisa con los dispositivos presentes.
        audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }
    DisposableEffect(Unit) { onDispose { sound.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { sound.stop() }
    LaunchedEffect(state.connection) {
        if (state.connection == ConnectionState.Desconectado) sound.stop()
    }

    // Encontrar cerca.
    val finder = remember { FindNearby(context) }
    var nearby by remember { mutableStateOf(NearbyUi(supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)) }
    fun stopSearch() {
        finder.stop()
        nearby = nearby.copy(searching = false, level = Nearness.SIN_SENAL, strength = 0f)
    }

    fun startSearch() {
        val started = finder.start()
        nearby = nearby.copy(searching = started, failed = !started)
    }
    DisposableEffect(Unit) { onDispose { finder.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopSearch() }
    LaunchedEffect(nearby.searching) {
        if (!nearby.searching) return@LaunchedEffect
        val end = SystemClock.elapsedRealtime() + NEARBY_LIMIT_MS
        while (SystemClock.elapsedRealtime() < end && finder.running) {
            val level = finder.meter.current(SystemClock.elapsedRealtime())
            nearby = nearby.copy(level = level, strength = finder.meter.strength)
            delay(300)
        }
        stopSearch()
    }
    val scanPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startSearch() else nearby = nearby.copy(failed = true)
    }

    // Permisos de ubicación: primero en primer plano y después, explicándolo, siempre.
    var explainAlways by rememberSaveable { mutableStateOf(false) }
    var rationaleBefore by rememberSaveable { mutableStateOf(false) }
    val activity = context.findActivity()
    val foregroundPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        access = locationAccess(context)
        if (result.values.any { it }) {
            store.setEnabled(true)
            if (access == LocationAccess.MIENTRAS_SE_USA) explainAlways = true
        } else if (store.askedForeground && !rationaleBefore &&
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == false
        ) {
            // Denegado para siempre: solo se puede cambiar en los ajustes.
            context.openAppSettings()
        }
        store.askedForeground = true
    }
    val backgroundPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = locationAccess(context)
    }

    val actions = FindActions(
        onActivate = {
            access = locationAccess(context)
            if (access == LocationAccess.NINGUNO) {
                rationaleBefore = activity?.shouldShowRequestPermissionRationale(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ) == true
                foregroundPermission.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            } else {
                store.setEnabled(true)
                if (access == LocationAccess.MIENTRAS_SE_USA) explainAlways = true
            }
        },
        onAllowAlways = { explainAlways = true },
        onToggleSave = { store.setEnabled(!saved.enabled) },
        onDelete = {
            store.clear()
            MapTiles.clear(context)
        },
        onDirections = { seen?.let { context.openDirections(it.lat, it.lon, name) } },
        onRing = {
            val target = airPodsOutput(context, address, state.deviceName)
            ringing = target != null && sound.start(target)
        },
        onStopRing = { sound.stop() },
        onToggleNearby = {
            if (nearby.searching) {
                stopSearch()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasScanPermission(context)) {
                scanPermission.launch(Manifest.permission.BLUETOOTH_SCAN)
            } else {
                startSearch()
            }
        },
    )

    val data = FindData(
        deviceName = name,
        connected = connected,
        access = access,
        saveEnabled = saved.enabled,
        lastSeen = seen,
        nowMs = now,
        address = place,
        me = me,
        distanceM = me?.let { own -> seen?.let { distanceMeters(own.lat, own.lon, it.lat, it.lon) } },
        inCase = state.sidePositions?.let {
            it.left == EarPosition.IN_CASE && it.right == EarPosition.IN_CASE
        } == true,
        canRing = output != null,
        ringing = ringing,
        mediaMuted = ringing &&
            context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0,
        nearby = nearby,
    )
    FindContent(data, actions, contentPadding)

    if (explainAlways) {
        ConfirmDialog(
            title = stringResource(R.string.find_always_title),
            text = stringResource(R.string.find_always_text),
            confirm = stringResource(R.string.find_always_confirm),
            onConfirm = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Si ya se pidió una vez, el sistema puede no volver a mostrar nada.
                    if (store.askedBackground) {
                        context.openAppSettings()
                    } else {
                        store.askedBackground = true
                        backgroundPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                }
            },
            onDismiss = { explainAlways = false },
        )
    }
}

private fun Context.findActivity(): Activity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

private fun Context.openAppSettings() = safeStartActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
)

/** Abre la app de mapas; si no hay ninguna, la web. */
private fun Context.openDirections(lat: Double, lon: Double, name: String) {
    val point = String.format(Locale.US, "%.6f,%.6f", lat, lon)
    try {
        startActivity(Intent(Intent.ACTION_VIEW, "geo:$point?q=$point(${Uri.encode(name)})".toUri()))
    } catch (_: ActivityNotFoundException) {
        safeStartActivity(
            Intent(Intent.ACTION_VIEW, "https://www.google.com/maps/dir/?api=1&destination=$point".toUri()),
        )
    }
}
