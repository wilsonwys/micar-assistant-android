package com.ldstudio.micarassistant.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView as AMapView
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker as AMapMarker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.ldstudio.micarassistant.domain.TrackLine
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.ui.components.PanelShape
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.Projection
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView as OsmMapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import kotlin.math.roundToInt

class AMapPublicTileSource : OnlineTileSourceBase(
    "高德公开瓦片",
    1,
    18,
    256,
    "",
    arrayOf("https://webrd0{s}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val sub = ((x + y) % 4 + 4) % 4 + 1
        return baseUrl
            .replace("{s}", sub.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())
            .replace("{z}", z.toString())
    }
}

private fun initOsmConfig(context: Context) {
    runCatching {
        val config = Configuration.getInstance()
        val base = File(context.filesDir, "osmdroid")
        val tiles = File(base, "tiles")
        base.mkdirs()
        tiles.mkdirs()
        config.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        config.osmdroidBasePath = base
        config.osmdroidTileCache = tiles
        config.userAgentValue = "MicarAssistant/1.0 (Android)"
    }
}

/**
 * 暗色主题下的瓦片滤镜：降饱和 → 反色 → 压暗偏蓝。
 * 高德公开瓦片只有亮色样式，直接用在深色界面会刺眼；滤镜只作用于瓦片层，
 * 轨迹线、起终点圆点与回放点保持原色。
 */
private val DARK_TILE_MATRIX = ColorMatrix().apply {
    setSaturation(0.35f)
    postConcat(
        ColorMatrix(
            floatArrayOf(
                -0.80f, 0f, 0f, 0f, 218f,
                0f, -0.82f, 0f, 0f, 224f,
                0f, 0f, -0.78f, 0f, 232f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}

/** 可随主题切换滤镜的 osmdroid 瓦片图层 */
private class TintedTilesOverlay(
    provider: MapTileProviderBase,
    context: Context,
    dark: Boolean
) : TilesOverlay(provider, context) {
    @Volatile
    private var darkMode: Boolean = dark
    private val filterPaint = Paint().apply {
        colorFilter = ColorMatrixColorFilter(DARK_TILE_MATRIX)
    }

    fun setDarkMode(value: Boolean) {
        darkMode = value
    }

    override fun draw(canvas: Canvas, projection: Projection) {
        if (!darkMode) {
            super.draw(canvas, projection)
            return
        }
        val layer = canvas.saveLayer(null, filterPaint)
        try {
            super.draw(canvas, projection)
        } finally {
            canvas.restoreToCount(layer)
        }
    }
}

/**
 * 生成带白边的圆点图标位图。
 * 注意：osmdroid 的 Marker 依赖 Drawable 的固有宽高，GradientDrawable 固有尺寸为 -1 会导致点不可见，
 * 因此统一用 Bitmap 绘制，osmdroid 与高德 SDK 共用。
 */
/** 起点/终点小圆点直径（dp） */
private const val ENDPOINT_DOT_DP = 8

private fun dotBitmap(context: Context, colorHex: String, sizeDp: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (sizeDp * density).roundToInt().coerceAtLeast(8)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val center = size / 2f
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = AndroidColor.parseColor(colorHex)
    }
    val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = AndroidColor.argb(60, 0, 0, 0)
    }
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = AndroidColor.WHITE
        // 白边随圆点尺寸等比缩放，小圆点不会被描边盖住
        strokeWidth = (sizeDp * 0.14f).coerceIn(0.6f, 3f) * density
    }
    val radius = center - ring.strokeWidth / 2f
    canvas.drawCircle(center, center + ring.strokeWidth * 0.6f, radius, shade)
    canvas.drawCircle(center, center, radius, fill)
    canvas.drawCircle(center, center, radius, ring)
    return bmp
}

private fun linesKey(lines: List<TrackLine>): String {
    if (lines.isEmpty()) return ""
    return lines.joinToString("|") { line ->
        val pts = line.points
        val first = pts.firstOrNull()
        val last = pts.lastOrNull()
        "${line.tripId}:${pts.size}:${first?.lat},${first?.lng}:${last?.lat},${last?.lng}:${line.weight}"
    }
}

private fun samePoint(a: TrackPoint, b: TrackPoint): Boolean =
    a.lat == b.lat && a.lng == b.lng

