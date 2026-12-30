package com.ldstudio.micarassistant.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.ldstudio.micarassistant.domain.CoordTransform
import com.ldstudio.micarassistant.domain.TrackPoint
import kotlin.math.abs

/**
 * 设备当前位置跟踪：使用系统 LocationManager（GPS + 网络）实时更新，
 * 供地图定位按钮与停车地图找车使用；权限在用户触发定位或打开停车全屏地图时按需申请。
 *
 * - 输出坐标统一转换为 GCJ-02（高德瓦片坐标系），避免与底图产生数百米偏移；
 * - 过滤低精度与抖动定位：静止时位置点保持稳定，不会原地来回跳动；
 * - 通过方向传感器输出设备朝向（0° 正北，顺时针），用于绘制我的位置方向扇形。
 */
class MyLocationTracker(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor: Sensor? = sensorManager?.let { sm ->
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    }
    private var started = false
    private var sensorsRegistered = false
    private var lastFixTime = 0L
    private var lastAccuracy = Float.MAX_VALUE
    private var lastProvider = ""
    var requestPermission: () -> Unit = {}

    /** 当前位置（GCJ-02） */
    val point = mutableStateOf<TrackPoint?>(null)

    /** 设备朝向：0..360 度，0 为正北，顺时针递增 */
    val heading = mutableStateOf<Float?>(null)

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onFix(location)
        }

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3) return
            runCatching {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                val deg = Math.toDegrees(orientation[0].toDouble()).toFloat()
                updateHeading(((deg % 360f) + 360f) % 360f)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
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
        registerHeading()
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
        if (!requested) unregisterHeading()
    }

    fun stop() {
        if (started) {
            started = false
            runCatching { manager?.removeUpdates(listener) }
        }
        unregisterHeading()
    }

    private fun registerHeading() {
        val sm = sensorManager ?: return
        val sensor = rotationSensor ?: return
        if (sensorsRegistered) return
        sensorsRegistered = runCatching {
            sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
    }

    private fun unregisterHeading() {
        if (!sensorsRegistered) return
        sensorsRegistered = false
        runCatching { sensorManager?.unregisterListener(sensorListener) }
    }

    private fun updateHeading(raw: Float) {
        val prev = heading.value
        if (prev == null) {
            heading.value = raw
            return
        }
        var delta = raw - prev
        while (delta > 180f) delta -= 360f
        while (delta < -180f) delta += 360f
        if (abs(delta) < 1.0f) return
        // 低通滤波，避免传感器噪声导致扇形抖动
        heading.value = ((prev + delta * 0.25f) % 360f + 360f) % 360f
    }

    private fun onFix(location: Location) {
        val rawLat = location.latitude
        val rawLng = location.longitude
        if (!rawLat.isFinite() || !rawLng.isFinite()) return
        if (rawLat == 0.0 && rawLng == 0.0) return
        if (rawLat !in -90.0..90.0 || rawLng !in -180.0..180.0) return
        val acc = if (location.hasAccuracy() && location.accuracy.isFinite()) location.accuracy else 80f
        if (acc > 200f) return
        val now = location.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        val cur = point.value
        val gcj = CoordTransform.wgs84ToGcj02(rawLat, rawLng)
        if (cur == null) {
            accept(gcj, location.provider.orEmpty(), acc, now)
            return
        }
        // 过期 / 乱序定位直接丢弃
        if (now < lastFixTime - 2000L) return
        val moved = distanceMeters(cur.lat, cur.lng, gcj.first, gcj.second)
        val stale = now - lastFixTime > 20_000L
        val fromNetwork = location.provider == LocationManager.NETWORK_PROVIDER

        // 已有高精度 GPS 定位时，短时间内忽略精度更差的网络定位，避免原地来回跳动
        if (fromNetwork && lastProvider == LocationManager.GPS_PROVIDER && lastAccuracy <= 40f && !stale) {
            return
        }
        val accuracyBetter = acc <= lastAccuracy - 5f
        // 精度更差且位移不足以证明真实移动：丢弃
        if (!accuracyBetter && !stale) {
            val noise = maxOf(25f, acc * 1.5f, lastAccuracy * 1.5f)
            if (moved < noise) return
        }
        // 静止抖动：位移在定位精度范围内时保持原点不动；精度明显提升时仅做平滑修正
        val jitter = maxOf(8f, minOf(acc, lastAccuracy) * 0.75f)
        if (moved < jitter && !stale) {
            if (!accuracyBetter) return
            val ratio = 0.5f
            val lat = cur.lat + (gcj.first - cur.lat) * ratio
            val lng = cur.lng + (gcj.second - cur.lng) * ratio
            point.value = TrackPoint(lng, lat)
            lastAccuracy = acc
            lastProvider = location.provider.orEmpty()
            lastFixTime = now
            return
        }
        // 大幅跳跃且精度不佳：丢弃
        if (moved > maxOf(150f, acc * 3f) && acc > 35f) return
        // 正常移动：做适度平滑，避免逐帧跳动
        val ratio = if (moved > 60f) 0.7f else 0.45f
        val lat = cur.lat + (gcj.first - cur.lat) * ratio
        val lng = cur.lng + (gcj.second - cur.lng) * ratio
        point.value = TrackPoint(lng, lat)
        lastAccuracy = acc
        lastProvider = location.provider.orEmpty()
        lastFixTime = now
    }

    private fun accept(gcj: Pair<Double, Double>, provider: String, acc: Float, time: Long) {
        point.value = TrackPoint(gcj.second, gcj.first)
        lastAccuracy = acc
        lastProvider = provider
        lastFixTime = time
    }

    private fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, out)
        return out[0]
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
