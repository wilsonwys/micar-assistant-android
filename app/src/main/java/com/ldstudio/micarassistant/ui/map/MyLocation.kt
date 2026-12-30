package com.ldstudio.micarassistant.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.ldstudio.micarassistant.domain.TrackPoint

/**
 * 设备当前位置跟踪：使用系统 LocationManager（GPS + 网络）实时更新，
 * 供地图定位按钮与停车地图找车使用；权限在用户触发定位或打开停车全屏地图时按需申请。
 */
class MyLocationTracker(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var started = false
    private var lastFixTime = 0L
    var requestPermission: () -> Unit = {}

    val point = mutableStateOf<TrackPoint?>(null)
    val bearing = mutableStateOf<Float?>(null)

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onFix(location)
        }

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    fun request() {
        requestPermission.invoke()
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        val m = manager ?: return
        if (!hasPermission(appContext)) return
        val providers = buildList {
            if (runCatching { m.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { m.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }
        if (providers.isEmpty()) return
        providers.forEach { provider ->
            runCatching { m.getLastKnownLocation(provider)?.let { onFix(it) } }
        }
        var requested = false
        providers.forEach { provider ->
            val ok = runCatching {
                m.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
            }.isSuccess
            if (ok) requested = true
        }
        started = requested
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { manager?.removeUpdates(listener) }
    }

    private fun onFix(location: Location) {
        if (location.latitude == 0.0 && location.longitude == 0.0) return
        if (point.value != null && location.time < lastFixTime) return
        lastFixTime = location.time
        point.value = TrackPoint(location.longitude, location.latitude)
        if (location.hasBearing()) bearing.value = location.bearing
    }

    companion object {
        fun hasPermission(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }
    }
}

@Composable
fun rememberMyLocationTracker(autoStart: Boolean = false): MyLocationTracker {
    val context = LocalContext.current
    val tracker = remember(context.applicationContext) { MyLocationTracker(context.applicationContext) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            tracker.start()
        } else {
            Toast.makeText(context, "未授予定位权限，无法显示当前位置", Toast.LENGTH_SHORT).show()
        }
    }
    tracker.requestPermission = {
        if (MyLocationTracker.hasPermission(context)) {
            tracker.start()
        } else {
            launcher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }
    LaunchedEffect(autoStart) {
        if (autoStart) tracker.request()
    }
    DisposableEffect(Unit) {
        onDispose { tracker.stop() }
    }
    return tracker
}