private class OsmOverlayHolder {
    var geometryKey: String? = null
    val geometryOverlays = mutableListOf<Overlay>()
    var replayMarker: Marker? = null
    var lastReplay: TrackPoint? = null
    var pendingFit: List<TrackPoint>? = null
    var mapView: OsmMapView? = null
    var tilesOverlay: TintedTilesOverlay? = null
    var lastDark: Boolean? = null
    var lastBg: Int? = null
}

private class AMapOverlayHolder {
    var geometryKey: String? = null
    var replayMarker: AMapMarker? = null
    var lastReplay: TrackPoint? = null
    var pendingFit: List<TrackPoint>? = null
    var mapView: AMapView? = null
    var map: AMap? = null
}

/** 地图右下角控件与底层 MAP 视图之间的操作桥接 */
private interface MapControlActions {
    fun zoomIn()
    fun zoomOut()
    fun resetView()
    fun locateMe()
}

@Composable
fun MicarMap(
    lines: List<TrackLine>,
    mapEnabled: Boolean,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    modifier: Modifier = Modifier,
    replayPoint: TrackPoint? = null,
    height: Int = 260,
    allowFullscreen: Boolean = true,
    /** 手指按在未全屏地图上时回调 true，抬起/取消时回调 false；页面据此暂时禁用整页滚动 */
    onTouchActive: ((Boolean) -> Unit)? = null
) {
    val c = LocalMicarColors.current
    val ctx = LocalContext.current
    val shape = PanelShape
    val boxModifier = modifier.fillMaxWidth().height(height.dp).clip(shape).background(c.surface2)
    if (!mapEnabled) {
        Box(boxModifier, contentAlignment = Alignment.Center) {
            Text("地图已在设置中关闭", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        return
    }
    var fullscreen by remember { mutableStateOf(false) }
    val embeddedControls = remember { mutableStateOf<MapControlActions?>(null) }
    val fullscreenControls = remember { mutableStateOf<MapControlActions?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocationPermission = granted
        if (granted) (if (fullscreen) fullscreenControls else embeddedControls).value?.locateMe()
        else Toast.makeText(ctx, "需要定位权限才能回到当前位置", Toast.LENGTH_SHORT).show()
    }
    fun requestLocate(controls: MutableState<MapControlActions?>) {
        if (!hasLocationPermission) {
            permissionLauncher.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            controls.value?.locateMe() ?: Toast.makeText(ctx, "地图尚未就绪", Toast.LENGTH_SHORT).show()
        }
    }
    // 点击地图起点/终点后在页面内显示地点气泡，几秒后自动消失
    var markerInfo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(markerInfo) {
        if (markerInfo != null) {
            delay(5000)
            markerInfo = null
        }
    }
    val touchCallback = rememberUpdatedState(onTouchActive)
    // 地图嵌入可滚动页面时，监听地图区域内的按压状态：不消费事件、不干扰地图自身手势，
    // 仅通知页面在地图被按住期间禁用整页滚动，避免拖动地图时页面跟着上下滚动。
    val interactiveModifier = remember(onTouchActive != null) {
        if (onTouchActive == null) {
            Modifier.fillMaxSize()
        } else {
            Modifier.fillMaxSize().pointerInput(Unit) {
                var active = false
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.any { it.pressed }
                            if (pressed != active) {
                                active = pressed
                                touchCallback.value?.invoke(pressed)
                            }
                        }
                    }
                } finally {
                    if (active) touchCallback.value?.invoke(false)
                }
            }
        }
    }
    Box(boxModifier) {
        MicarMapCanvas(
            lines = lines,
            mapProvider = mapProvider,
            amapKey = amapKey,
            amapPrivacyAgreed = amapPrivacyAgreed,
            replayPoint = replayPoint,
            onMarkerClick = { markerInfo = it },
            controls = embeddedControls,
            modifier = interactiveModifier
        )
        if (lines.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().background(c.surface2),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无轨迹数据", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        MapControlBar(
            controls = embeddedControls,
            allowFullscreen = allowFullscreen,
            isFullscreen = false,
            onToggleFullscreen = { fullscreen = true },
            onLocate = { requestLocate(embeddedControls) },
            modifier = Modifier.align(Alignment.BottomEnd)
        )
        markerInfo?.let { info ->
            MapMarkerBubble(
                text = info,
                onDismiss = { markerInfo = null },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
                MicarMapCanvas(
                    lines = lines,
                    mapProvider = mapProvider,
                    amapKey = amapKey,
                    amapPrivacyAgreed = amapPrivacyAgreed,
                    replayPoint = replayPoint,
                    onMarkerClick = { markerInfo = it },
                    controls = fullscreenControls,
                    modifier = Modifier.fillMaxSize()
                )
                if (lines.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(c.bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("暂无轨迹数据", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
                MapControlBar(
                    controls = fullscreenControls,
                    allowFullscreen = true,
                    isFullscreen = true,
                    onToggleFullscreen = { fullscreen = false },
                    onLocate = { requestLocate(fullscreenControls) },
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                )
                if (replayPoint != null && markerInfo == null) {
                    Text(
                        text = "轨迹回放中",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accentInk,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(16.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accent)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                markerInfo?.let { info ->
                    MapMarkerBubble(
                        text = info,
                        onDismiss = { markerInfo = null },
                        modifier = Modifier.align(Alignment.TopCenter).systemBarsPadding()
                    )
                }
            }
        }
    }
}

/** 地图内的地点提示气泡（替代系统通知条），点击气泡可提前关闭 */
@Composable
private fun MapMarkerBubble(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val isStart = text.startsWith("起点")
    Row(
        modifier = modifier
            .padding(10.dp)
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(c.surface.copy(alpha = 0.96f))
            .border(1.dp, c.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isStart) c.start else c.end)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = c.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 地图右下角统一控制条：放大、缩小、重置视图、回当前位置、全屏 */
@Composable
private fun MapControlBar(
    controls: MutableState<MapControlActions?>,
    allowFullscreen: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    fun runAction(block: MapControlActions.() -> Unit) {
        val a = controls.value
        if (a == null) Toast.makeText(ctx, "地图尚未就绪", Toast.LENGTH_SHORT).show() else a.block()
    }
    Row(
        modifier = modifier.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        MapControlButton("＋") { runAction { zoomIn() } }
        MapControlButton("－") { runAction { zoomOut() } }
        MapControlButton("重置") { runAction { resetView() } }
        MapControlButton("定位", onLocate)
        if (allowFullscreen) {
            MapControlButton(if (isFullscreen) "退出" else "全屏", onToggleFullscreen)
        }
    }
}

@Composable
private fun MapControlButton(text: String, onClick: () -> Unit) {
    val c = LocalMicarColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = c.text,
        maxLines = 1,
        modifier = Modifier
            .size(width = 36.dp, height = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.surface.copy(alpha = 0.94f))
            .border(1.dp, c.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        textAlign = TextAlign.Center
    )
}

/** 一次性定位：优先最近一次定位，否则请求单次更新，10 秒后自动移除监听 */
@SuppressLint("MissingPermission")
private fun locateOnce(
    context: Context,
    onLocation: (Double, Double) -> Unit,
    onFail: () -> Unit
) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val last = runCatching {
        lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }.getOrNull()
    if (last != null) {
        onLocation(last.latitude, last.longitude)
        return
    }
    if (lm == null) {
        onFail()
        return
    }
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lm.removeUpdates(this)
            onLocation(location.latitude, location.longitude)
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }
    runCatching {
        val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            LocationManager.GPS_PROVIDER
        } else {
            LocationManager.NETWORK_PROVIDER
        }
        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        android.os.Handler(Looper.getMainLooper()).postDelayed({ lm.removeUpdates(listener) }, 10000L)
    }.onFailure { onFail() }
}

@Composable
private fun MicarMapCanvas(
    lines: List<TrackLine>,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier
) {
    val useAmap = mapProvider == "amap" && amapKey.isNotBlank() && amapPrivacyAgreed
    if (useAmap) {
        AMapComposable(
            lines = lines,
            amapKey = amapKey,
            replayPoint = replayPoint,
            onMarkerClick = onMarkerClick,
            controls = controls,
            modifier = modifier
        )
    } else {
        OSMDroidComposable(
            lines = lines,
            replayPoint = replayPoint,
            onMarkerClick = onMarkerClick,
            controls = controls,
            modifier = modifier
        )
    }
}

@Composable
private fun OSMDroidComposable(
    lines: List<TrackLine>,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier
) {
    val context = LocalContext.current
    val colors = LocalMicarColors.current
    val dark = colors.isDark
    val bgArgb = colors.surface2.toArgb()
    val density = context.resources.displayMetrics.density
    val holder = remember { OsmOverlayHolder() }
    val markerClick = rememberUpdatedState(onMarkerClick)

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            initOsmConfig(ctx)
            OsmMapView(ctx).apply {
                setTileSource(AMapPublicTileSource())
                // 复用 MapView 自身的 tileProvider，仅替换瓦片图层为可应用主题滤镜的子类；
                // 高德公开瓦片只有亮色，暗色主题下由滤镜压暗，轨迹与标记不受影响
                runCatching {
                    val tinted = TintedTilesOverlay(tileProvider, ctx, dark)
                    overlayManager.setTilesOverlay(tinted)
                    holder.tilesOverlay = tinted
                    holder.lastDark = dark
                }
                setBackgroundColor(bgArgb)
                holder.lastBg = bgArgb
                setMultiTouchControls(true)
                setTilesScaledToDpi(true)
                setBuiltInZoomControls(false)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                controller.setZoom(14.0)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                holder.mapView = this
                // 首帧布局完成前 width/height 为 0，zoomToBoundingBox 会静默失效导致地图停在空白海域；
                // 这里在尺寸就绪后补做一次定位。
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (v.width > 0 && v.height > 0) fitOsm(v as OsmMapView, holder)
                }
                runCatching { onResume() }
            }
        },
        update = { map ->
            controls.value = object : MapControlActions {
                override fun zoomIn() { runCatching { map.controller.zoomIn() } }
                override fun zoomOut() { runCatching { map.controller.zoomOut() } }
                override fun resetView() {
                    val pts = lines.flatMap { it.points }
                    if (pts.isEmpty()) {
                        Toast.makeText(context, "暂无轨迹可重置视图", Toast.LENGTH_SHORT).show()
                    } else {
                        fitOsmPoints(map, pts)
                    }
                }
                override fun locateMe() {
                    locateOnce(
                        context,
                        onLocation = { lat, lng ->
                            runCatching {
                                map.controller.setCenter(GeoPoint(lat, lng))
                                map.controller.setZoom(15.0)
                                map.invalidate()
                            }
                        },
                        onFail = { Toast.makeText(context, "未获取到当前位置，请稍后重试", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
            runCatching {
                // 主题切换时同步更新瓦片滤镜与地图底色
                if (holder.lastDark != dark) {
                    holder.tilesOverlay?.setDarkMode(dark)
                    holder.lastDark = dark
                    map.invalidate()
                }
                if (holder.lastBg != bgArgb) {
                    map.setBackgroundColor(bgArgb)
                    holder.lastBg = bgArgb
                }
                val key = linesKey(lines)
                if (key != holder.geometryKey) {
                    holder.geometryOverlays.forEach { map.overlays.remove(it) }
                    holder.geometryOverlays.clear()
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null

                    val all = mutableListOf<GeoPoint>()
                    for (line in lines) {
                        val pts = line.points.map { GeoPoint(it.lat, it.lng) }
                        if (pts.isEmpty()) continue
                        all.addAll(pts)
                        if (pts.size >= 2) {
                            val poly = Polyline(map)
                            poly.setPoints(pts)
                            poly.outlinePaint.color = AndroidColor.parseColor("#FF6700")
                            poly.outlinePaint.strokeWidth = line.weight * density
                            poly.outlinePaint.alpha = (line.opacity * 255).toInt().coerceIn(0, 255)
                            // osmdroid 的 Polyline 点击默认会弹出空白 InfoWindow，这里消费掉点击事件
                            poly.setOnClickListener { _, _, _ -> true }
                            map.overlays.add(poly)
                            holder.geometryOverlays.add(poly)
                        }
                        val startTitle = if (line.startLabel.isBlank()) "起点" else "起点：${line.startLabel}"
                        val endTitle = if (line.endLabel.isBlank()) "终点" else "终点：${line.endLabel}"
                        val startMarker = newOsmMarker(map, line.start, startTitle, "#2F7CF6", ENDPOINT_DOT_DP) {
                            markerClick.value(it)
                        }
                        map.overlays.add(startMarker)
                        holder.geometryOverlays.add(startMarker)
                        if (!samePoint(line.end, line.start)) {
                            val endMarker = newOsmMarker(map, line.end, endTitle, "#E5484D", ENDPOINT_DOT_DP) {
                                markerClick.value(it)
                            }
                            map.overlays.add(endMarker)
                            holder.geometryOverlays.add(endMarker)
                        }
                    }
                    holder.geometryKey = key
                    if (all.isNotEmpty()) {
                        holder.pendingFit = all.map { TrackPoint(it.longitude, it.latitude) }
                        fitOsm(map, holder)
                    } else {
                        holder.pendingFit = null
                    }
                    map.invalidate()
                }

                val rp = replayPoint
                if (rp != null) {
                    if (holder.lastReplay != rp) {
                        val marker = holder.replayMarker
                        if (marker == null) {
                            val created = newOsmMarker(map, rp, "回放位置", "#00B8A9", 22) { markerClick.value(it) }
                            map.overlays.add(created)
                            holder.replayMarker = created
                        } else {
                            marker.position = GeoPoint(rp.lat, rp.lng)
                        }
                        holder.lastReplay = rp
                        map.invalidate()
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null
                    map.invalidate()
                }
            }
        },
        onRelease = { map ->
            controls.value = null
            holder.mapView = null
            holder.tilesOverlay = null
            runCatching {
                map.onPause()
                map.onDetach()
            }
        }
    )
}

private fun fitOsm(map: OsmMapView, holder: OsmOverlayHolder) {
    val points = holder.pendingFit ?: return
    holder.pendingFit = null
    fitOsmPoints(map, points)
}

private fun fitOsmPoints(map: OsmMapView, points: List<TrackPoint>) {
    if (points.isEmpty() || !map.isAttachedToWindow || map.width <= 0 || map.height <= 0) return
    runCatching {
        val first = points.first()
        val same = points.all { it.lat == first.lat && it.lng == first.lng }
        if (same) {
            map.controller.setCenter(GeoPoint(first.lat, first.lng))
            map.controller.setZoom(15.0)
        } else {
            val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.lat, it.lng) })
            map.zoomToBoundingBox(box, false, 64)
        }
        map.invalidate()
    }
}

private fun newOsmMarker(
    map: OsmMapView,
    p: TrackPoint,
    title: String,
    color: String,
    sizeDp: Int,
    onClick: (String) -> Unit
): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    val bmp = dotBitmap(map.context, color, sizeDp)
    marker.icon = BitmapDrawable(map.resources, bmp).apply {
        setBounds(0, 0, intrinsicWidth, intrinsicHeight)
    }
    marker.title = title
    marker.setOnMarkerClickListener { m, _ ->
        val text = m.title
        if (!text.isNullOrBlank()) onClick(text)
        true
    }
    return marker
}

@Composable
private fun AMapComposable(
    lines: List<TrackLine>,
    amapKey: String,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier
) {
    val context = LocalContext.current
    val dark = LocalMicarColors.current.isDark
    val density = context.resources.displayMetrics.density
    val holder = remember { AMapOverlayHolder() }
    val markerClick = rememberUpdatedState(onMarkerClick)
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder.mapView?.let { runCatching { it.onResume() } }
                Lifecycle.Event.ON_PAUSE -> holder.mapView?.let { runCatching { it.onPause() } }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            runCatching {
                MapsInitializer.updatePrivacyShow(ctx, true, true)
                MapsInitializer.updatePrivacyAgree(ctx, true)
                MapsInitializer.setApiKey(amapKey)
                val view = AMapView(ctx)
                view.onCreate(null)
                view.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                holder.mapView = view
                view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (v.width > 0 && v.height > 0) {
                        val m = holder.map ?: return@addOnLayoutChangeListener
                        fitAMap(v as AMapView, m, holder)
                    }
                }
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    runCatching { view.onResume() }
                }
                view
            }.getOrElse { e ->
                FrameLayout(ctx).apply {
                    addView(
                        TextView(ctx).apply {
                            text = "高德地图初始化失败：${e.message ?: "未知错误"}"
                            setPadding(24, 24, 24, 24)
                        },
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
            }
        },
        update = { view ->
            if (view !is AMapView) return@AndroidView
            val map: AMap = runCatching { view.map }.getOrNull() ?: return@AndroidView
            holder.map = map
            controls.value = object : MapControlActions {
                override fun zoomIn() { runCatching { map.animateCamera(CameraUpdateFactory.zoomIn()) } }
                override fun zoomOut() { runCatching { map.animateCamera(CameraUpdateFactory.zoomOut()) } }
                override fun resetView() {
                    val pts = lines.flatMap { it.points }
                    if (pts.isEmpty()) {
                        Toast.makeText(context, "暂无轨迹可重置视图", Toast.LENGTH_SHORT).show()
                    } else {
                        fitAMapPoints(view, map, pts)
                    }
                }
                override fun locateMe() {
                    locateOnce(
                        context,
                        onLocation = { lat, lng ->
                            runCatching {
                                map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 15f))
                            }
                        },
                        onFail = { Toast.makeText(context, "未获取到当前位置，请稍后重试", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
            runCatching {
                map.uiSettings.isZoomControlsEnabled = false
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isMyLocationButtonEnabled = false
                map.mapType = if (dark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                map.setOnMarkerClickListener { marker ->
                    val text = marker.title
                    if (!text.isNullOrBlank()) markerClick.value(text)
                    true
                }
                // 点击轨迹线不做任何弹窗
                map.setOnPolylineClickListener { }

                val key = linesKey(lines)
                if (key != holder.geometryKey) {
                    map.clear()
                    holder.replayMarker = null
                    holder.lastReplay = null
                    val all = mutableListOf<LatLng>()
                    for (line in lines) {
                        val pts = line.points.map { LatLng(it.lat, it.lng) }
                        if (pts.isEmpty()) continue
                        all.addAll(pts)
                        if (pts.size >= 2) {
                            map.addPolyline(
                                PolylineOptions()
                                    .addAll(pts)
                                    .color(AndroidColor.parseColor("#FF6700"))
                                    .width(line.weight * 4f * density)
                                    .geodesic(true)
                            )
                        }
                        val startTitle = if (line.startLabel.isBlank()) "起点" else "起点：${line.startLabel}"
                        val endTitle = if (line.endLabel.isBlank()) "终点" else "终点：${line.endLabel}"
                        map.addMarker(
                            MarkerOptions()
                                .position(LatLng(line.start.lat, line.start.lng))
                                .title(startTitle)
                                .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#2F7CF6", ENDPOINT_DOT_DP)))
                                .anchor(0.5f, 0.5f)
                                .zIndex(20f)
                        )
                        if (!samePoint(line.end, line.start)) {
                            map.addMarker(
                                MarkerOptions()
                                    .position(LatLng(line.end.lat, line.end.lng))
                                    .title(endTitle)
                                    .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#E5484D", ENDPOINT_DOT_DP)))
                                    .anchor(0.5f, 0.5f)
                                    .zIndex(20f)
                            )
                        }
                    }
                    holder.geometryKey = key
                    if (all.isNotEmpty()) {
                        holder.pendingFit = all.map { TrackPoint(it.longitude, it.latitude) }
                        fitAMap(view, map, holder)
                    } else {
                        holder.pendingFit = null
                    }
                }

                val rp = replayPoint
                if (rp != null) {
                    if (holder.lastReplay != rp) {
                        val pos = LatLng(rp.lat, rp.lng)
                        val marker = holder.replayMarker
                        if (marker == null) {
                            holder.replayMarker = map.addMarker(
                                MarkerOptions()
                                    .position(pos)
                                    .title("回放位置")
                                    .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#00B8A9", 22)))
                                    .anchor(0.5f, 0.5f)
                                    .zIndex(200f)
                            )
                        } else {
                            marker.position = pos
                        }
                        holder.lastReplay = rp
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.remove()
                    holder.replayMarker = null
                    holder.lastReplay = null
                }
            }
        },
        onRelease = { view ->
            controls.value = null
            if (view is AMapView) {
                holder.map = null
                holder.mapView = null
                runCatching {
                    view.onPause()
                    view.onDestroy()
                }
            }
        }
    )
}

private fun fitAMap(view: AMapView, map: AMap, holder: AMapOverlayHolder) {
    val points = holder.pendingFit ?: return
    holder.pendingFit = null
    fitAMapPoints(view, map, points)
}

private fun fitAMapPoints(view: AMapView, map: AMap, points: List<TrackPoint>) {
    if (points.isEmpty() || view.width <= 0 || view.height <= 0) return
    runCatching {
        val first = points.first()
        val same = points.all { it.lat == first.lat && it.lng == first.lng }
        if (same) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(first.lat, first.lng), 15f))
        } else {
            val builder = LatLngBounds.Builder()
            points.forEach { builder.include(LatLng(it.lat, it.lng)) }
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 72))
        }
    }
}
